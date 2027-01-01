import 'dart:typed_data';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../services/lan_transfer_service.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/bank_set_picker.dart';
import '../widgets/mini_components.dart';

/// 局域网 Wi-Fi 快传页面：
/// - 发送端：自动开启本地临时热点（无需路由器/流量），生成连接口令供接收端一键接入。
/// - 接收端：粘贴口令（或手动输入热点/直链），自动连接发送端热点并拉取 `.xxt` 题库包。
class LanTransferScreen extends StatefulWidget {
  final AppState state;
  final bool receiveMode;
  final List<String>? preselectedBankIds;

  const LanTransferScreen({
    super.key,
    required this.state,
    this.receiveMode = false,
    this.preselectedBankIds,
  });

  @override
  State<LanTransferScreen> createState() => _LanTransferScreenState();
}

class _LanTransferScreenState extends State<LanTransferScreen> {
  final LanTransferService _service = LanTransferService();
  late bool _receiveMode;
  bool _autoHotspot = true;
  bool _starting = false;
  bool _receiving = false;
  String _statusMsg = '';
  int _downloads = 0;
  HotspotShareInfo? _shareInfo;
  late Set<String> _selectedIds;

  final TextEditingController _codeCtrl = TextEditingController();

  AppState get state => widget.state;

  @override
  void initState() {
    super.initState();
    _receiveMode = widget.receiveMode;
    if (widget.preselectedBankIds != null && widget.preselectedBankIds!.isNotEmpty) {
      _selectedIds = widget.preselectedBankIds!.toSet();
    } else {
      _selectedIds = state.banks.map((b) => b.id).toSet();
    }
  }

  @override
  void dispose() {
    _codeCtrl.dispose();
    _service.stopServer();
    LanTransferService.disconnectNativeHotspot();
    super.dispose();
  }

