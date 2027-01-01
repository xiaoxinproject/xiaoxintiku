import 'package:flutter/material.dart';
import '../theme/app_theme.dart';
import 'package:intl/intl.dart';
import '../state/app_state.dart';
import '../services/subscription_service.dart';
import '../widgets/bank_set_picker.dart';
import '../widgets/mini_components.dart';

/// 题库订阅与增量更新页面
class SubscriptionsScreen extends StatefulWidget {
  final AppState state;
  const SubscriptionsScreen({super.key, required this.state});

  @override
  State<SubscriptionsScreen> createState() => _SubscriptionsScreenState();
}

class _SubscriptionsScreenState extends State<SubscriptionsScreen> {
  List<BankSubscription> _items = [];
  bool _loading = true;
  String? _busyId;
  bool _checkingAll = false;

  AppState get state => widget.state;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final loaded = await SubscriptionService.loadAll();
    if (!mounted) return;
    setState(() {
      _items = loaded;
      _loading = false;
    });
  }

  Future<void> _persist() async {
    await SubscriptionService.saveAll(_items);
  }

  String _setName(String setId) {
    if (setId.isEmpty) return '不分组';
    final match = state.bankSets.where((s) => s.id == setId);
    return match.isNotEmpty ? match.first.name : '已删除分组';
  }

  String _formatTime(int ts) {
    if (ts <= 0) return '尚未检查';
    return DateFormat('MM-dd HH:mm').format(DateTime.fromMillisecondsSinceEpoch(ts));
  }

  Future<void> _addOrEdit({BankSubscription? existing}) async {
    final p = state.palette;
    final nameCtrl = TextEditingController(text: existing?.name ?? '');
    final urlCtrl = TextEditingController(text: existing?.url ?? '');
    String targetSetId = existing?.targetSetId ?? '';

    final saved = await showDialog<bool>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setDlgState) => AlertDialog(
          backgroundColor: p.card,
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22)),
          title: Text(
            existing == null ? '新增题库订阅' : '编辑订阅',
            style: TextStyle(
              fontSize: 17,
              fontWeight: FontWeight.w700,
              color: p.textPrimary,
            ),
          ),
          content: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                TextField(
                  controller: nameCtrl,
                  decoration: InputDecoration(
                    labelText: '订阅名称',
                    hintText: '例如：高数期末题库',
                    filled: true,
                    fillColor: p.bg,
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(14),
                      borderSide: BorderSide.none,
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                TextField(
                  controller: urlCtrl,
                  keyboardType: TextInputType.url,
                  decoration: InputDecoration(
                    labelText: '直链 URL (.xxt / .json)',
                    hintText: 'https://example.com/bank.xxt',
                    filled: true,
                    fillColor: p.bg,
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(14),
                      borderSide: BorderSide.none,
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                InkWell(
                  borderRadius: BorderRadius.circular(14),
                  onTap: () async {
                    final picked = await showBankSetPickerDialog(
                      context: ctx,
                      state: state,
                      title: '选择导入目标题库集',
                      currentSetId: targetSetId,
                    );
                    if (picked != null) {
                      setDlgState(() => targetSetId = picked);
                    }
                  },
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                    decoration: BoxDecoration(
                      color: p.bg,
                      borderRadius: BorderRadius.circular(14),
                    ),
                    child: Row(
                      children: [
                        Icon(Icons.folder_outlined, size: 18, color: p.bar),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            '导入到：${_setName(targetSetId)}',
                            style: TextStyle(fontSize: 13.5, color: p.textPrimary),
                          ),
                        ),
                        Icon(Icons.chevron_right_rounded, size: 18, color: p.textMuted),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx, false),
              child: const Text('取消'),
            ),
            FilledButton(
              onPressed: () {
                final normalized = SubscriptionService.normalizeUrl(urlCtrl.text);
                if (normalized == null) {
                  ScaffoldMessenger.of(ctx)..clearSnackBars()..showSnackBar(
                    const SnackBar(content: Text('请输入有效的 http/https 直链')),
                  );
                  return;
                }
                Navigator.pop(ctx, true);
              },
              child: const Text('保存'),
            ),
          ],
        ),
      ),
    );

    if (saved != true) return;
    final normalized = SubscriptionService.normalizeUrl(urlCtrl.text);
    if (normalized == null) return;
    final name = nameCtrl.text.trim().isEmpty ? '题库订阅' : nameCtrl.text.trim();

    setState(() {
      if (existing == null) {
        _items.insert(
          0,
          BankSubscription(
            id: 'sub_${DateTime.now().millisecondsSinceEpoch}',
            name: name,
            url: normalized,
            targetSetId: targetSetId,
          ),
        );
      } else {
        final idx = _items.indexWhere((e) => e.id == existing.id);
        if (idx >= 0) {
          _items[idx] = existing.copyWith(
            name: name,
            url: normalized,
            targetSetId: targetSetId,
            lastError: '',
          );
        }
      }
    });
    await _persist();
  }

  Future<void> _deleteItem(BankSubscription sub) async {
    setState(() {
      _items.removeWhere((e) => e.id == sub.id);
    });
    await _persist();
  }

  Future<void> _checkOne(BankSubscription sub, {bool silent = false}) async {
    setState(() => _busyId = sub.id);
    final now = DateTime.now().millisecondsSinceEpoch;
    try {
      final fetched = await SubscriptionService.fetch(sub);
      if (fetched.unchanged) {
        final updated = sub.copyWith(lastCheckedAt: now, lastError: '');
        _replaceItem(updated);
        await _persist();
        if (!silent && mounted) {
          ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
            SnackBar(content: Text('「${sub.name}」已是最新版本')),
          );
        }
        return;
      }

      final res = await state.importArchiveBytes(fetched.bytes);
      if (sub.targetSetId.isNotEmpty && res.banks.isNotEmpty) {
        await state.moveBanksToSet(
          res.banks.map((b) => b.id).toList(),
          sub.targetSetId,
        );
      }
      final updated = sub.copyWith(
        lastCheckedAt: now,
        lastUpdatedAt: now,
        lastDigest: fetched.digest,
        lastQuestionCount: fetched.questionCount,
        lastError: '',
      );
      _replaceItem(updated);
      await _persist();
      if (!silent && mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(
            content: Text(
              '「${sub.name}」已增量更新：${fetched.bankCount} 个题库，共 ${fetched.questionCount} 题',
            ),
          ),
        );
      }
    } catch (e) {
      final updated = sub.copyWith(
        lastCheckedAt: now,
        lastError: '$e'.replaceFirst('Exception: ', ''),
      );
      _replaceItem(updated);
      await _persist();
      if (!silent && mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(content: Text('检查失败：${updated.lastError}')),
        );
      }
    } finally {
      if (mounted) {
        setState(() => _busyId = null);
      }
    }
  }

  void _replaceItem(BankSubscription updated) {
    final idx = _items.indexWhere((e) => e.id == updated.id);
    if (idx >= 0 && mounted) {
      setState(() => _items[idx] = updated);
    }
  }

  Future<void> _checkAll() async {
    if (_items.isEmpty || _checkingAll) return;
    setState(() => _checkingAll = true);
    int updatedCount = 0;
    int failCount = 0;
    for (final sub in List<BankSubscription>.from(_items)) {
      final beforeUpdated = sub.lastUpdatedAt;
      await _checkOne(sub, silent: true);
      final after = _items.firstWhere((e) => e.id == sub.id, orElse: () => sub);
      if (after.lastError.isNotEmpty) {
        failCount++;
      } else if (after.lastUpdatedAt > beforeUpdated) {
        updatedCount++;
      }
    }
    if (mounted) {
      setState(() => _checkingAll = false);
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        SnackBar(
          content: Text('全部检查完成：更新 $updatedCount 个，失败 $failCount 个'),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        title: const Text('题库订阅'),
        actions: [
          if (_items.isNotEmpty)
            TextButton.icon(
              onPressed: _checkingAll || _busyId != null ? null : _checkAll,
              icon: _checkingAll
                  ? const SizedBox(
                      width: 14,
                      height: 14,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(Icons.refresh_rounded, size: 18),
              label: const Text('全部检查'),
            ),
        ],
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => _addOrEdit(),
        backgroundColor: p.bar,
        foregroundColor: onBarColor(p),
        icon: const Icon(Icons.add_link_rounded),
        label: const Text('添加订阅'),
      ),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: SafeArea(
        top: false,
        child: ListView(
        padding: const EdgeInsets.only(bottom: 108),
        children: [
          PageHead(
            palette: p,
            tag: '增量更新',
            title: '链接订阅管理',
          ),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 720),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: _loading
                    ? const Center(child: Padding(
                        padding: EdgeInsets.all(32),
                        child: CircularProgressIndicator(),
                      ))
                    : _items.isEmpty
                        ? GlassCard(
                            palette: p,
                            surfaceMode: state.settings.surfaceMode,
                            borderRadius: BorderRadius.circular(20),
                            padding: const EdgeInsets.all(24),
                            child: Column(
                              children: [
                                Icon(Icons.rss_feed_rounded, size: 38, color: p.bar),
                                const SizedBox(height: 12),
                                Text(
                                  '还没有题库订阅链接',
                                  style: TextStyle(
                                    fontSize: 15.5,
                                    fontWeight: FontWeight.w700,
                                    color: p.textPrimary,
                                  ),
                                ),
                                const SizedBox(height: 6),
                                Text(
                                  '添加托管在 GitHub / Gitee / 云盘直链上的 .xxt 或 .json 链接，一键增量同步最新题目。',
                                  textAlign: TextAlign.center,
                                  style: TextStyle(fontSize: 12.5, color: p.textMuted),
                                ),
                              ],
                            ),
                          )
                        : Column(
                            children: _items.map((sub) {
                              final busy = _busyId == sub.id;
                              return Padding(
                                padding: const EdgeInsets.only(bottom: 12),
                                child: GlassCard(
                                  palette: p,
                                  surfaceMode: state.settings.surfaceMode,
                                  borderRadius: BorderRadius.circular(20),
                                  padding: const EdgeInsets.all(15),
                                  child: Column(
                                    crossAxisAlignment: CrossAxisAlignment.start,
                                    children: [
                                      Row(
                                        children: [
                                          Expanded(
                                            child: Text(
                                              sub.name,
                                              style: TextStyle(
                                                fontSize: 15.5,
                                                fontWeight: FontWeight.w700,
                                                color: p.textPrimary,
                                              ),
                                            ),
                                          ),
                                          PillBadge(
                                            text: _setName(sub.targetSetId),
                                            color: p.bar,
                                          ),
                                        ],
                                      ),
                                      const SizedBox(height: 6),
                                      Text(
                                        sub.url,
                                        maxLines: 1,
                                        overflow: TextOverflow.ellipsis,
                                        style: TextStyle(
                                          fontSize: 12,
                                          color: p.textMuted,
                                        ),
                                      ),
                                      const SizedBox(height: 8),
                                      Semantics(
                                        label: sub.lastError.isNotEmpty
                                            ? '上次检查失败：${sub.lastError}'
                                            : '上次检查 ${_formatTime(sub.lastCheckedAt)}，题量 ${sub.lastQuestionCount} 题',
                                        child: Text(
                                          sub.lastError.isNotEmpty
                                              ? '上次失败：${sub.lastError}'
                                              : '检查：${_formatTime(sub.lastCheckedAt)} · 题量：${sub.lastQuestionCount}',
                                          style: TextStyle(
                                            fontSize: 11.5,
                                            fontFeatures: const [FontFeature.tabularFigures()],
                                            color: sub.lastError.isNotEmpty
                                                ? p.danger
                                                : p.textMuted,
                                          ),
                                        ),
                                      ),
                                      const SizedBox(height: 10),
                                      Row(
                                        children: [
                                          FilledButton.tonalIcon(
                                            onPressed: busy || _checkingAll
                                                ? null
                                                : () => _checkOne(sub),
                                            icon: busy
                                                ? const SizedBox(
                                                    width: 14,
                                                    height: 14,
                                                    child: CircularProgressIndicator(
                                                        strokeWidth: 2),
                                                  )
                                                : const Icon(Icons.sync_rounded, size: 17),
                                            label: Text(busy ? '同步中…' : '检查更新'),
                                          ),
                                          const Spacer(),
                                          IconButton(
                                            tooltip: '编辑',
                                            onPressed: () => _addOrEdit(existing: sub),
                                            icon: Icon(Icons.edit_outlined,
                                                size: 19, color: p.textMuted),
                                          ),
                                          IconButton(
                                            tooltip: '删除',
                                            onPressed: () => _deleteItem(sub),
                                            icon: Icon(Icons.delete_outline_rounded,
                                                size: 19, color: p.danger),
                                          ),
                                        ],
                                      ),
                                    ],
                                  ),
                                ),
                              );
                            }).toList(),
                          ),
              ),
            ),
          ),
        ],
      ),
      ),
      ),
    );
  }
}
