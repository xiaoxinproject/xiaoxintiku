import 'dart:async';
import 'dart:ui';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../models/models.dart';
import '../services/bluetooth_share.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/bank_set_picker.dart';
import '../widgets/edge_fade.dart';
import '../widgets/mini_components.dart';
import 'bt_share_screen.dart';
import 'lan_pk_screen.dart';
import 'lan_transfer_screen.dart';
import 'detail_screen.dart';
import 'format_screen.dart';
import 'import_hub_screen.dart';
import 'maker_hub_screen.dart';
import 'search_screen.dart';

/// 1:1 复刻小程序 pages/index/index.wxml + index.wxss
class HomeScreen extends StatefulWidget {
  final AppState state;
  const HomeScreen({super.key, required this.state});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  String _activeSetId = '';
  bool _selectMode = false;
  final Set<String> _selectedIds = {};
  Timer? _holdTimer;
  Offset? _holdOrigin;
  String? _holdBankId;
  bool _holdMoved = false;
  bool _justEnteredSelect = false;

  void _cancelHold() {
    _holdTimer?.cancel();
    _holdTimer = null;
    _holdOrigin = null;
    _holdBankId = null;
    _holdMoved = false;
  }

  @override
  void dispose() {
    _holdTimer?.cancel();
    super.dispose();
  }

  int _totalQuestions(AppState s) {
    int sum = 0;
    for (final b in s.banks) {
      sum += b.questions.length;
    }
    return sum;
  }

  int _calcStreak(AppState s) {
    int streak = 0;
    var day = DateTime.now();
    for (int i = 0; i < 365; i++) {
      final k =
          '${day.year}-${day.month.toString().padLeft(2, '0')}-${day.day.toString().padLeft(2, '0')}';
      if ((s.dailyCounts[k] ?? 0) > 0) {
        streak++;
        day = day.subtract(const Duration(days: 1));
      } else if (i == 0) {
        day = day.subtract(const Duration(days: 1));
      } else {
        break;
      }
    }
    return streak;
  }

  String _formatDate(int ms) {
    final d = DateTime.fromMillisecondsSinceEpoch(ms);
    return '${d.month}/${d.day}';
  }

