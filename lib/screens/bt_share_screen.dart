import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';
import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_blue_plus/flutter_blue_plus.dart';
import 'package:permission_handler/permission_handler.dart';
import '../models/models.dart';
import '../services/share_code.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/bank_set_picker.dart';
import '../widgets/mini_components.dart';

/// 蓝牙传题库 / 接收题库（flutter_blue_plus 扫描 + 弱信号/未知设备过滤 + 限高滚动 + 动态 MTU 分片 + 原生 GATT Server 接收广播）
class BtShareScreen extends StatefulWidget {
  final AppState state;
  final bool receiveMode;
  final List<String>? initialBankIds;

  const BtShareScreen({
    super.key,
    required this.state,
    this.receiveMode = false,
    this.initialBankIds,
  });

  @override
  State<BtShareScreen> createState() => _BtShareScreenState();
}

class _BtShareScreenState extends State<BtShareScreen>
    with SingleTickerProviderStateMixin {
  static const MethodChannel _peripheralChannel =
      MethodChannel('com.xiaoxintiku.flutter/ble_peripheral');
  static final Guid _serviceUuid = Guid('0000ffe0-0000-1000-8000-00805f9b34fb');
  static final Guid _legacyServiceUuid = Guid('0000ffa0-0000-1000-8000-00805f9b34fb');
  static final Guid _charUuid = Guid('0000ffe1-0000-1000-8000-00805f9b34fb');
  static final Guid _legacyCharUuid = Guid('0000ffa1-0000-1000-8000-00805f9b34fb');

  /// 过滤弱信号阈值（dBm），低于此值且非小新题库接收端将被忽略
  static const int _minRssi = -82;

  late bool _receiveMode;
  late final Set<String> _selectedBankIds;
  bool _showAllDevices = true;
  bool _scanning = false;
  bool _advertising = false;
  bool _sending = false;
  bool _receiving = false;
  int _receiveBytes = 0;
  int _receiveTotalBytes = 0;
  String _statusTip = '';
  double _sendProgress = 0;
  List<ScanResult> _results = [];
  StreamSubscription<List<ScanResult>>? _scanSub;
  StreamSubscription<bool>? _isScanningSub;
  late final AnimationController _pulseCtrl;

  @override
  void initState() {
    super.initState();
    _receiveMode = widget.receiveMode;
    _selectedBankIds = {};
    if (widget.initialBankIds != null && widget.initialBankIds!.isNotEmpty) {
      _selectedBankIds.addAll(widget.initialBankIds!);
    } else if (widget.state.banks.isNotEmpty) {
      _selectedBankIds.add(widget.state.banks.first.id);
    }
    _pulseCtrl = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 2200),
    )..repeat();

    _peripheralChannel.setMethodCallHandler(_handlePeripheralCall);

    _isScanningSub = FlutterBluePlus.isScanning.listen((s) {
      if (mounted) setState(() => _scanning = s);
    });
    _scanSub = FlutterBluePlus.scanResults.listen((list) {
      if (!mounted) return;
      final map = <String, ScanResult>{};
      for (final r in list) {
        final isReceiver = _isAdvertisingReceiver(r);
        // 打开了接收界面的设备（广播了小新题库 UUID）无条件保留；
        // 其他设备过滤掉弱信号和无名称的未知设备
        if (!isReceiver) {
          if (r.rssi < _minRssi) continue;
          if (!_hasDeviceName(r)) continue;
        }
        map[r.device.remoteId.str] = r;
      }
      final sorted = map.values.toList()
        ..sort((a, b) {
          final pa = _devicePriority(a);
          final pb = _devicePriority(b);
          if (pa != pb) return pb - pa;
          return b.rssi.compareTo(a.rssi);
        });
      setState(() => _results = sorted);
    });

    if (_receiveMode) {
      _startAdvertising();
    } else {
      _startScan();
    }
  }

  @override
  void dispose() {
    _peripheralChannel.setMethodCallHandler(null);
    _stopAdvertising();
    _scanSub?.cancel();
    _isScanningSub?.cancel();
    FlutterBluePlus.stopScan().catchError((_) {});
    _pulseCtrl.dispose();
    super.dispose();
  }

  String _formatBytes(int n) {
    if (n < 1024) return '$n B';
    return '${(n / 1024).toStringAsFixed(1)} KB';
  }

  Future<dynamic> _handlePeripheralCall(MethodCall call) async {
    if (call.method == 'onReceiveProgress') {
      final args = call.arguments as Map?;
      final recv = (args?['receivedBytes'] as num?)?.toInt() ?? 0;
      final total = (args?['totalBytes'] as num?)?.toInt() ?? 0;
      final sender = args?['sender']?.toString() ?? '附近设备';
      if (!mounted) return;
      setState(() {
        _receiving = true;
        _receiveBytes = recv;
        _receiveTotalBytes = total;
        if (total > 0) {
          final pct = ((recv / total) * 100).clamp(0, 100).round();
          _statusTip = '正在接收来自 $sender 的题库（$pct%）';
        } else {
          _statusTip = '正在接收来自 $sender 的题库（${_formatBytes(recv)}）';
        }
      });
      return;
    }
    if (call.method == 'onPayloadReceived') {
      final args = call.arguments as Map?;
      final payload = args?['payload']?.toString() ?? '';
      final sender = args?['sender']?.toString() ?? '附近设备';
      if (payload.isEmpty) return;
      try {
        final banks = ShareCodeService.decodeBanks(payload);
        for (final b in banks) {
          await widget.state.addOrUpdateBank(b);
        }
        if (!mounted) return;
        final totalQ = banks.fold<int>(0, (sum, b) => sum + b.questions.length);
        String setSuffix = '';
        final pickedSet = await showBankSetPickerDialog(
          context: context,
          state: widget.state,
          title: '蓝牙接收完成，放到哪个题库集？',
          subtitle: banks.length == 1
              ? '《${banks.first.title}》（$totalQ 题）'
              : '共 ${banks.length} 个题库（$totalQ 题）',
        );
        if (pickedSet != null && mounted) {
          await widget.state.moveBanksToSet(banks.map((b) => b.id), pickedSet);
          if (pickedSet.isNotEmpty) {
            final setName = widget.state.bankSets
                .where((bs) => bs.id == pickedSet)
                .map((bs) => bs.name)
                .firstOrNull;
            if (setName != null) setSuffix = '，已移入「$setName」';
          }
        }
        if (!mounted) return;
        final msg = banks.length == 1
            ? '已接收来自 $sender 的《${banks.first.title}》（$totalQ 题）$setSuffix'
            : '已接收来自 $sender 的 ${banks.length} 个题库（共 $totalQ 题）$setSuffix';
        setState(() {
          _receiving = false;
          _receiveBytes = 0;
          _receiveTotalBytes = 0;
          _statusTip = msg;
        });
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(content: Text(msg)),
        );
      } catch (e) {
        if (!mounted) return;
        setState(() => _statusTip = '收到数据包但解析失败：$e');
      }
    }
  }

  Future<void> _startAdvertising() async {
    final ok = await _ensureBleReady(needAdvertise: true);
    if (!ok) return;
    try {
      final started =
          await _peripheralChannel.invokeMethod<bool>('startAdvertising') ?? false;
      if (!mounted) return;
      setState(() {
        _advertising = started;
        _statusTip = started
            ? '已开启接收广播，等待附近设备发送…'
            : '当前设备不支持 BLE 外设广播，可改用下方口令粘贴导入';
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _advertising = false;
        _statusTip = '未能启动 BLE 广播，可改用下方口令粘贴导入';
      });
    }
  }

  Future<void> _stopAdvertising() async {
    try {
      await _peripheralChannel.invokeMethod<bool>('stopAdvertising');
    } catch (e) { debugPrint('[bt_share_screen] $e'); }
    if (mounted) {
      setState(() => _advertising = false);
    }
  }

  bool _isAdvertisingReceiver(ScanResult r) =>
      r.advertisementData.serviceUuids.contains(_serviceUuid) ||
      r.advertisementData.serviceUuids.contains(_legacyServiceUuid);

  bool _hasDeviceName(ScanResult r) =>
      r.device.platformName.trim().isNotEmpty ||
      r.advertisementData.advName.trim().isNotEmpty;

  int _devicePriority(ScanResult r) {
    if (_isAdvertisingReceiver(r)) return 2;
    final name = _rawName(r).toLowerCase();
    if (name.contains('xiaoxin') || name.contains('小新')) return 1;
    return 0;
  }

  bool _isXiaoxintikuDevice(ScanResult r) => _devicePriority(r) > 0;

  String _rawName(ScanResult r) {
    final n1 = r.device.platformName.trim();
    if (n1.isNotEmpty) return n1;
    return r.advertisementData.advName.trim();
  }

  String _displayName(ScanResult r) {
    final n = _rawName(r);
    if (n.isNotEmpty) return n;
    if (_isAdvertisingReceiver(r)) return '附近小新题库';
    final idStr = r.device.remoteId.str;
    return '设备 (${idStr.substring(idStr.length > 5 ? idStr.length - 5 : 0)})';
  }

  String _signalLabel(int rssi) {
    if (rssi >= -65) return '信号强 ($rssi dBm)';
    if (rssi >= -76) return '信号中 ($rssi dBm)';
    return '信号较弱 ($rssi dBm)';
  }

  List<QuestionBank> get _pickedBanks =>
      widget.state.banks.where((b) => _selectedBankIds.contains(b.id)).toList();

  int get _pickedQuestionCount =>
      _pickedBanks.fold<int>(0, (sum, b) => sum + b.questions.length);

  Future<bool> _ensureBleReady({bool needAdvertise = false}) async {
    final perms = <Permission>[
      Permission.bluetoothScan,
      Permission.bluetoothConnect,
      Permission.locationWhenInUse,
      if (needAdvertise) Permission.bluetoothAdvertise,
    ];
    final statuses = await perms.request();
    final scanOk = statuses[Permission.bluetoothScan]?.isGranted == true ||
        statuses[Permission.bluetoothScan]?.isLimited == true;
    final connOk = statuses[Permission.bluetoothConnect]?.isGranted == true ||
        statuses[Permission.bluetoothConnect]?.isLimited == true;
    if (!scanOk && !connOk) {
      if (mounted) {
        setState(() => _statusTip = '未授予蓝牙扫描/连接权限，请在系统设置中开启');
      }
      return false;
    }
    BluetoothAdapterState state;
    try {
      state = await FlutterBluePlus.adapterState
          .firstWhere((s) => s != BluetoothAdapterState.unknown)
          .timeout(const Duration(seconds: 3));
    } catch (_) {
      state = BluetoothAdapterState.unknown;
    }
    if (state != BluetoothAdapterState.on) {
      if (mounted) {
        setState(() => _statusTip = '请先打开手机蓝牙');
      }
      return false;
    }
    return true;
  }

  Future<void> _startScan() async {
    if (_scanning) return;
    setState(() {
      _statusTip = '';
      _results = [];
    });
    final ok = await _ensureBleReady();
    if (!ok) return;
    try {
      _pulseCtrl
        ..reset()
        ..repeat();
      await FlutterBluePlus.startScan(timeout: const Duration(seconds: 12));
    } catch (e) {
      if (mounted) setState(() => _statusTip = '扫描失败：$e');
    }
  }

  Future<void> _sendToDevice(ScanResult r) async {
    final banks = _pickedBanks;
    if (banks.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先勾选至少一个题库')),
      );
      return;
    }
    final targetName = _displayName(r);
    final payload = ShareCodeService.encodeBanks(banks);
    final payloadBodyBytes = utf8.encode('$payload\n');
    final headerBytes = utf8.encode('LEN:${payloadBodyBytes.length}\n');
    final payloadBytes = Uint8List(headerBytes.length + payloadBodyBytes.length)
      ..setRange(0, headerBytes.length, headerBytes)
      ..setRange(headerBytes.length, headerBytes.length + payloadBodyBytes.length, payloadBodyBytes);
    final bankSummary = banks.length == 1
        ? '《${banks.first.title}》'
        : '${banks.length} 个题库（共 $_pickedQuestionCount 题）';

    setState(() {
      _sending = true;
      _sendProgress = 0.05;
      _statusTip = '正在连接 $targetName…';
    });

    final BluetoothDevice dev = r.device;
    bool sentViaGatt = false;
    try {
      await FlutterBluePlus.stopScan();
      await dev.connect(timeout: const Duration(seconds: 10));
      await Future.delayed(const Duration(milliseconds: 250));

      if (mounted) {
        setState(() {
          _sendProgress = 0.16;
          _statusTip = '正在发现接收服务…';
        });
      }
      List<BluetoothService> services = [];
      BluetoothCharacteristic? targetChar;
      for (int attempt = 0; attempt < 3 && targetChar == null; attempt++) {
        services = await dev.discoverServices();
        for (final svc in services) {
          if (svc.uuid == _serviceUuid || svc.uuid == _legacyServiceUuid) {
            for (final c in svc.characteristics) {
              if ((c.uuid == _charUuid || c.uuid == _legacyCharUuid) &&
                  (c.properties.write || c.properties.writeWithoutResponse)) {
                targetChar = c;
                break;
              }
            }
            targetChar ??= svc.characteristics
                .where((c) => c.properties.write || c.properties.writeWithoutResponse)
                .firstOrNull;
          }
          if (targetChar != null) break;
        }
        if (targetChar == null && attempt < 2) {
          await Future.delayed(const Duration(milliseconds: 400));
        }
      }

      if (targetChar != null) {
        int mtu = 23;
        try {
          mtu = await dev.requestMtu(512);
        } catch (e) { debugPrint('[bt_share_screen] $e'); }
        final chunkSize = (mtu - 3).clamp(20, 240);
        if (mounted) {
          setState(() {
            _sendProgress = 0.25;
            _statusTip = '正在传输至 $targetName（MTU $mtu）…';
          });
        }
        final total = payloadBytes.length;
        // 优先使用有应答写入（ACK 流控），避免高速连发塞爆小程序接收缓冲导致闪退
        final useWriteWithResponse = targetChar.properties.write;
        final withoutResponse = !useWriteWithResponse;
        int lastUiMs = 0;
        for (int offset = 0; offset < total; offset += chunkSize) {
          final end = (offset + chunkSize > total) ? total : offset + chunkSize;
          final chunk = payloadBytes.sublist(offset, end);
          try {
            await targetChar.write(
              chunk,
              withoutResponse: withoutResponse,
            );
          } catch (_) {
            await Future.delayed(const Duration(milliseconds: 100));
            await targetChar.write(
              chunk,
              withoutResponse: withoutResponse,
            );
          }
          if (withoutResponse) {
            await Future.delayed(const Duration(milliseconds: 20));
          }
          final nowMs = DateTime.now().millisecondsSinceEpoch;
          if (mounted && (nowMs - lastUiMs >= 150 || end == total)) {
            lastUiMs = nowMs;
            setState(() {
              _sendProgress = 0.25 + 0.75 * (end / total);
              _statusTip =
                  '正在发送至 $targetName（${((end / total) * 100).round()}%）';
            });
          }
        }
        // 尾部缓冲等待，确保最后一包 \n 被对端完整接收并回复后再断开
        await Future.delayed(const Duration(milliseconds: 1000));
        sentViaGatt = true;
      }
    } catch (_) {
      sentViaGatt = false;
    } finally {
      try {
        await dev.disconnect();
      } catch (e) { debugPrint('[bt_share_screen] $e'); }
      if (mounted) setState(() => _sending = false);
    }

    if (!mounted) return;
    if (sentViaGatt) {
      setState(() => _statusTip = '已通过 BLE 发送 $bankSummary 至 $targetName');
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        SnackBar(content: Text('已发送 $bankSummary 至 $targetName')),
      );
    } else {
      await Clipboard.setData(ClipboardData(text: payload));
      setState(() => _statusTip = '$targetName 未开放 GATT 接收服务，已复制传输口令');
      if (!mounted) return;
      await showAppModal(
        context: context,
        palette: widget.state.palette,
        badgeText: 'BLE 连接提示',
        title: '未检测到接收服务',
        content:
            '已尝试连接 $targetName，但对方未开启小新题库 GATT 接收特征值。\n\n已将 $bankSummary 的传输口令复制到剪贴板，对方在接收端粘贴即可导入（未弹出系统分享面板）。',
        confirmText: '知道了',
      );
    }
  }

  /// 统一发送与接收模式的顶部雷达 Hero 卡片（多层扩散波纹 + 旋转扫描弧 + 呼吸图标）
  Widget _buildHeroCard({
    required AppPalette p,
    required IconData icon,
    required String title,
    required String subtitle,
    required List<String> pills,
    required bool animating,
  }) {
    final onBar = onBarColor(p);
    return Container(
      padding: const EdgeInsets.fromLTRB(18, 22, 18, 20),
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color.lerp(p.bar, Colors.white, p.isDark ? 0.04 : 0.06)!,
            p.bar,
            Color.lerp(p.bar, Colors.black, p.isDark ? 0.22 : 0.16)!,
          ],
        ),
        borderRadius: BorderRadius.circular(22),
      ),
      child: Column(
        children: [
          SizedBox(
            height: 88,
            width: 88,
            child: RepaintBoundary(
              child: AnimatedBuilder(
                animation: _pulseCtrl,
                builder: (_, __) {
                final t = _pulseCtrl.value;
                final breathe = animating
                    ? (1.0 + 0.06 * math.sin(t * 2 * math.pi))
                    : 1.0;
                return CustomPaint(
                  painter: _BtRadarPainter(
                    phase: t,
                    color: onBar,
                    active: animating,
                    isReceive: _receiveMode,
                  ),
                  child: Center(
                    child: Transform.scale(
                      scale: breathe,
                      child: Container(
                        width: 44,
                        height: 44,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          color: onBar.withValues(alpha: animating ? 0.20 : 0.12),
                          border: Border.all(
                            color: onBar.withValues(alpha: 0.42),
                            width: 1.2,
                          ),
                        ),
                        alignment: Alignment.center,
                        child: Icon(icon, color: onBar, size: 24),
                      ),
                    ),
                  ),
                  );
                },
              ),
            ),
          ),
          const SizedBox(height: 10),
          Text(
            title,
            style: TextStyle(
              fontSize: 18,
              fontWeight: FontWeight.w800,
              color: onBar,
            ),
          ),
          if (subtitle.isNotEmpty) ...[
            const SizedBox(height: 4),
            Text(
              subtitle,
              style: TextStyle(
                fontSize: 12.5,
                color: onBar.withValues(alpha: 0.78),
              ),
            ),
          ],
          if (pills.isNotEmpty) ...[
            const SizedBox(height: 12),
            Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                for (int i = 0; i < pills.length; i++) ...[
                  if (i > 0) const SizedBox(width: 8),
                  _heroPill(pills[i], p),
                ],
              ],
            ),
          ],
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final picked = _pickedBanks;
    final visible = _showAllDevices
        ? _results
        : _results.where(_isXiaoxintikuDevice).toList();

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        title: Text(_receiveMode ? '蓝牙接收题库' : '蓝牙传题库'),
        actions: [
          TextButton(
            onPressed: () {
              setState(() {
                _receiveMode = !_receiveMode;
                _statusTip = '';
              });
              if (!_receiveMode) {
                _stopAdvertising();
                _startScan();
              } else {
                FlutterBluePlus.stopScan().catchError((_) {});
                _startAdvertising();
              }
            },
            child: Text(_receiveMode ? '切到发送' : '切到接收'),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 36),
        children: [
          if (_receiveMode) ...[
            _buildHeroCard(
              p: p,
              icon: _advertising
                  ? Icons.bluetooth_connected_rounded
                  : Icons.bluetooth_searching_rounded,
              title: _advertising ? '正在等待接收题库' : '等待开启接收',
              subtitle: _advertising
                  ? '对方打开「蓝牙传题库」即可发现本机'
                  : '开启广播后可被附近小新题库优先识别',
              pills: const [],
              animating: _advertising,
            ),
            if (_receiving || _statusTip.isNotEmpty || !_advertising) ...[
              const SizedBox(height: 10),
              GlassCard(
                palette: p,
                surfaceMode: s.settings.surfaceMode,
                borderRadius: BorderRadius.circular(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    if (_receiving) ...[
                      ClipRRect(
                        borderRadius: BorderRadius.circular(8),
                        child: LinearProgressIndicator(
                          minHeight: 8,
                          value: _receiveTotalBytes > 0
                              ? (_receiveBytes / _receiveTotalBytes).clamp(0.0, 1.0)
                              : null,
                          color: p.bar,
                          backgroundColor: p.line,
                        ),
                      ),
                      const SizedBox(height: 8),
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Text(
                            _receiveTotalBytes > 0
                                ? '${_formatBytes(_receiveBytes)} / ${_formatBytes(_receiveTotalBytes)}'
                                : '已接收 ${_formatBytes(_receiveBytes)}',
                            style: TextStyle(
                              fontSize: 11.5,
                              color: p.textMuted,
                              fontFeatures: const [FontFeature.tabularFigures()],
                            ),
                          ),
                          if (_receiveTotalBytes > 0)
                            Text(
                              '${((_receiveBytes / _receiveTotalBytes) * 100).clamp(0, 100).round()}%',
                              style: TextStyle(
                                fontSize: 12.5,
                                fontWeight: FontWeight.w700,
                                color: p.bar,
                                fontFeatures: const [FontFeature.tabularFigures()],
                              ),
                            ),
                        ],
                      ),
                      const SizedBox(height: 6),
                    ],
                    Row(
                      children: [
                        Expanded(
                          child: Text(
                            _statusTip.isNotEmpty
                                ? _statusTip
                                : '点击右侧按钮开启蓝牙接收广播',
                            style: TextStyle(fontSize: 12.5, color: p.textSecondary),
                          ),
                        ),
                        if (!_advertising) ...[
                          const SizedBox(width: 8),
                          Semantics(
                            button: true,
                            label: '开启蓝牙接收广播',
                            child: Material(
                              color: Colors.transparent,
                              child: InkWell(
                                borderRadius: BorderRadius.circular(999),
                                onTap: _startAdvertising,
                                child: Padding(
                                  padding: const EdgeInsets.symmetric(vertical: 4),
                                  child: PillBadge(text: '开启广播', color: p.bar),
                                ),
                              ),
                            ),
                          ),
                        ],
                      ],
                    ),
                  ],
                ),
              ),
            ],
          ] else ...[
            _buildHeroCard(
              p: p,
              icon: Icons.bluetooth_searching_rounded,
              title: _scanning ? '正在搜寻附近设备' : '扫描完成',
              subtitle: '',
              pills: [
                '已选 ${picked.length} 个题库',
                '共 $_pickedQuestionCount 题',
              ],
              animating: _scanning,
            ),
            if (_sending || _statusTip.isNotEmpty) ...[
              const SizedBox(height: 10),
              GlassCard(
                palette: p,
                surfaceMode: s.settings.surfaceMode,
                borderRadius: BorderRadius.circular(14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    if (_sending) ...[
                      ClipRRect(
                        borderRadius: BorderRadius.circular(8),
                        child: LinearProgressIndicator(
                          minHeight: 8,
                          value: _sendProgress,
                          color: p.bar,
                          backgroundColor: p.line,
                        ),
                      ),
                      const SizedBox(height: 6),
                    ],
                    Text(
                      _statusTip,
                      style: TextStyle(fontSize: 12.5, color: p.textSecondary),
                    ),
                  ],
                ),
              ),
            ],
            const SizedBox(height: 12),
            GlassCard(
              palette: p,
              surfaceMode: s.settings.surfaceMode,
              borderRadius: BorderRadius.circular(20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Text(
                        '附近蓝牙设备（${visible.length}）',
                        style: TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: p.textPrimary,
                        ),
                      ),
                      const Spacer(),
                      Semantics(
                        button: true,
                        label: _showAllDevices ? '切换为仅显示接收端' : '切换为显示全部设备',
                        child: Material(
                          color: Colors.transparent,
                          child: InkWell(
                            borderRadius: BorderRadius.circular(999),
                            onTap: () => setState(
                                () => _showAllDevices = !_showAllDevices),
                            child: Padding(
                              padding: const EdgeInsets.symmetric(vertical: 4),
                              child: PillBadge(
                                text: _showAllDevices ? '全部设备' : '仅接收端',
                                color: p.bar,
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Semantics(
                        button: true,
                        label: _scanning ? '正在扫描' : '重新扫描附近蓝牙设备',
                        child: Material(
                          color: Colors.transparent,
                          child: InkWell(
                            borderRadius: BorderRadius.circular(999),
                            onTap: _scanning ? null : _startScan,
                            child: Padding(
                              padding: const EdgeInsets.symmetric(vertical: 4),
                              child: PillBadge(
                                text: _scanning ? '扫描中' : '重扫',
                                color: p.textSecondary,
                              ),
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 10),
                  if (visible.isEmpty)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 18),
                      child: Center(
                        child: Text(
                          _scanning
                              ? '正在搜索附近的接收设备（已过滤弱信号与未知设备）…'
                              : '暂未发现可用设备，请确认对方已打开接收界面后点「重扫」',
                          textAlign: TextAlign.center,
                          style: TextStyle(fontSize: 12.5, color: p.textMuted),
                        ),
                      ),
                    )
                  else
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxHeight: 260),
                      child: Scrollbar(
                        child: ListView.separated(
                          shrinkWrap: true,
                          primary: false,
                          itemCount: visible.length,
                          separatorBuilder: (_, __) =>
                              const SizedBox(height: 8),
                          itemBuilder: (_, idx) {
                            final r = visible[idx];
                            final isRecv = _isAdvertisingReceiver(r);
                            final match = _isXiaoxintikuDevice(r);
                            return Container(
                              padding: const EdgeInsets.symmetric(
                                  horizontal: 12, vertical: 10),
                              decoration: BoxDecoration(
                                color: Color.alphaBlend(
                                  p.bar.withValues(
                                      alpha: isRecv
                                          ? 0.14
                                          : (match ? 0.09 : 0.04)),
                                  p.card,
                                ),
                                borderRadius: BorderRadius.circular(14),
                                border: Border.all(
                                  color: isRecv
                                      ? p.bar
                                      : (match
                                          ? p.bar.withValues(alpha: 0.45)
                                          : p.line),
                                  width: isRecv ? 1.3 : 1,
                                ),
                              ),
                              child: Row(
                                children: [
                                  Icon(
                                    isRecv || match
                                        ? Icons.school_rounded
                                        : Icons.bluetooth_rounded,
                                    color: isRecv || match ? p.bar : p.textMuted,
                                    size: 22,
                                  ),
                                  const SizedBox(width: 10),
                                  Expanded(
                                    child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                        Row(
                                          children: [
                                            Flexible(
                                              child: Text(
                                                _displayName(r),
                                                maxLines: 1,
                                                overflow: TextOverflow.ellipsis,
                                                style: TextStyle(
                                                  fontSize: 14,
                                                  fontWeight: FontWeight.w700,
                                                  color: p.textPrimary,
                                                ),
                                              ),
                                            ),
                                            if (isRecv) ...[
                                              const SizedBox(width: 6),
                                              const PillBadge(
                                                text: '接收中',
                                                color: Color(0xFF10B981),
                                              ),
                                            ],
                                          ],
                                        ),
                                        Text(
                                          _signalLabel(r.rssi),
                                          style: TextStyle(
                                            fontSize: 11.5,
                                            color: p.textMuted,
                                          ),
                                        ),
                                      ],
                                    ),
                                  ),
                                  MiniBtn(
                                    label: '发送',
                                    palette: p,
                                    primary: true,
                                    padding: const EdgeInsets.symmetric(
                                        horizontal: 16, vertical: 8),
                                    onTap:
                                        _sending ? null : () => _sendToDevice(r),
                                  ),
                                ],
                              ),
                            );
                          },
                        ),
                      ),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 12),
            GlassCard(
              palette: p,
              surfaceMode: s.settings.surfaceMode,
              borderRadius: BorderRadius.circular(20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Text(
                        '勾选要发送的题库（已选 ${picked.length}）',
                        style: TextStyle(
                          fontSize: 14.5,
                          fontWeight: FontWeight.w700,
                          color: p.textPrimary,
                        ),
                      ),
                      const Spacer(),
                      TextButton(
                        onPressed: () {
                          final all =
                              _selectedBankIds.length == s.banks.length;
                          setState(() {
                            if (all) {
                              _selectedBankIds.clear();
                            } else {
                              _selectedBankIds
                                  .addAll(s.banks.map((b) => b.id));
                            }
                          });
                        },
                        child: Text(
                          _selectedBankIds.length == s.banks.length
                              ? '清空'
                              : '全选',
                        ),
                      ),
                    ],
                  ),
                  ...s.banks.map((b) {
                    final checked = _selectedBankIds.contains(b.id);
                    return CheckboxListTile(
                      contentPadding: EdgeInsets.zero,
                      dense: true,
                      value: checked,
                      activeColor: p.bar,
                      title: Text(
                        b.title,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 13.5,
                          fontWeight: FontWeight.w600,
                          color: p.textPrimary,
                        ),
                      ),
                      subtitle: Text('${b.questions.length} 题',
                          style: TextStyle(fontSize: 12, color: p.textMuted)),
                      onChanged: (v) {
                        setState(() {
                          if (v == true) {
                            _selectedBankIds.add(b.id);
                          } else {
                            _selectedBankIds.remove(b.id);
                          }
                        });
                      },
                    );
                  }),
                ],
              ),
            ),
          ],
        ],
      ),
    );
  }

  Widget _heroPill(String text, AppPalette p) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.16),
        borderRadius: BorderRadius.circular(999),
      ),
      child: Text(
        text,
        style: TextStyle(
          fontSize: 12,
          fontWeight: FontWeight.w600,
          color: onBarColor(p),
        ),
      ),
    );
  }
}

