import 'dart:typed_data';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../services/lan_transfer_service.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/bank_set_picker.dart';
import '../widgets/mini_components.dart';

/// 局域网 Wi-Fi 热点快传页面（极简留白 + 滑动胶囊切换 + 题库筛选弹窗 + 边缘渐隐）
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
  bool _showDirectFallback = false;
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

  void _switchMode(bool toReceive) {
    if (_receiveMode == toReceive) return;
    if (_service.isRunning) _stopSend();
    setState(() {
      _receiveMode = toReceive;
      _statusMsg = '';
      _showDirectFallback = false;
    });
  }

  Future<void> _openBankPickerSheet() async {
    final p = state.palette;
    final temp = Set<String>.from(_selectedIds);
    String query = '';
    String filterSetId = ''; // '' = 全部

    final confirmed = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setSheetState) {
          final q = query.trim().toLowerCase();
          final filtered = state.banks.where((b) {
            if (filterSetId.isNotEmpty && b.setId != filterSetId) return false;
            if (q.isNotEmpty && !b.title.toLowerCase().contains(q)) return false;
            return true;
          }).toList();
          final allFilteredSelected =
              filtered.isNotEmpty && filtered.every((b) => temp.contains(b.id));

          return DraggableScrollableSheet(
            initialChildSize: 0.72,
            minChildSize: 0.45,
            maxChildSize: 0.90,
            expand: false,
            builder: (_, scrollCtrl) => Container(
              decoration: BoxDecoration(
                color: p.card,
                borderRadius: const BorderRadius.vertical(top: Radius.circular(24)),
              ),
              child: SafeArea(
                top: false,
                child: Column(
                  children: [
                    const SizedBox(height: 10),
                    Container(
                      width: 36,
                      height: 4,
                      decoration: BoxDecoration(
                        color: p.textMuted.withValues(alpha: 0.35),
                        borderRadius: BorderRadius.circular(999),
                      ),
                    ),
                    Padding(
                      padding: const EdgeInsets.fromLTRB(18, 12, 10, 6),
                      child: Row(
                        children: [
                          Text(
                            '选择题库',
                            style: TextStyle(
                              fontSize: 16,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                          const SizedBox(width: 8),
                          PillBadge(
                            text: '${temp.length}/${state.banks.length}',
                            color: p.bar,
                          ),
                          const Spacer(),
                          TextButton(
                            onPressed: filtered.isEmpty
                                ? null
                                : () {
                                    setSheetState(() {
                                      if (allFilteredSelected) {
                                        for (final b in filtered) {
                                          temp.remove(b.id);
                                        }
                                      } else {
                                        for (final b in filtered) {
                                          temp.add(b.id);
                                        }
                                      }
                                    });
                                  },
                            child: Text(allFilteredSelected ? '清空当前' : '全选当前'),
                          ),
                        ],
                      ),
                    ),
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 16),
                      child: TextField(
                        onChanged: (v) => setSheetState(() => query = v),
                        decoration: InputDecoration(
                          hintText: '搜索题库名称…',
                          prefixIcon: Icon(Icons.search_rounded, size: 19, color: p.textMuted),
                          filled: true,
                          fillColor: p.bg,
                          contentPadding: const EdgeInsets.symmetric(vertical: 10),
                          border: OutlineInputBorder(
                            borderRadius: BorderRadius.circular(14),
                            borderSide: BorderSide.none,
                          ),
                        ),
                      ),
                    ),
                    if (state.bankSets.isNotEmpty) ...[
                      const SizedBox(height: 10),
                      SizedBox(
                        height: 34,
                        child: ListView(
                          scrollDirection: Axis.horizontal,
                          padding: const EdgeInsets.symmetric(horizontal: 16),
                          children: [
                            _filterChip('全部', filterSetId.isEmpty, p,
                                () => setSheetState(() => filterSetId = '')),
                            ...state.bankSets.map((bs) => Padding(
                                  padding: const EdgeInsets.only(left: 6),
                                  child: _filterChip(
                                    bs.name,
                                    filterSetId == bs.id,
                                    p,
                                    () => setSheetState(() => filterSetId = bs.id),
                                  ),
                                )),
                          ],
                        ),
                      ),
                    ],
                    const SizedBox(height: 6),
                    Expanded(
                      child: filtered.isEmpty
                          ? Center(
                              child: Text(
                                '没有匹配的题库',
                                style: TextStyle(fontSize: 13, color: p.textMuted),
                              ),
                            )
                          : ListView.builder(
                              controller: scrollCtrl,
                              padding: const EdgeInsets.symmetric(horizontal: 8),
                              itemCount: filtered.length,
                              itemBuilder: (_, idx) {
                                final b = filtered[idx];
                                final checked = temp.contains(b.id);
                                return CheckboxListTile(
                                  dense: true,
                                  value: checked,
                                  activeColor: p.bar,
                                  shape: RoundedRectangleBorder(
                                    borderRadius: BorderRadius.circular(12),
                                  ),
                                  onChanged: (v) {
                                    setSheetState(() {
                                      if (v == true) {
                                        temp.add(b.id);
                                      } else {
                                        temp.remove(b.id);
                                      }
                                    });
                                  },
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
                                  subtitle: Text(
                                    '${b.questions.length} 题',
                                    style: TextStyle(
                                      fontSize: 11.5,
                                      fontFeatures: const [FontFeature.tabularFigures()],
                                      color: p.textMuted,
                                    ),
                                  ),
                                );
                              },
                            ),
                    ),
                    Padding(
                      padding: const EdgeInsets.fromLTRB(16, 10, 16, 14),
                      child: SizedBox(
                        width: double.infinity,
                        height: 48,
                        child: FilledButton(
                          style: FilledButton.styleFrom(
                            backgroundColor: p.bar,
                            foregroundColor: onBarColor(p),
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(999),
                            ),
                          ),
                          onPressed: () => Navigator.pop(ctx, true),
                          child: Text(
                            '确定（已选 ${temp.length} 个）',
                            style: const TextStyle(
                              fontWeight: FontWeight.w700,
                              fontFeatures: [FontFeature.tabularFigures()],
                            ),
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          );
        },
      ),
    );

    if (confirmed == true && mounted) {
      setState(() => _selectedIds = temp);
    }
  }

  Widget _filterChip(String label, bool active, AppPalette p, VoidCallback onTap) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        alignment: Alignment.center,
        padding: const EdgeInsets.symmetric(horizontal: 12),
        decoration: BoxDecoration(
          color: active ? p.bar : p.bg,
          borderRadius: BorderRadius.circular(999),
        ),
        child: Text(
          label,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(
            fontSize: 12,
            fontWeight: FontWeight.w600,
            color: active ? onBarColor(p) : p.textSecondary,
          ),
        ),
      ),
    );
  }

  Future<void> _startSend() async {
    final chosen = state.banks.where((b) => _selectedIds.contains(b.id)).toList();
    if (chosen.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先选择至少一个题库')),
      );
      return;
    }
    setState(() {
      _starting = true;
      _statusMsg = _autoHotspot ? '正在开启本地热点…' : '正在启动传输服务…';
    });
    try {
      final info = await _service.startServer(
        banks: chosen,
        autoHotspot: _autoHotspot,
        onDownload: (count) {
          if (mounted) setState(() => _downloads = count);
        },
      );
      if (!mounted) return;
      setState(() {
        _shareInfo = info;
        _downloads = 0;
        if (_autoHotspot && !_service.hotspotActive) {
          final reason = _service.lastHotspotError.trim();
          _statusMsg = reason.isNotEmpty
              ? '热点未开启（$reason），已切为同 Wi-Fi'
              : '热点未开启，已切为同 Wi-Fi';
        } else if (_service.hotspotActive && _service.beaconActive) {
          _statusMsg = '热点与蓝牙已就绪';
        } else if (_service.hotspotActive) {
          _statusMsg = '热点已就绪';
        } else {
          _statusMsg = '服务已就绪';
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
      _statusMsg = '已停止快传';
      _downloads = 0;
    });
  }

  Future<void> _copyText(String value, String label) async {
    await Clipboard.setData(ClipboardData(text: value));
    if (!mounted) return;
    ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
      SnackBar(content: Text('已复制$label')),
    );
  }

  Future<void> _receiveViaBluetooth() async {
    setState(() {
      _receiving = true;
      _showDirectFallback = false;
      _statusMsg = '正在搜索附近发送端…';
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
          _statusMsg = '未发现蓝牙握手信号，可粘贴口令重试';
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

  Future<void> _receiveAndImport({bool skipAutoHotspot = false}) async {
    final parsed = HotspotShareInfo.tryParse(_codeCtrl.text);
    if (parsed == null) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请粘贴有效的 XXTWIFI: 口令或 http:// 地址')),
      );
      return;
    }
    await _connectAndDownload(parsed, skipAutoHotspot: skipAutoHotspot);
  }

  Future<void> _connectAndDownload(
    HotspotShareInfo parsed, {
    bool skipAutoHotspot = false,
  }) async {
    setState(() {
      _receiving = true;
      _showDirectFallback = false;
      _statusMsg = (!skipAutoHotspot && parsed.ssid.isNotEmpty)
          ? '正在连接 ${parsed.ssid}…'
          : '正在下载题库…';
    });

    try {
      Uint8List bytes;
      if (!skipAutoHotspot && parsed.ssid.isNotEmpty) {
        final conn = await LanTransferService.connectNativeHotspot(
          ssid: parsed.ssid,
          password: parsed.password,
        );
        if (!conn.ok) {
          throw Exception(conn.error.isEmpty ? '连接热点失败' : conn.error);
        }
        if (!mounted) return;
        setState(() => _statusMsg = '已连上，正在高速下载…');
        bytes = await LanTransferService.fetchOverHotspot(parsed.bundleUrl);
      } else {
        bytes = await LanTransferService.fetchDirect(parsed.baseUrl);
      }

      if (!mounted) return;
      setState(() => _statusMsg = '正在导入题库…');
      final res = await state.importArchiveBytes(bytes);

      if (!skipAutoHotspot && parsed.ssid.isNotEmpty) {
        await LanTransferService.disconnectNativeHotspot();
      }

      if (!mounted) return;
      setState(() => _statusMsg = '已导入 ${res.banks.length} 个题库');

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
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        SnackBar(content: Text('已导入 ${res.banks.length} 个题库')),
      );
    } catch (e) {
      await LanTransferService.disconnectNativeHotspot();
      if (!mounted) return;
      final errText = e.toString().replaceFirst('Exception: ', '');
      setState(() {
        _statusMsg = '接收失败：$errText';
        _showDirectFallback = parsed.ssid.isNotEmpty && !skipAutoHotspot;
      });
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        SnackBar(content: Text(_statusMsg)),
      );
    } finally {
      if (mounted) setState(() => _receiving = false);
    }
  }

  /// 现代滑动胶囊切换器（发送 / 接收），彻底告别默认橘色 SegmentedButton
  Widget _buildModeSwitcher(AppPalette p) {
    return Semantics(
      label: '切换发送或接收模式',
      child: Container(
        height: 46,
        padding: const EdgeInsets.all(4),
        decoration: BoxDecoration(
          color: p.isDark
              ? Colors.white.withValues(alpha: 0.07)
              : Colors.black.withValues(alpha: 0.055),
          borderRadius: BorderRadius.circular(999),
        ),
        child: LayoutBuilder(
          builder: (_, constraints) {
            final halfW = constraints.maxWidth / 2;
            return Stack(
              children: [
                AnimatedAlign(
                  duration: const Duration(milliseconds: 240),
                  curve: Curves.easeOutCubic,
                  alignment: _receiveMode
                      ? Alignment.centerRight
                      : Alignment.centerLeft,
                  child: Container(
                    width: halfW,
                    height: double.infinity,
                    decoration: BoxDecoration(
                      color: p.bar,
                      borderRadius: BorderRadius.circular(999),
                      boxShadow: [
                        BoxShadow(
                          color: p.bar.withValues(alpha: p.isDark ? 0.25 : 0.18),
                          blurRadius: 10,
                          offset: const Offset(0, 3),
                        ),
                      ],
                    ),
                  ),
                ),
                Row(
                  children: [
                    _switchTab(
                      label: '发送',
                      icon: Icons.wifi_tethering_rounded,
                      active: !_receiveMode,
                      p: p,
                      onTap: () => _switchMode(false),
                    ),
                    _switchTab(
                      label: '接收',
                      icon: Icons.wifi_find_rounded,
                      active: _receiveMode,
                      p: p,
                      onTap: () => _switchMode(true),
                    ),
                  ],
                ),
              ],
            );
          },
        ),
      ),
    );
  }

  Widget _switchTab({
    required String label,
    required IconData icon,
    required bool active,
    required AppPalette p,
    required VoidCallback onTap,
  }) {
    final fg = active ? onBarColor(p) : p.textSecondary;
    return Expanded(
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: onTap,
        child: Center(
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(icon, size: 17, color: fg),
              const SizedBox(width: 6),
              Text(
                label,
                style: TextStyle(
                  fontSize: 13.5,
                  fontWeight: FontWeight.w700,
                  color: fg,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        backgroundColor: p.bg,
        elevation: 0,
        scrolledUnderElevation: 0,
        title: const Text('Wi-Fi 热点快传'),
      ),
      body: Stack(
        children: [
          SafeArea(
            top: false,
            child: ListView(
              padding: const EdgeInsets.only(bottom: 56),
              children: [
                Center(
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 680),
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(18, 8, 18, 12),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          _buildModeSwitcher(p),
                          const SizedBox(height: 18),
                          AnimatedSwitcher(
                            duration: const Duration(milliseconds: 220),
                            switchInCurve: Curves.easeOutCubic,
                            switchOutCurve: Curves.easeInCubic,
                            child: !_receiveMode
                                ? KeyedSubtree(
                                    key: const ValueKey('send'),
                                    child: _buildSenderView(p),
                                  )
                                : KeyedSubtree(
                                    key: const ValueKey('recv'),
                                    child: _buildReceiverView(p),
                                  ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),
          // 顶部平滑边缘渐隐
          Positioned(
            left: 0,
            right: 0,
            top: 0,
            height: 20,
            child: IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [p.bg, p.bg.withValues(alpha: 0)],
                  ),
                ),
              ),
            ),
          ),
          // 底部平滑边缘渐隐
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            height: 36,
            child: IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.bottomCenter,
                    end: Alignment.topCenter,
                    colors: [p.bg, p.bg.withValues(alpha: 0)],
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildSenderView(AppPalette p) {
    final running = _shareInfo != null;
    final pickedBanks = state.banks.where((b) => _selectedIds.contains(b.id)).toList();
    final totalQ = pickedBanks.fold<int>(0, (acc, b) => acc + b.questions.length);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GlassCard(
          palette: p,
          surfaceMode: state.settings.surfaceMode,
          borderRadius: BorderRadius.circular(22),
          padding: const EdgeInsets.all(20),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              SwitchListTile(
                contentPadding: EdgeInsets.zero,
                title: Text(
                  '自动开启临时热点',
                  style: TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.w700,
                    color: p.textPrimary,
                  ),
                ),
                value: _autoHotspot,
                onChanged: running ? null : (v) => setState(() => _autoHotspot = v),
              ),
              if (!running) ...[
                const SizedBox(height: 10),
                // 紧凑题库选择卡片（替代超长复选列表）
                InkWell(
                  borderRadius: BorderRadius.circular(16),
                  onTap: _openBankPickerSheet,
                  child: Container(
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(
                      color: p.bg,
                      borderRadius: BorderRadius.circular(16),
                      border: Border.all(color: p.line, width: 0.7),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          children: [
                            Text(
                              '发送题库',
                              style: TextStyle(
                                fontSize: 13.5,
                                fontWeight: FontWeight.w700,
                                color: p.textPrimary,
                              ),
                            ),
                            const SizedBox(width: 8),
                            PillBadge(
                              text: '${pickedBanks.length}/${state.banks.length}',
                              color: p.bar,
                            ),
                            const Spacer(),
                            Text(
                              '$totalQ 题',
                              style: TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w600,
                                fontFeatures: const [FontFeature.tabularFigures()],
                                color: p.textMuted,
                              ),
                            ),
                            const SizedBox(width: 2),
                            Icon(Icons.chevron_right_rounded,
                                size: 18, color: p.textMuted),
                          ],
                        ),
                        if (pickedBanks.isNotEmpty) ...[
                          const SizedBox(height: 10),
                          Wrap(
                            spacing: 6,
                            runSpacing: 6,
                            children: [
                              ...pickedBanks.take(3).map((b) => PillBadge(
                                    text: b.title,
                                    color: p.textSecondary,
                                  )),
                              if (pickedBanks.length > 3)
                                PillBadge(
                                  text: '+${pickedBanks.length - 3}',
                                  color: p.bar,
                                ),
                            ],
                          ),
                        ],
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 16),
                SizedBox(
                  height: 48,
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(
                      backgroundColor: p.bar,
                      foregroundColor: onBarColor(p),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(999),
                      ),
                    ),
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
                        : const Icon(Icons.wifi_tethering_rounded, size: 19),
                    label: Text(_starting ? '正在开启…' : '开始发送'),
                  ),
                ),
              ],
            ],
          ),
        ),
        if (running) ...[
          const SizedBox(height: 16),
          GlassCard(
            palette: p,
            surfaceMode: state.settings.surfaceMode,
            borderRadius: BorderRadius.circular(22),
            padding: const EdgeInsets.all(20),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Semantics(
                      label: _service.hotspotActive ? '热点已开启' : 'Wi-Fi 直传中',
                      child: PillBadge(
                        text: _service.hotspotActive ? '热点已开启' : 'Wi-Fi 直传中',
                        color: p.success,
                      ),
                    ),
                    if (_service.beaconActive) ...[
                      const SizedBox(width: 6),
                      Semantics(
                        label: '蓝牙自动握手已开启',
                        child: PillBadge(text: '蓝牙握手', color: p.accent),
                      ),
                    ],
                    const Spacer(),
                    Text(
                      '已传 $_downloads 次',
                      style: TextStyle(
                        fontSize: 12,
                        fontFeatures: const [FontFeature.tabularFigures()],
                        color: p.textMuted,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 14),
                if (_shareInfo!.ssid.isNotEmpty) ...[
                  Text(
                    '热点：${_shareInfo!.ssid}',
                    style: TextStyle(
                      fontSize: 14,
                      fontWeight: FontWeight.w600,
                      color: p.textPrimary,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    '密码：${_shareInfo!.password}',
                    style: TextStyle(
                      fontSize: 13.5,
                      fontFeatures: const [FontFeature.tabularFigures()],
                      color: p.textPrimary,
                    ),
                  ),
                  const SizedBox(height: 4),
                ],
                Text(
                  _shareInfo!.baseUrl,
                  style: TextStyle(
                    fontSize: 12,
                    fontFeatures: const [FontFeature.tabularFigures()],
                    color: p.textMuted,
                  ),
                ),
                const SizedBox(height: 12),
                Container(
                  width: double.infinity,
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: p.bg,
                    borderRadius: BorderRadius.circular(14),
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
                const SizedBox(height: 14),
                Row(
                  children: [
                    Expanded(
                      child: SizedBox(
                        height: 48,
                        child: FilledButton.icon(
                          style: FilledButton.styleFrom(
                            backgroundColor: p.bar,
                            foregroundColor: onBarColor(p),
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(999),
                            ),
                          ),
                          onPressed: () =>
                              _copyText(_shareInfo!.encode(), '连接口令'),
                          icon: const Icon(Icons.copy_rounded, size: 17),
                          label: const Text('复制口令'),
                        ),
                      ),
                    ),
                    const SizedBox(width: 10),
                    SizedBox(
                      height: 48,
                      child: OutlinedButton.icon(
                        style: OutlinedButton.styleFrom(
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(999),
                          ),
                        ),
                        onPressed: _stopSend,
                        icon: const Icon(Icons.stop_circle_outlined, size: 17),
                        label: const Text(
                          '停止',
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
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
      borderRadius: BorderRadius.circular(22),
      padding: const EdgeInsets.all(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SizedBox(
            height: 48,
            child: FilledButton.icon(
              style: FilledButton.styleFrom(
                backgroundColor: p.bar,
                foregroundColor: onBarColor(p),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(999),
                ),
              ),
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
                  : const Icon(Icons.bluetooth_searching_rounded, size: 19),
              label: Text(_receiving ? '正在连接…' : '蓝牙接收'),
            ),
          ),
          const SizedBox(height: 16),
          Row(
            children: [
              Expanded(child: Divider(color: p.line, height: 1)),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12),
                child: Text(
                  '或',
                  style: TextStyle(fontSize: 12, color: p.textMuted),
                ),
              ),
              Expanded(child: Divider(color: p.line, height: 1)),
            ],
          ),
          const SizedBox(height: 14),
          TextField(
            controller: _codeCtrl,
            maxLines: 3,
            style: const TextStyle(fontSize: 13, fontFamily: 'monospace'),
            decoration: InputDecoration(
              hintText: '粘贴口令或地址',
              filled: true,
              fillColor: p.bg,
              border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(16),
                borderSide: BorderSide.none,
              ),
            ),
          ),
          const SizedBox(height: 14),
          Row(
            children: [
              SizedBox(
                height: 48,
                child: OutlinedButton.icon(
                  style: OutlinedButton.styleFrom(
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(999),
                    ),
                  ),
                  onPressed: _receiving
                      ? null
                      : () async {
                          final data =
                              await Clipboard.getData(Clipboard.kTextPlain);
                          if (data?.text != null && mounted) {
                            setState(() {
                              _codeCtrl.text = data!.text!.trim();
                              _showDirectFallback = false;
                            });
                          }
                        },
                  icon: const Icon(Icons.content_paste_rounded, size: 17),
                  label: const Text(
                    '粘贴',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: SizedBox(
                  height: 48,
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(
                      backgroundColor: p.bar,
                      foregroundColor: onBarColor(p),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(999),
                      ),
                    ),
                    onPressed: _receiving ? null : () => _receiveAndImport(),
                    icon: _receiving
                        ? SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(
                              strokeWidth: 2,
                              color: onBarColor(p),
                            ),
                          )
                        : const Icon(Icons.wifi_find_rounded, size: 18),
                    label: Text(
                      _receiving ? '正在接收…' : '连接并接收',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ),
                ),
              ),
            ],
          ),
          if (_showDirectFallback) ...[
            const SizedBox(height: 10),
            SizedBox(
              height: 48,
              child: OutlinedButton.icon(
                style: OutlinedButton.styleFrom(
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(999),
                  ),
                ),
                onPressed: _receiving
                    ? null
                    : () => _receiveAndImport(skipAutoHotspot: true),
                icon: const Icon(Icons.download_rounded, size: 18),
                label: const Text('已连热点，直接下载'),
              ),
            ),
          ],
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