  String _typeSummary(QuestionBank b) {
    final types = b.questions.map((q) => q.type.label).toSet().toList();
    return types.join(' / ');
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final fs = s.settings.fontScale / 100.0;
    final isWide = MediaQuery.of(context).size.width >= 760;

    final totalQ = _totalQuestions(s);
    final dueCount = s.dueWrongItems.length;
    final streak = _calcStreak(s);
    final goalPct = (s.todayAnswered / s.settings.dailyGoal).clamp(0.0, 1.0);

    final filtered = s.banks.where((b) {
      if (_activeSetId.isNotEmpty && b.setId != _activeSetId) return false;
      return true;
    }).toList();

    return PopScope(
      canPop: !_selectMode,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop && _selectMode) {
          setState(() {
            _selectMode = false;
            _selectedIds.clear();
          });
        }
      },
      child: Scaffold(
      backgroundColor: Colors.transparent,
      body: Stack(
        children: [
          SingleChildScrollView(
            padding: const EdgeInsets.only(bottom: 120),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                // 通栏头部 .masthead
                AppMasthead(
                  palette: p,
                  fontScale: 1.0,
                  title: s.banks.isNotEmpty ? '今天，继续把题刷完' : '今天，先建一个题库吧',
                  subtitle: s.banks.isNotEmpty
                      ? '共 ${s.banks.length} 个题库 · $totalQ 道题'
                      : '',
                ),

                // 叠压统计卡 .stat-deck（向上叠压头部底边）
                Transform.translate(
                  offset: const Offset(0, -32),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 16),
                    child: GlassCard(
                      palette: p,
                      surfaceMode: s.settings.surfaceMode,
                      borderRadius: BorderRadius.circular(16),
                      padding: const EdgeInsets.symmetric(vertical: 16, horizontal: 8),
                      child: Row(
                        children: [
                          _deckItem('${s.banks.length}', '题库', p, false, fs),
                          _deckDivider(p),
                          _deckItem('$totalQ', '题目', p, false, fs),
                          _deckDivider(p),
                          _deckItem('${s.records.length}', '练习', p, false, fs),
                          _deckDivider(p),
                          _deckItem('$dueCount', '待复习', p, dueCount > 0, fs),
                        ],
                      ),
                    ),
                  ),
                ),

                // 主操作：唯一实心渐变大按钮 .cta
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: GestureDetector(
                    onTap: () => Navigator.push(
                      context,
                      MaterialPageRoute(builder: (_) => ImportHubScreen(state: s)),
                    ),
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 16),
                      decoration: BoxDecoration(
                        gradient: LinearGradient(
                          colors: [
                            p.bar,
                            Color.lerp(p.bar, const Color(0xFF1D4478), 0.35)!,
                          ],
                        ),
                        borderRadius: BorderRadius.circular(16),
                        boxShadow: [
                          BoxShadow(
                            color: p.bar.withValues(alpha: 0.28),
                            blurRadius: 18,
                            offset: const Offset(0, 8),
                          ),
                        ],
                      ),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Text(
                            '导入题库',
                            style: TextStyle(
                              color: p.isDark && p.key == 'obsidian'
                                  ? const Color(0xFF0C0D10)
                                  : Colors.white,
                              fontSize: 16,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                          Text(
                            '↓',
                            style: TextStyle(
                              color: p.isDark && p.key == 'obsidian'
                                  ? const Color(0xFF0C0D10)
                                  : Colors.white,
                              fontSize: 18,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
                const SizedBox(height: 12),

                // 次操作：两栏等宽 .sub-grid
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: Row(
                    children: [
                      Expanded(
                        child: GlassCard(
                          palette: p,
                          surfaceMode: s.settings.surfaceMode,
                          borderRadius: BorderRadius.circular(15),
                          padding: const EdgeInsets.symmetric(vertical: 14, horizontal: 12),
                          onTap: () => Navigator.push(
                            context,
                            MaterialPageRoute(builder: (_) => MakerHubScreen(state: s)),
                          ),
                          child: Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              Text('＋',
                                  style: TextStyle(
                                      fontSize: 17, fontWeight: FontWeight.w700, color: p.bar)),
                              const SizedBox(width: 6),
                              Text('自己出题',
                                  style: TextStyle(
                                      fontSize: 14,
                                      fontWeight: FontWeight.w600,
                                      color: p.textPrimary)),
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: GlassCard(
                          palette: p,
                          surfaceMode: s.settings.surfaceMode,
                          borderRadius: BorderRadius.circular(15),
                          padding: const EdgeInsets.symmetric(vertical: 14, horizontal: 12),
                          onTap: () => Navigator.push(
                            context,
                            MaterialPageRoute(builder: (_) => FormatScreen(state: s)),
                          ),
                          child: Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              Text('?',
                                  style: TextStyle(
                                      fontSize: 17, fontWeight: FontWeight.w700, color: p.bar)),
                              const SizedBox(width: 6),
                              Text('使用帮助',
                                  style: TextStyle(
                                      fontSize: 14,
                                      fontWeight: FontWeight.w600,
                                      color: p.textPrimary)),
                            ],
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 12),

                // 今日目标与全局搜索 .goal-strip
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: GlassCard(
                    palette: p,
                    surfaceMode: s.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(15),
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                    child: Row(
                      children: [
                        Expanded(
                          child: GestureDetector(
                            onTap: _editGoalDialog,
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  children: [
                                    Text(
                                      '今日 ${s.todayAnswered}/${s.settings.dailyGoal} 题',
                                      style: TextStyle(
                                        fontSize: 13,
                                        fontWeight: FontWeight.w700,
                                        color: p.textPrimary,
                                      ),
                                    ),
                                    if (streak > 0) ...[
                                      const SizedBox(width: 8),
                                      Text(
                                        '连续 $streak 天',
                                        style: TextStyle(
                                          fontSize: 11.5,
                                          fontWeight: FontWeight.w600,
                                          color: const Color(0xFFD99A2B),
                                        ),
                                      ),
                                    ],
                                  ],
                                ),
                                const SizedBox(height: 7),
                                ClipRRect(
                                  borderRadius: BorderRadius.circular(999),
                                  child: LinearProgressIndicator(
                                    value: goalPct,
                                    minHeight: 6,
                                    backgroundColor: p.line.withValues(alpha: 0.6),
                                    color: goalPct >= 1.0 ? p.success : p.bar,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                        const SizedBox(width: 12),
                        GestureDetector(
                          onTap: _editGoalDialog,
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                            decoration: BoxDecoration(
                              color: p.bg,
                              borderRadius: BorderRadius.circular(10),
                              border: Border.all(color: p.line),
                            ),
                            child: Text('改目标',
                                style: TextStyle(
                                    fontSize: 11.5,
                                    fontWeight: FontWeight.w600,
                                    color: p.textSecondary)),
                          ),
                        ),
                        const SizedBox(width: 6),
                        GestureDetector(
                          onTap: () => Navigator.push(
                            context,
                            MaterialPageRoute(builder: (_) => SearchScreen(state: s)),
                          ),
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                            decoration: BoxDecoration(
                              color: p.bar.withValues(alpha: 0.10),
                              borderRadius: BorderRadius.circular(10),
                            ),
                            child: Text('搜索',
                                style: TextStyle(
                                    fontSize: 11.5,
                                    fontWeight: FontWeight.w700,
                                    color: p.bar)),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 18),

                // 题库列表头 .list-head
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 16),
                  child: Row(
                    children: [
                      Text('我的题库',
                          style: TextStyle(
                              fontSize: 16,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary)),
                      const Spacer(),
                      if (_selectMode) ...[
                        GestureDetector(
                          onTap: () {
                            setState(() {
                              _selectMode = false;
                              _selectedIds.clear();
                            });
                          },
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                            decoration: BoxDecoration(
                              color: p.bar.withValues(alpha: 0.12),
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: Text(
                              '取消',
                              style: TextStyle(
                                fontSize: 12.5,
                                fontWeight: FontWeight.w600,
                                color: p.bar,
                              ),
                            ),
                          ),
                        ),
                        const SizedBox(width: 8),
                      ],
                      GestureDetector(
                        onTap: _createSetDialog,
                        child: Text('＋ 题库集',
                            style: TextStyle(
                                fontSize: 12.5,
                                fontWeight: FontWeight.w600,
                                color: p.bar)),
                      ),
                    ],
                  ),
                ),

                // 题库集横向滚动 .set-row
                if (s.bankSets.isNotEmpty) ...[
                  const SizedBox(height: 10),
                  SizedBox(
                    height: 34,
                    child: EdgeFadeScrollMask(
                      axis: Axis.horizontal,
                      child: ListView(
                        scrollDirection: Axis.horizontal,
                        padding: const EdgeInsets.symmetric(horizontal: 16),
                        children: [
                          _setChip('', '全部', null, p),
                          ...s.bankSets.map((bs) {
                            final cnt = s.banks.where((b) => b.setId == bs.id).length;
                            return _setChip(bs.id, bs.name, cnt, p);
                          }),
                        ],
                      ),
                    ),
                  ),
                ],
                const SizedBox(height: 10),

                // 题库空状态或列表
                if (filtered.isEmpty)
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 20),
                    child: GlassCard(
                      palette: p,
                      surfaceMode: s.settings.surfaceMode,
                      padding: const EdgeInsets.all(24),
                      child: Column(
                        children: [
                          Text(
                            _activeSetId.isNotEmpty ? '这个题库集还是空的' : '还没有题库',
                            style: TextStyle(
                                fontSize: 15,
                                fontWeight: FontWeight.w700,
                                color: p.textPrimary),
                          ),
                          if (_activeSetId.isNotEmpty) ...[
                            const SizedBox(height: 12),
                            MiniBtn(
                              label: '查看全部题库',
                              palette: p,
                              primary: true,
                              onTap: () => setState(() => _activeSetId = ''),
                            ),
                          ],
                        ],
                      ),
                    ),
                  )
                else if (isWide)
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 16),
                    child: GridView.builder(
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
                        crossAxisCount: MediaQuery.of(context).size.width >= 1080 ? 3 : 2,
                        crossAxisSpacing: 12,
                        mainAxisSpacing: 10,
                        mainAxisExtent: 104,
                      ),
                      itemCount: filtered.length,
                      itemBuilder: (_, idx) => _bankRow(filtered[idx], idx, s, p, fs),
                    ),
                  )
                else
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 16),
                    child: ReorderableListView.builder(
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      buildDefaultDragHandles: false,
                      proxyDecorator: (child, index, animation) {
                        final item = (index >= 0 && index < filtered.length)
                            ? filtered[index]
                            : null;
                        final proxyCard = item != null
                            ? _bankRow(item, index, s, p, fs, isDraggingProxy: true)
                            : child;
                        return AnimatedBuilder(
                          animation: animation,
                          builder: (_, c) {
                            final t = Curves.easeOutCubic.transform(animation.value);
                            final scale = lerpDouble(1.0, 1.022, t)!;
                            final shadowAlpha = lerpDouble(0.0, p.isDark ? 0.34 : 0.14, t)!;
                            return Padding(
                              padding: const EdgeInsets.only(bottom: 10),
                              child: Transform.scale(
                                scale: scale,
                                alignment: Alignment.center,
                                child: DecoratedBox(
                                  decoration: BoxDecoration(
                                    borderRadius: BorderRadius.circular(16),
                                    boxShadow: [
                                      BoxShadow(
                                        color: Colors.black.withValues(alpha: shadowAlpha),
                                        blurRadius: lerpDouble(0.0, 22.0, t)!,
                                        offset: Offset(0, lerpDouble(0.0, 9.0, t)!),
                                      ),
                                    ],
                                  ),
                                  child: Material(
                                    color: Colors.transparent,
                                    surfaceTintColor: Colors.transparent,
                                    elevation: 0,
                                    shape: RoundedRectangleBorder(
                                      borderRadius: BorderRadius.circular(16),
                                    ),
                                    clipBehavior: Clip.antiAlias,
                                    child: c,
                                  ),
                                ),
                              ),
                            );
                          },
                          child: proxyCard,
                        );
                      },
                      itemCount: filtered.length,
                      onReorderStart: (_) => _cancelHold(),
                      onReorder: (oldIndex, newIndex) async {
                        if (newIndex > oldIndex) newIndex -= 1;
                        if (oldIndex == newIndex) return;
                        final ids = filtered.map((b) => b.id).toList();
                        final moved = ids.removeAt(oldIndex);
                        ids.insert(newIndex, moved);
                        await s.reorderFilteredBanks(ids);
                      },
                      itemBuilder: (_, idx) {
                        final b = filtered[idx];
                        return ReorderableDelayedDragStartListener(
                          key: ValueKey('bank_${b.id}'),
                          index: idx,
                          enabled: !_selectMode,
                          child: Padding(
                            padding: const EdgeInsets.only(bottom: 10),
                            child: _bankRow(b, idx, s, p, fs),
                          ),
                        );
                      },
                    ),
                  ),


              ],
            ),
          ),

          // 多选操作悬浮栏（两行布局，防止窄屏或大字号下按钮被裁切）
          if (_selectMode)
            Positioned(
              left: 16,
              right: 16,
              bottom: 94,
              child: Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 560),
                  child: GlassCard(
                    palette: p,
                    surfaceMode: s.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(18),
                    padding: const EdgeInsets.fromLTRB(14, 10, 14, 12),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Row(
                          children: [
                            Text(
                              '已选 ${_selectedIds.length} 个',
                              style: TextStyle(
                                fontSize: 13,
                                fontWeight: FontWeight.w700,
                                color: p.textPrimary,
                              ),
                            ),
                            const Spacer(),
                            GestureDetector(
                              onTap: () {
                                setState(() {
                                  if (_selectedIds.length == filtered.length &&
                                      filtered.isNotEmpty) {
                                    _selectedIds.clear();
                                  } else {
                                    _selectedIds
                                      ..clear()
                                      ..addAll(filtered.map((b) => b.id));
                                  }
                                });
                              },
                              child: Text(
                                _selectedIds.length == filtered.length && filtered.isNotEmpty
                                    ? '取消全选'
                                    : '全选',
                                style: TextStyle(
                                  fontSize: 12.5,
                                  fontWeight: FontWeight.w600,
                                  color: p.bar,
                                ),
                              ),
                            ),
                            const SizedBox(width: 14),
                            GestureDetector(
                              onTap: () {
                                setState(() {
                                  _selectMode = false;
                                  _selectedIds.clear();
                                });
                              },
                              child: Text(
                                '退出',
                                style: TextStyle(
                                  fontSize: 12.5,
                                  fontWeight: FontWeight.w600,
                                  color: p.textMuted,
                                ),
                              ),
                            ),
                          ],
                        ),
                        const SizedBox(height: 10),
                        Row(
                          children: [
                            Expanded(
                              child: _multiAction('移动', false, p, _moveSelectedToSet),
                            ),
                            const SizedBox(width: 6),
                            Expanded(
                              child: _multiAction('合并', false, p, _mergeSelected),
                            ),
                            const SizedBox(width: 6),
                            Expanded(
                              child: _multiAction('分享', false, p, _shareSelected),
                            ),
                            const SizedBox(width: 6),
                            Expanded(
                              child: _multiAction('蓝牙', true, p, () {
                                Navigator.push(
                                  context,
                                  MaterialPageRoute(
                                    builder: (_) => BtShareScreen(
                                      state: s,
                                      initialBankIds: _selectedIds.toList(),
                                    ),
                                  ),
                                );
                              }),
                            ),
                            const SizedBox(width: 6),
                            Expanded(
                              child: _multiAction('快传', false, p, () {
                                if (_selectedIds.isEmpty) {
                                  ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                                    const SnackBar(content: Text('请先勾选至少一个题库')),
                                  );
                                  return;
                                }
                                Navigator.push(
                                  context,
                                  MaterialPageRoute(
                                    builder: (_) => LanTransferScreen(
                                      state: s,
                                      preselectedBankIds: _selectedIds.toList(),
                                    ),
                                  ),
                                );
                              }),
                            ),
                            const SizedBox(width: 6),
                            Expanded(
                              child: _multiAction('删除', false, p, _deleteSelected),
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    ),
    );
  }

  Widget _deckItem(String num, String label, AppPalette p, bool warn, double fs) {
    return Expanded(
      child: Column(
        children: [
          Text(
            num,
            style: TextStyle(
              fontSize: 20,
              fontWeight: FontWeight.w700,
              color: warn ? const Color(0xFFD99A2B) : p.textPrimary,
            ),
          ),
          const SizedBox(height: 2),
          Text(
            label,
            style: TextStyle(fontSize: 11, color: p.textMuted),
          ),
        ],
      ),
    );
  }

  Widget _deckDivider(AppPalette p) => Container(
        width: 0.8,
        height: 24,
        color: p.line.withValues(alpha: 0.8),
      );

  Widget _setChip(String id, String name, int? count, AppPalette p) {
    final active = _activeSetId == id;
    final fg = active
        ? (p.isDark && p.key == 'obsidian' ? const Color(0xFF0C0D10) : Colors.white)
        : p.textSecondary;
    return GestureDetector(
      onTap: () => setState(() => _activeSetId = id),
      onLongPress: id.isEmpty ? null : () => _showSetActionSheet(id, name),
      child: Container(
        margin: const EdgeInsets.only(right: 8),
        padding: EdgeInsets.only(
          left: 12,
          right: (active && id.isNotEmpty) ? 6 : 12,
        ),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: active ? p.bar : p.card.withValues(alpha: p.isDark ? 0.72 : 0.88),
          borderRadius: BorderRadius.circular(999),
          border: Border.all(color: active ? p.bar : p.line.withValues(alpha: 0.85)),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              count == null ? name : '$name $count',
              style: TextStyle(
                fontSize: 12,
                fontWeight: FontWeight.w600,
                color: fg,
              ),
            ),
            if (active && id.isNotEmpty) ...[
              const SizedBox(width: 4),
              GestureDetector(
                onTap: () => _showSetActionSheet(id, name),
                child: Container(
                  width: 18,
                  height: 18,
                  decoration: BoxDecoration(
                    color: fg.withValues(alpha: 0.2),
                    shape: BoxShape.circle,
                  ),
                  alignment: Alignment.center,
                  child: Icon(Icons.more_horiz_rounded, size: 12, color: fg),
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _bankRow(QuestionBank b, int idx, AppState s, AppPalette p, double fs, {bool isDraggingProxy = false}) {
    final checked = _selectedIds.contains(b.id);
    final setName = s.bankSets.where((x) => x.id == b.setId).map((x) => x.name).firstOrNull;
    final recCount = s.records.where((r) => r.bankId == b.id).length;

    final card = GlassCard(
      palette: p,
      surfaceMode: s.settings.surfaceMode,
      enableBlur: !isDraggingProxy,
      borderRadius: BorderRadius.circular(16),
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
      onTap: () {
        if (_justEnteredSelect) {
          _justEnteredSelect = false;
          return;
        }
        if (_selectMode) {
          setState(() {
            if (checked) {
              _selectedIds.remove(b.id);
            } else {
              _selectedIds.add(b.id);
            }
          });
          return;
        }
        Navigator.push(
          context,
          MaterialPageRoute(builder: (_) => DetailScreen(state: s, bankId: b.id)),
        );
      },
      onLongPress: null,
      child: Row(
        children: [
          BankTile(title: b.title, toneIndex: b.id.codeUnits.fold<int>(0, (acc, c) => (acc * 31 + c) & 0x7FFFFFFF)),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Text(
                  b.title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.w700,
                    color: p.textPrimary,
                  ),
                ),
                const SizedBox(height: 4),
                Row(
                  children: [
                    _miniChip('${b.questions.length} 题', p),
                    if (setName != null) ...[
                      const SizedBox(width: 5),
                      _miniChip(setName, p),
                    ],
                    const SizedBox(width: 6),
                    Expanded(
                      child: Text(
                        _typeSummary(b),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(fontSize: 11, color: p.textMuted),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 4),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text(
                      recCount > 0 ? '已练 $recCount 次' : '尚未练习',
                      style: TextStyle(fontSize: 11, color: p.textMuted),
                    ),
                    Text(
                      _formatDate(b.updatedAt),
                      style: TextStyle(fontSize: 11, color: p.textMuted),
                    ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(width: 6),
          if (_selectMode)
            Icon(
              checked ? Icons.check_circle_rounded : Icons.radio_button_unchecked_rounded,
              color: checked ? p.bar : p.textMuted,
              size: 22,
            )
          else
            GestureDetector(
              onTap: () => _showBankActionSheet(b),
              behavior: HitTestBehavior.opaque,
              child: Container(
                width: 32,
                height: 32,
                decoration: BoxDecoration(
                  color: Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card),
                  shape: BoxShape.circle,
                ),
                alignment: Alignment.center,
                child: Icon(Icons.more_horiz_rounded, size: 18, color: p.bar),
              ),
            ),
        ],
      ),
    );

    if (isDraggingProxy) return card;
    return Listener(
      onPointerDown: (e) {
        if (_selectMode) return;
        _cancelHold();
        _holdOrigin = e.position;
        _holdBankId = b.id;
        _holdMoved = false;
        _holdTimer = Timer(const Duration(milliseconds: 420), () {
          if (!mounted || _selectMode || _holdMoved || _holdBankId != b.id) return;
          HapticFeedback.mediumImpact();
          _justEnteredSelect = true;
          setState(() {
            _selectMode = true;
            _selectedIds.add(b.id);
          });
        });
      },
      onPointerMove: (e) {
        final origin = _holdOrigin;
        if (origin != null && (e.position - origin).distance > 10.0) {
          _holdMoved = true;
          _holdTimer?.cancel();
          _holdTimer = null;
        }
      },
      onPointerUp: (_) {
        _cancelHold();
        if (_justEnteredSelect) {
          Future.delayed(const Duration(milliseconds: 120), () {
            _justEnteredSelect = false;
          });
        }
      },
      onPointerCancel: (_) => _cancelHold(),
      child: card,
    );
  }

  Widget _miniChip(String text, AppPalette p) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
        decoration: BoxDecoration(
          color: p.bar.withValues(alpha: p.isDark ? 0.2 : 0.08),
          borderRadius: BorderRadius.circular(5),
        ),
        child: Text(
          text,
          style: TextStyle(fontSize: 11.0, fontWeight: FontWeight.w600, color: p.bar),
        ),
      );

  Widget _multiAction(String label, bool primary, AppPalette p, VoidCallback onTap) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 7),
        decoration: BoxDecoration(
          color: primary ? p.bar : p.bg,
          borderRadius: BorderRadius.circular(10),
          border: primary ? null : Border.all(color: p.line),
        ),
        alignment: Alignment.center,
        child: FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            label,
            maxLines: 1,
            softWrap: false,
            style: TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: primary ? (p.isDark && p.key == 'obsidian' ? const Color(0xFF0C0D10) : Colors.white) : p.textPrimary,
            ),
          ),
        ),
      ),
    );
  }

  Future<void> _showBankActionSheet(QuestionBank b) async {
    final s = widget.state;
    final p = s.palette;
    final action = await showAppChoiceSheet<String>(
      context: context,
      palette: p,
      title: b.title,
      subtitle: '${b.questions.length} 道题',
      items: [
        const AppChoiceItem(
          value: 'bt',
          icon: Icons.bluetooth_rounded,
          label: '蓝牙传输',
        ),
        const AppChoiceItem(
          value: 'lan_transfer',
          icon: Icons.wifi_tethering_rounded,
          label: 'Wi-Fi 热点快传（局域网）',
        ),
        const AppChoiceItem(
          value: 'lan_pk',
          icon: Icons.sports_esports_outlined,
          label: '局域网实时 PK',
        ),
        const AppChoiceItem(
          value: 'share',
          icon: Icons.share_outlined,
          label: '系统分享文件 (.xxt)',
          
        ),
        if (s.bankSets.isNotEmpty)
          const AppChoiceItem(
            value: 'move',
            icon: Icons.drive_file_move_outlined,
            label: '移动到题库集',
            subtitle: '调整该题库所属分组',
          ),
        const AppChoiceItem(
          value: 'delete',
          icon: Icons.delete_outline_rounded,
          label: '删除题库',
          danger: true,
        ),
      ],
    );
    if (!mounted || action == null) return;
    if (action == 'bt') {
      Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => BtShareScreen(
            state: s,
            initialBankIds: [b.id],
          ),
        ),
      );
    } else if (action == 'lan_transfer') {
      Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => LanTransferScreen(
            state: s,
            preselectedBankIds: [b.id],
          ),
        ),
      );
    } else if (action == 'lan_pk') {
      Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => LanPkScreen(
            state: s,
            bank: b,
          ),
        ),
      );
    } else if (action == 'share') {
      await BluetoothShareService.shareBankAsXxt(b);
    } else if (action == 'move') {
      final picked = await showBankSetPickerDialog(
        context: context,
        state: s,
        title: '选择目标题库集',
        subtitle: '《${b.title}》',
        currentSetId: b.setId,
      );
      if (picked != null) {
        await s.moveBanksToSet([b.id], picked);
      }
    } else if (action == 'delete') {
      final ok = await showAppModal(
        context: context,
        palette: p,
        badgeText: '危险操作',
        title: '删除此题库？',
        content: '将永久删除《${b.title}》及其关联的错题记录。',
        confirmText: '确认删除',
        danger: true,
      );
      if (ok == true) await s.deleteBank(b.id);
    }
  }

  Future<void> _moveSelectedToSet() async {
    if (_selectedIds.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先勾选至少一个题库')),
      );
      return;
    }
    final s = widget.state;
    final count = _selectedIds.length;
    final picked = await showBankSetPickerDialog(
      context: context,
      state: s,
      title: '批量移入题库集',
      subtitle: '已选 $count 个题库',
    );
    if (picked == null || !mounted) return;
    await s.moveBanksToSet(_selectedIds, picked);
    final setName = picked.isEmpty
        ? '全部题库（已移出分组）'
        : (s.bankSets.where((bs) => bs.id == picked).map((bs) => bs.name).firstOrNull ?? '目标题库集');
    if (!mounted) return;
    setState(() {
      _selectMode = false;
      _selectedIds.clear();
    });
    ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
      SnackBar(content: Text('已将 $count 个题库移入「$setName」')),
    );
  }

  Future<void> _editGoalDialog() async {
    final val = await showAppInputDialog(
      context: context,
      palette: widget.state.palette,
      title: '修改每日刷题目标',
      subtitle: '范围 1 ~ 500 题',
      initialValue: '${widget.state.settings.dailyGoal}',
      keyboardType: TextInputType.number,
      suffixText: '题 / 天',
      confirmText: '保存',
    );
    final n = int.tryParse(val ?? '');
    if (n != null && n >= 1 && n <= 500) {
      await widget.state.updateSettings(widget.state.settings.copyWith(dailyGoal: n));
    }
  }

  Future<void> _createSetDialog() async {
    final name = await showAppInputDialog(
      context: context,
      palette: widget.state.palette,
      title: '新建题库集',
      hintText: '例如：期末复习',
      confirmText: '创建',
    );
    if (name != null && name.trim().isNotEmpty) {
      await widget.state.addBankSet(name);
    }
  }

  Future<void> _showSetActionSheet(String setId, String currentName) async {
    final s = widget.state;
    final p = s.palette;
    final action = await showAppChoiceSheet<String>(
      context: context,
      palette: p,
      title: currentName,
      subtitle: '题库集管理',
      items: const [
        AppChoiceItem(
          value: 'lan_transfer',
          icon: Icons.wifi_tethering_rounded,
          label: 'Wi-Fi 热点快传（局域网）',
          subtitle: '一键快传该分组下全部题库',
        ),
        AppChoiceItem(
          value: 'rename',
          icon: Icons.edit_outlined,
          label: '重命名题库集',
        ),
        AppChoiceItem(
          value: 'delete',
          icon: Icons.delete_outline_rounded,
          label: '删除题库集',
          
          danger: true,
        ),
      ],
    );
    if (!mounted || action == null) return;
    if (action == 'lan_transfer') {
      final ids = s.banks
          .where((b) => b.setId == setId)
          .map((b) => b.id)
          .toList();
      if (ids.isEmpty) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          const SnackBar(content: Text('该题库集下暂无可快传的题库')),
        );
        return;
      }
      Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => LanTransferScreen(
            state: s,
            preselectedBankIds: ids,
          ),
        ),
      );
    } else if (action == 'rename') {
      final next = await showAppInputDialog(
        context: context,
        palette: p,
        title: '重命名题库集',
        initialValue: currentName,
        hintText: '输入新名称',
        confirmText: '保存',
      );
      if (next != null && next.trim().isNotEmpty) {
        await s.updateBankSet(setId, next);
      }
    } else if (action == 'delete') {
      final ok = await showAppModal(
        context: context,
        palette: p,
        badgeText: '确认删除',
        title: '删除题库集「$currentName」？',
        content: '题库集内的题库不会被删除，将自动移出分组。',
        confirmText: '删除',
        danger: true,
      );
      if (ok == true) {
        await s.deleteBankSet(setId);
        if (mounted && _activeSetId == setId) {
          setState(() => _activeSetId = '');
        }
      }
    }
  }

  Future<void> _deleteSelected() async {
    if (_selectedIds.isEmpty) return;
    final count = _selectedIds.length;
    final ok = await showAppModal(
      context: context,
      palette: widget.state.palette,
      badgeText: '危险操作',
      title: '删除所选 $count 个题库？',
      content: '删除后将移除所选题库及其关联错题记录，且无法恢复。',
      confirmText: '确认删除',
      danger: true,
    );
    if (ok != true) return;
    final ids = _selectedIds.toList();
    for (final id in ids) {
      await widget.state.deleteBank(id);
    }
    if (!mounted) return;
    setState(() {
      _selectMode = false;
      _selectedIds.clear();
    });
    ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
      SnackBar(content: Text('已删除 $count 个题库')),
    );
  }

  Future<void> _mergeSelected() async {
    if (_selectedIds.length < 2) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请至少选择 2 个题库进行合并去重')),
      );
      return;
    }
    await widget.state.mergeBanksByIds(_selectedIds.toList(), '合并题库');
    setState(() {
      _selectMode = false;
      _selectedIds.clear();
    });
  }

  Future<void> _shareSelected() async {
    if (_selectedIds.isEmpty) return;
    final picked = widget.state.banks.where((b) => _selectedIds.contains(b.id)).toList();
    if (picked.isEmpty) return;
    await BluetoothShareService.shareBanksAsXxt(picked);
  }
}