class _BtRadarPainter extends CustomPainter {
  final double phase;
  final Color color;
  final bool active;
  final bool isReceive;

  const _BtRadarPainter({
    required this.phase,
    required this.color,
    required this.active,
    required this.isReceive,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final maxR = size.width / 2;

    // 静态底环
    canvas.drawCircle(
      center,
      maxR * 0.72,
      Paint()
        ..color = color.withValues(alpha: 0.14)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.0,
    );

    if (!active) return;

    // 三层错峰扩散波纹
    for (int i = 0; i < 3; i++) {
      final p = (phase + i / 3.0) % 1.0;
      final r = 22.0 + (maxR - 22.0) * p;
      final alpha = (1.0 - p) * (1.0 - p) * 0.55;
      canvas.drawCircle(
        center,
        r,
        Paint()
          ..color = color.withValues(alpha: alpha)
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.4,
      );
    }

    // 旋转雷达扫描扇弧（发送端顺时针，接收端柔和反向双弧）
    final rect = Rect.fromCircle(center: center, radius: maxR * 0.78);
    final angle = (isReceive ? -1 : 1) * phase * 2 * math.pi;
    final sweepPaint = Paint()
      ..shader = SweepGradient(
        startAngle: 0,
        endAngle: 2 * math.pi,
        tileMode: TileMode.clamp,
        colors: [
          color.withValues(alpha: 0.0),
          color.withValues(alpha: 0.65),
        ],
        stops: const [0.0, 0.28],
        transform: GradientRotation(angle),
      ).createShader(rect)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.6
      ..strokeCap = StrokeCap.round;

    canvas.drawArc(rect, angle, math.pi * 0.56, false, sweepPaint);
  }

  @override
  bool shouldRepaint(covariant _BtRadarPainter old) =>
      old.phase != phase ||
      old.active != active ||
      old.color != color ||
      old.isReceive != isReceive;
}