  Future<void> _startSend() async {
    final chosen = state.banks.where((b) => _selectedIds.contains(b.id)).toList();
    if (chosen.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('请至少选择一个要发送的题库')),
      );
      return;
    }
    setState(() {
      _starting = true;
      _statusMsg = _autoHotspot ? '正在开启本地热点并启动传输服务…' : '正在启动局域网传输服务…';
    });
    try {
      final info = await _service.startServer(
        banks: chosen,
        autoHotspot: _autoHotspot,
        onDownload: (count) {
          if (mounted) {
            setState(() => _downloads = count);
          }
        },
      );
      if (!mounted) return;
      setState(() {
        _shareInfo = info;
        _downloads = 0;
        if (_autoHotspot && !_service.hotspotActive) {
          final reason = _service.lastHotspotError.trim();
          _statusMsg = reason.isNotEmpty
              ? '热点未能自动开启（$reason），已切换为当前局域网 Wi-Fi 直传模式'
              : '热点未能自动开启，已切换为当前局域网 Wi-Fi 直传模式';
        } else if (_service.hotspotActive && _service.beaconActive) {
          _statusMsg = '热点与蓝牙握手均已开启，接收端点击「蓝牙自动发现并接收」即可连接';
        } else if (_service.hotspotActive) {
          _statusMsg = '热点已就绪（蓝牙广播未开启），请将下方口令发给接收端';
        } else {
          _statusMsg = '服务已就绪，接收端连接同一 Wi-Fi 后可下载';
        }
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _statusMsg = '启动失败：${e.toString().replaceFirst('Exception: ', '')}');
    } finally {
      if (mounted) setState(() => _starting = false);
    }
  }

  Future<void> _stopSend() async {
    await _service.stopServer();
    if (!mounted) return;
    setState(() {
      _shareInfo = null;
      _statusMsg = '已停止快传并关闭临时热点';
      _downloads = 0;
    });
  }

  Future<void> _copyText(String value, String label) async {
    await Clipboard.setData(ClipboardData(text: value));
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text('已复制$label')),
    );
  }

  Future<void> _receiveViaBluetooth() async {
    setState(() {
      _receiving = true;
      _statusMsg = '正在通过蓝牙搜索附近的发送端…';
    });
    try {
      final info = await LanTransferService.scanAndReadHotspotToken(
        timeout: const Duration(seconds: 12),
        onStatus: (msg) {
          if (mounted) setState(() => _statusMsg = msg);
        },
      );
      if (info == null) {
        if (!mounted) return;
        setState(() {
          _receiving = false;
          _statusMsg = '未发现开启蓝牙握手的发送端，可重试或改用下方口令粘贴';
        });
        return;
      }
      _codeCtrl.text = info.encode();
      await _connectAndDownload(info);
    } catch (e) {
      await LanTransferService.disconnectNativeHotspot();
      if (!mounted) return;
      setState(() {
        _receiving = false;
        _statusMsg = '蓝牙握手失败：${e.toString().replaceFirst('Exception: ', '')}';
      });
    }
  }

  Future<void> _receiveAndImport() async {
    final parsed = HotspotShareInfo.tryParse(_codeCtrl.text);
    if (parsed == null) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('请粘贴有效的 XXTWIFI: 口令或 http:// 地址')),
      );
      return;
    }
    await _connectAndDownload(parsed);
  }

  Future<void> _connectAndDownload(HotspotShareInfo parsed) async {
    setState(() {
      _receiving = true;
      _statusMsg = parsed.ssid.isNotEmpty
          ? '正在自动连接发送端热点 ${parsed.ssid}…'
          : '正在连接发送端下载题库…';
    });

    try {
      Uint8List bytes;
      if (parsed.ssid.isNotEmpty) {
        final conn = await LanTransferService.connectNativeHotspot(
          ssid: parsed.ssid,
          password: parsed.password,
        );
        if (!conn.ok) {
          throw Exception(conn.error.isEmpty ? '连接热点失败' : conn.error);
        }
        if (!mounted) return;
        setState(() => _statusMsg = '已连上热点，正在高速下载题库…');
        bytes = await LanTransferService.fetchOverHotspot(parsed.bundleUrl);
      } else {
        bytes = await LanTransferService.fetchDirect(parsed.baseUrl);
      }

      if (!mounted) return;
      setState(() => _statusMsg = '正在解析并合并题库…');
      final res = await state.importArchiveBytes(bytes);

      if (parsed.ssid.isNotEmpty) {
        await LanTransferService.disconnectNativeHotspot();
      }

      if (!mounted) return;
      setState(() => _statusMsg = '接收完成：共 ${res.banks.length} 个题库');

      if (res.banks.isNotEmpty) {
        final targetSet = await showBankSetPickerDialog(
          context: context,
          state: state,
          title: '选择接收题库的目标分组',
          subtitle: '已接收 ${res.banks.length} 个题库',
        );
        if (targetSet != null && targetSet.isNotEmpty) {
          await state.moveBanksToSet(
            res.banks.map((b) => b.id).toList(),
            targetSet,
          );
        }
      }
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('已导入 ${res.banks.length} 个题库')),
      );
    } catch (e) {
      await LanTransferService.disconnectNativeHotspot();
      if (!mounted) return;
      setState(() => _statusMsg = '接收失败：${e.toString().replaceFirst('Exception: ', '')}');
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(_statusMsg)),
      );
    } finally {
      if (mounted) setState(() => _receiving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('Wi-Fi 热点快传')),
      body: SafeArea(
        top: false,
        child: ListView(
        padding: const EdgeInsets.only(bottom: 48),
        children: [
          PageHead(
            palette: p,
            tag: '免流量高速',
            title: _receiveMode ? '自动连热点接收' : '开热点高速发送',
          ),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 720),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    SegmentedButton<bool>(
                      segments: const [
                        ButtonSegment(
                          value: false,
                          icon: Icon(Icons.wifi_tethering_rounded),
                          label: Text('我要发送'),
                        ),
                        ButtonSegment(
                          value: true,
                          icon: Icon(Icons.wifi_find_rounded),
                          label: Text('我要接收'),
                        ),
                      ],
                      selected: {_receiveMode},
                      onSelectionChanged: (s) {
                        if (_service.isRunning) _stopSend();
                        setState(() {
                          _receiveMode = s.first;
                          _statusMsg = '';
                        });
                      },
                    ),
                    const SizedBox(height: 16),
                    if (!_receiveMode) _buildSenderView(p) else _buildReceiverView(p),
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
      ),
    );
  }

  Widget _buildSenderView(AppPalette p) {
    final running = _shareInfo != null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GlassCard(
          palette: p,
          surfaceMode: state.settings.surfaceMode,
          borderRadius: BorderRadius.circular(20),
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(
                  '自动开启本地热点',
                  style: TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.w700,
                    color: p.textPrimary,
                  ),
                ),
                subtitle: Text(
                  '为接收端创建临时 Wi-Fi 热点，接收端输入口令后自动连接',
                  style: TextStyle(fontSize: 12, color: p.textMuted),
                ),
                value: _autoHotspot,
                onChanged: running ? null : (v) => setState(() => _autoHotspot = v),
              ),
              if (!running) ...[
                const Divider(height: 20),
                Row(
                  children: [
                    Text(
                      '选择发送题库（${_selectedIds.length}/${state.banks.length}）',
                      style: TextStyle(
                        fontSize: 13.5,
                        fontWeight: FontWeight.w600,
                        fontFeatures: const [FontFeature.tabularFigures()],
                        color: p.textPrimary,
                      ),
                    ),
                    const Spacer(),
                    TextButton(
                      onPressed: () {
                        setState(() {
                          if (_selectedIds.length == state.banks.length) {
                            _selectedIds.clear();
                          } else {
                            _selectedIds = state.banks.map((b) => b.id).toSet();
                          }
                        });
                      },
                      child: Text(
                        _selectedIds.length == state.banks.length ? '全不选' : '全选',
                      ),
                    ),
                  ],
                ),
                ...state.banks.map((b) {
                  final checked = _selectedIds.contains(b.id);
                  return CheckboxListTile(
                    dense: true,
                    contentPadding: EdgeInsets.zero,
                    value: checked,
                    onChanged: (v) {
                      setState(() {
                        if (v == true) {
                          _selectedIds.add(b.id);
                        } else {
                          _selectedIds.remove(b.id);
                        }
                      });
                    },
                    title: Text(
                      b.title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(fontSize: 13.5, color: p.textPrimary),
                    ),
                    subtitle: Text(
                      '${b.questions.length} 题',
                      style: TextStyle(fontSize: 11.5, color: p.textMuted),
                    ),
                  );
                }),
                const SizedBox(height: 12),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    onPressed: _starting ? null : _startSend,
                    icon: _starting
                        ? SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(
                              strokeWidth: 2,
                              color: onBarColor(p),
                            ),
                          )
                        : const Icon(Icons.wifi_tethering_rounded),
                    label: Text(_starting ? '正在开启…' : '开启热点并开始发送'),
                  ),
                ),
              ],
            ],
          ),
        ),
        if (running) ...[
          const SizedBox(height: 14),
          GlassCard(
            palette: p,
            surfaceMode: state.settings.surfaceMode,
            borderRadius: BorderRadius.circular(20),
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Semantics(
                      label: _service.hotspotActive ? '热点状态：已开启' : '传输状态：Wi-Fi 直传中',
                      child: PillBadge(
                        text: _service.hotspotActive ? '热点已开启' : 'Wi-Fi 直传中',
                        color: p.success,
                      ),
                    ),
                    if (_service.beaconActive) ...[
                      const SizedBox(width: 6),
                      Semantics(
                        label: '蓝牙自动握手已开启',
                        child: PillBadge(
                          text: '蓝牙握手',
                          color: p.accent,
                        ),
                      ),
                    ],
                    const Spacer(),
                    Text(
                      '已传输 $_downloads 次',
                      style: TextStyle(
                        fontSize: 12.5,
                        fontFeatures: const [FontFeature.tabularFigures()],
                        color: p.textMuted,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 12),
                if (_shareInfo!.ssid.isNotEmpty) ...[
                  Text(
                    '热点名称：${_shareInfo!.ssid}',
                    style: TextStyle(
                      fontSize: 14,
                      fontWeight: FontWeight.w600,
                      color: p.textPrimary,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    '热点密码：${_shareInfo!.password}',
                    style: TextStyle(fontSize: 13.5, color: p.textPrimary),
                  ),
                  const SizedBox(height: 4),
                ],
                Text(
                  '下载地址：${_shareInfo!.baseUrl}',
                  style: TextStyle(fontSize: 12.5, color: p.textMuted),
                ),
                const SizedBox(height: 12),
                Container(
                  padding: const EdgeInsets.all(10),
                  decoration: BoxDecoration(
                    color: p.bg,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: SelectableText(
                    _shareInfo!.encode(),
                    maxLines: 3,
                    style: TextStyle(
                      fontSize: 11.5,
                      color: p.textPrimary,
                      fontFamily: 'monospace',
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                Row(
                  children: [
                    Expanded(
                      child: FilledButton.icon(
                        onPressed: () => _copyText(_shareInfo!.encode(), '自动连接口令'),
                        icon: const Icon(Icons.copy_rounded, size: 17),
                        label: const Text('复制连接口令'),
                      ),
                    ),
                    const SizedBox(width: 10),
                    OutlinedButton.icon(
                      onPressed: _stopSend,
                      icon: const Icon(Icons.stop_circle_outlined, size: 17),
                      label: const Text('停止', maxLines: 1, overflow: TextOverflow.ellipsis),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ],
        if (_statusMsg.isNotEmpty) ...[
          const SizedBox(height: 12),
          Text(
            _statusMsg,
            textAlign: TextAlign.center,
            style: TextStyle(fontSize: 12.5, color: p.textMuted),
          ),
        ],
      ],
    );
  }

  Widget _buildReceiverView(AppPalette p) {
    return GlassCard(
      palette: p,
      surfaceMode: state.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SizedBox(
            width: double.infinity,
            child: FilledButton.icon(
              onPressed: _receiving ? null : _receiveViaBluetooth,
              icon: _receiving
                  ? SizedBox(
                      width: 16,
                      height: 16,
                      child: CircularProgressIndicator(
                        strokeWidth: 2,
                        color: onBarColor(p),
                      ),
                    )
                  : const Icon(Icons.bluetooth_searching_rounded),
              label: Text(_receiving ? '正在握手连接…' : '蓝牙自动发现并接收'),
            ),
          ),
          const SizedBox(height: 6),
          Text(
            '靠近发送端即可通过蓝牙自动获取热点口令并弹出系统确认连接（免复制粘贴）。',
            style: TextStyle(fontSize: 12, color: p.textMuted),
          ),
          const Divider(height: 24),
          Text(
            '或手动粘贴连接口令',
            style: TextStyle(
              fontSize: 14,
              fontWeight: FontWeight.w700,
              color: p.textPrimary,
            ),
          ),
          const SizedBox(height: 6),
          Text(
            '支持 XXTWIFI: 口令（自动连接发送端热点并下载）或同一 Wi-Fi 下的 http:// 地址。',
            style: TextStyle(fontSize: 12, color: p.textMuted),
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _codeCtrl,
            maxLines: 3,
            decoration: InputDecoration(
              hintText: 'XXTWIFI:... 或 http://192.168.43.1:8989',
              filled: true,
              fillColor: p.bg,
              border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(14),
                borderSide: BorderSide.none,
              ),
            ),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              OutlinedButton.icon(
                onPressed: _receiving
                    ? null
                    : () async {
                        final data = await Clipboard.getData(Clipboard.kTextPlain);
                        if (data?.text != null && mounted) {
                          setState(() => _codeCtrl.text = data!.text!.trim());
                        }
                      },
                icon: const Icon(Icons.content_paste_rounded, size: 17),
                label: const Text('粘贴', maxLines: 1, overflow: TextOverflow.ellipsis),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: FilledButton.icon(
                  onPressed: _receiving ? null : _receiveAndImport,
                  icon: _receiving
                      ? SizedBox(
                          width: 16,
                          height: 16,
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: onBarColor(p),
                          ),
                        )
                      : const Icon(Icons.wifi_find_rounded),
                  label: Text(_receiving ? '正在连接接收…' : '自动连接并接收'),
                ),
              ),
            ],
          ),
          if (_statusMsg.isNotEmpty) ...[
            const SizedBox(height: 12),
            Text(
              _statusMsg,
              style: TextStyle(fontSize: 12.5, color: p.textMuted),
            ),
          ],
        ],
      ),
    );
  }
}
