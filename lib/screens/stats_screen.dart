import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../models/models.dart';
import '../services/fsrs_scheduler.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/forgetting_curve_chart.dart';
import '../services/study_budget_service.dart';
import '../widgets/mini_components.dart';
import 'error_diagnosis_screen.dart';
import 'record_screen.dart';

/// 1:1 复刻小程序 pages/stats/stats（支持按「全部 / 题库集 / 指定题库」筛选学情分析）
class StatsScreen extends StatefulWidget {
  final AppState state;
  const StatsScreen({super.key, required this.state});

  @override
  State<StatsScreen> createState() => _StatsScreenState();
}

class _StatsScreenState extends State<StatsScreen> {
  // scopeType: 'all' | 'set' | 'bank'
  String _scopeType = 'all';
  String _scopeId = '';

  void _ensureValidScope(AppState s) {
    if (_scopeType == 'set' && !s.bankSets.any((bs) => bs.id == _scopeId)) {
      _scopeType = 'all';
      _scopeId = '';
    } else if (_scopeType == 'bank' && !s.banks.any((b) => b.id == _scopeId)) {
      _scopeType = 'all';
      _scopeId = '';
    }
  }

  List<QuestionBank> _scopedBanks(AppState s) {
    if (_scopeType == 'set') {
      return s.banks.where((b) => b.setId == _scopeId).toList();
    }
    if (_scopeType == 'bank') {
      return s.banks.where((b) => b.id == _scopeId).toList();
    }
    return s.banks;
  }

  String _scopeLabel(AppState s) {
    if (_scopeType == 'set') {
      final match = s.bankSets.where((x) => x.id == _scopeId).firstOrNull;
      return match == null ? '全部题库' : '题库集：${match.name}';
    }
    if (_scopeType == 'bank') {
      final match = s.banks.where((x) => x.id == _scopeId).firstOrNull;
      return match == null ? '全部题库' : match.title;
    }
    return '全部题库';
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    _ensureValidScope(s);
    final p = s.palette;
    final isWide = MediaQuery.of(context).size.width >= 760;

    final scopedBanks = _scopedBanks(s);
    final scopedBankIds = scopedBanks.map((b) => b.id).toSet();
    final totalQuestions =
        scopedBanks.fold<int>(0, (sum, b) => sum + b.questions.length);

    final scopedRecords = _scopeType == 'all'
        ? s.records
        : s.records.where((r) => scopedBankIds.contains(r.bankId)).toList();

    final scopedWrongMap = _scopeType == 'all'
        ? s.wrongItems
        : Map.fromEntries(
            s.wrongItems.entries.where((e) => scopedBankIds.contains(e.value.bankId)),
          );

    final avgAcc = scopedRecords.isEmpty
        ? 0.0
        : scopedRecords.map((r) => r.accuracy).reduce((a, b) => a + b) /
            scopedRecords.length;
    final totalW = scopedWrongMap.length;
    final masteredW = scopedWrongMap.values.where((w) => w.mastered).length;
    final activeWrong =
        scopedWrongMap.values.where((w) => !w.mastered).toList();

    final avgStability = FsrsScheduler.activeAverageStability(activeWrong);
    final avgRet = FsrsScheduler.averageRetention(activeWrong);
    final daysToExam = FsrsScheduler.daysUntilExam(s.settings.fsrs.examDate);

    // 仅在「全部」视图使用全局每日打卡，按题库/题库集筛选时聚合该范围内练习记录的题量
    final Map<String, int> scopedDailyCounts = _scopeType == 'all'
        ? s.dailyCounts
        : () {
            final map = <String, int>{};
            final fmt = DateFormat('yyyy-MM-dd');
            for (final r in scopedRecords) {
              final day = fmt.format(
                  DateTime.fromMillisecondsSinceEpoch(r.finishedAt));
              map[day] = (map[day] ?? 0) + r.total;
            }
            return map;
          }();

    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);

    final trendCard = _buildScoreTrendCard(
      scopedRecords: scopedRecords,
      palette: p,
      surfaceMode: s.settings.surfaceMode,
    );
    final weeklyAccCard = _buildWeeklyAccuracyCard(
      scopedRecords: scopedRecords,
      palette: p,
      surfaceMode: s.settings.surfaceMode,
    );

    final budget = StudyBudgetService.compute(
      banks: s.banks,
      wrongItems: s.wrongItems,
      records: s.records,
      todayAnswered: s.todayAnswered,
      settings: s.settings,
    );
    final budgetCard = GlassCard(
      palette: p,
      surfaceMode: s.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text('动态复习预算',
                  style: TextStyle(
                      fontSize: 15,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const Spacer(),
              PillBadge(
                text: budget.daysRemaining >= 0
                    ? '距考试 ${budget.daysRemaining} 天'
                    : '日常计划',
                color: p.bar,
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            '今日建议 ${budget.dailyBudgetTotal} 题：到期复习 ${budget.budgetReview} · 错题巩固 ${budget.budgetWrong} · 新题推进 ${budget.budgetNew}',
            style: TextStyle(fontSize: 12.5, color: p.textPrimary, fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 4),
          Text(budget.statusHint,
              style: TextStyle(fontSize: 11.5, color: p.textMuted)),
          const SizedBox(height: 10),
          SizedBox(
            width: double.infinity,
            child: FilledButton.tonalIcon(
              onPressed: () => Navigator.push(
                context,
                MaterialPageRoute(
                  builder: (_) => ErrorDiagnosisScreen(state: s),
                ),
              ),
              icon: const Icon(Icons.bubble_chart_rounded, size: 18),
              label: const Text('打开错题根因图谱与薄弱诊断'),
            ),
          ),
        ],
      ),
    );

    final curveCard = GlassCard(
      palette: p,
      surfaceMode: s.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text('FSRS 遗忘曲线',
                  style: TextStyle(
                      fontSize: 15,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const Spacer(),
              PillBadge(
                text: '当前留存 ${(avgRet * 100).round()}%',
                color: avgRet < 0.8 ? p.danger : p.success,
              ),
            ],
          ),
          const SizedBox(height: 10),
          ForgettingCurveChart(
            stability: avgStability,
            desiredRetention: s.settings.fsrs.desiredRetention,
            palette: p,
            daysToExam: daysToExam,
            activeCount: activeWrong.length,
          ),
        ],
      ),
    );

    final heatmapCard = GlassCard(
      palette: p,
      surfaceMode: s.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text('近 12 周刷题热力图',
                  style: TextStyle(
                      fontSize: 15,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const Spacer(),
              if (_scopeType != 'all')
                PillBadge(text: '当前范围', color: p.bar),
            ],
          ),
          const SizedBox(height: 10),
          StudyHeatmap(
            data: scopedDailyCounts,
            baseColor: p.success,
            palette: p,
            weeks: 12,
            unit: '题',
          ),
        ],
      ),
    );

    return Scaffold(
      backgroundColor: Colors.transparent,
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: ListView(
        padding: EdgeInsets.only(
          top: MediaQuery.of(context).padding.top,
          bottom: 110,
        ),
        children: [
          PageHead(
            palette: p,
            tag: '学情',
            title: '学习统计',
          ),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 1080),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // 统计范围选择栏（全部 / 题库集 / 指定题库）
                    GlassCard(
                      palette: p,
                      surfaceMode: s.settings.surfaceMode,
                      borderRadius: BorderRadius.circular(18),
                      padding: const EdgeInsets.symmetric(
                          horizontal: 14, vertical: 12),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              Icon(Icons.filter_list_rounded,
                                  size: 16, color: p.bar),
                              const SizedBox(width: 6),
                              Text(
                                '分析范围',
                                style: TextStyle(
                                  fontSize: 13,
                                  fontWeight: FontWeight.w700,
                                  color: p.textPrimary,
                                ),
                              ),
                              const Spacer(),
                              GestureDetector(
                                onTap: () => _openScopePicker(s, p),
                                child: Container(
                                  padding: const EdgeInsets.symmetric(
                                      horizontal: 10, vertical: 4),
                                  decoration: BoxDecoration(
                                    color: softTint,
                                    borderRadius: BorderRadius.circular(999),
                                  ),
                                  child: Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      ConstrainedBox(
                                        constraints:
                                            const BoxConstraints(maxWidth: 160),
                                        child: Text(
                                          _scopeLabel(s),
                                          maxLines: 1,
                                          overflow: TextOverflow.ellipsis,
                                          style: TextStyle(
                                            fontSize: 12,
                                            fontWeight: FontWeight.w600,
                                            color: p.bar,
                                          ),
                                        ),
                                      ),
                                      const SizedBox(width: 2),
                                      Icon(Icons.keyboard_arrow_down_rounded,
                                          size: 16, color: p.bar),
                                    ],
                                  ),
                                ),
                              ),
                            ],
                          ),
                          if (s.bankSets.isNotEmpty || s.banks.isNotEmpty) ...[
                            const SizedBox(height: 10),
                            SizedBox(
                              height: 32,
                              child: ListView(
                                scrollDirection: Axis.horizontal,
                                children: [
                                  _scopeChip(
                                    label: '全部',
                                    active: _scopeType == 'all',
                                    p: p,
                                    onTap: () => setState(() {
                                      _scopeType = 'all';
                                      _scopeId = '';
                                    }),
                                  ),
                                  ...s.bankSets.map((bs) => _scopeChip(
                                        label: '集 · ${bs.name}',
                                        active: _scopeType == 'set' &&
                                            _scopeId == bs.id,
                                        p: p,
                                        onTap: () => setState(() {
                                          _scopeType = 'set';
                                          _scopeId = bs.id;
                                        }),
                                      )),
                                  ...s.banks.map((b) => _scopeChip(
                                        label: b.title,
                                        active: _scopeType == 'bank' &&
                                            _scopeId == b.id,
                                        p: p,
                                        onTap: () => setState(() {
                                          _scopeType = 'bank';
                                          _scopeId = b.id;
                                        }),
                                      )),
                                ],
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                    const SizedBox(height: 12),

                    // KPI 二级卡片网格
                    GridView.count(
                      crossAxisCount: isWide ? 4 : 2,
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      mainAxisSpacing: 10,
                      crossAxisSpacing: 10,
                      mainAxisExtent: 94,
                      children: [
                        _kpi(
                          _scopeType == 'bank' ? '题目总数' : '题库总数',
                          _scopeType == 'bank'
                              ? '$totalQuestions'
                              : '${scopedBanks.length}',
                          Icons.library_books_outlined,
                          p.bar,
                          p,
                        ),
                        _kpi(
                          '练习次数',
                          '${scopedRecords.length}',
                          Icons.history_rounded,
                          const Color(0xFF6366F1),
                          p,
                        ),
                        _kpi(
                          '平均正确率',
                          '${(avgAcc * 100).toStringAsFixed(1)}%',
                          Icons.track_changes_rounded,
                          p.success,
                          p,
                        ),
                        _kpi(
                          '错题掌握度',
                          totalW == 0
                              ? '100%'
                              : '${((masteredW / totalW) * 100).round()}%',
                          Icons.verified_outlined,
                          p.warning,
                          p,
                        ),
                      ],
                    ),
                    const SizedBox(height: 12),
                    if (isWide) ...[
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Expanded(child: trendCard),
                          const SizedBox(width: 12),
                          Expanded(child: weeklyAccCard),
                        ],
                      ),
                      const SizedBox(height: 12),
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Expanded(child: curveCard),
                          const SizedBox(width: 12),
                          Expanded(child: heatmapCard),
                        ],
                      ),
                    ] else ...[
                      trendCard,
                      const SizedBox(height: 12),
                      weeklyAccCard,
                      const SizedBox(height: 12),
                      budgetCard,
                      const SizedBox(height: 14),
                      curveCard,
                      const SizedBox(height: 12),
                      heatmapCard,
                    ],
                    const SizedBox(height: 16),
                    Text('最近练习记录',
                        style: TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary)),
                    const SizedBox(height: 8),
                    if (scopedRecords.isEmpty)
                      GlassCard(
                        palette: p,
                        surfaceMode: s.settings.surfaceMode,
                        borderRadius: BorderRadius.circular(18),
                        child: Center(
                          child: Text('当前范围暂无练习记录',
                              style:
                                  TextStyle(color: p.textMuted, fontSize: 13)),
                        ),
                      )
                    else
                      ...scopedRecords.take(15).map((r) {
                        final dt = DateFormat('MM-dd HH:mm').format(
                            DateTime.fromMillisecondsSinceEpoch(r.finishedAt));
                        final scoreColor =
                            r.accuracy >= 0.8 ? p.success : p.warning;
                        return GlassCard(
                          palette: p,
                          surfaceMode: s.settings.surfaceMode,
                          margin: const EdgeInsets.only(bottom: 10),
                          borderRadius: BorderRadius.circular(18),
                          padding: const EdgeInsets.symmetric(
                              horizontal: 14, vertical: 13),
                          onTap: () => Navigator.push(
                            context,
                            MaterialPageRoute(
                              builder: (_) => RecordScreen(state: s, record: r),
                            ),
                          ),
                          child: Row(
                            children: [
                              Container(
                                width: 42,
                                height: 42,
                                decoration: BoxDecoration(
                                  color: scoreColor.withValues(alpha: 0.12),
                                  borderRadius: BorderRadius.circular(13),
                                ),
                                alignment: Alignment.center,
                                child: Text(
                                  '${r.scorePercent.round()}',
                                  style: TextStyle(
                                    fontSize: 15,
                                    fontWeight: FontWeight.w800,
                                    color: scoreColor,
                                  ),
                                ),
                              ),
                              const SizedBox(width: 12),
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(r.bankTitle,
                                        maxLines: 1,
                                        overflow: TextOverflow.ellipsis,
                                        style: TextStyle(
                                            fontSize: 14.5,
                                            fontWeight: FontWeight.w700,
                                            color: p.textPrimary)),
                                    const SizedBox(height: 3),
                                    Text(
                                        '${r.mode.label} · ${r.correct}/${r.total} · $dt',
                                        style: TextStyle(
                                            fontSize: 12, color: p.textMuted)),
                                  ],
                                ),
                              ),
                              Container(
                                width: 28,
                                height: 28,
                                decoration: BoxDecoration(
                                  color: softTint,
                                  shape: BoxShape.circle,
                                ),
                                alignment: Alignment.center,
                                child: Icon(Icons.chevron_right_rounded,
                                    size: 18, color: p.bar),
                              ),
                            ],
                          ),
                        );
                      }),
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

  Widget _scopeChip({
    required String label,
    required bool active,
    required AppPalette p,
    required VoidCallback onTap,
  }) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        margin: const EdgeInsets.only(right: 8),
        padding: const EdgeInsets.symmetric(horizontal: 12),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: active ? p.bar : Color.alphaBlend(p.bar.withValues(alpha: 0.06), p.card),
          borderRadius: BorderRadius.circular(999),
          border: Border.all(
            color: active ? p.bar : p.line.withValues(alpha: 0.7),
          ),
        ),
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 140),
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: active
                  ? (p.isDark && p.key == 'obsidian'
                      ? const Color(0xFF0C0D10)
                      : Colors.white)
                  : p.textSecondary,
            ),
          ),
        ),
      ),
    );
  }

  Widget _kpi(
    String label,
    String val,
    IconData icon,
    Color c,
    AppPalette p,
  ) =>
      GlassCard(
        palette: p,
        surfaceMode: widget.state.settings.surfaceMode,
        borderRadius: BorderRadius.circular(18),
        padding: const EdgeInsets.all(14),
        child: Row(
          children: [
            Container(
              width: 38,
              height: 38,
              decoration: BoxDecoration(
                color: c.withValues(alpha: 0.13),
                borderRadius: BorderRadius.circular(12),
              ),
              alignment: Alignment.center,
              child: Icon(icon, size: 19, color: c),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  FittedBox(
                    fit: BoxFit.scaleDown,
                    child: Text(val,
                        style: TextStyle(
                            fontSize: 19,
                            fontWeight: FontWeight.w800,
                            color: c)),
                  ),
                  const SizedBox(height: 2),
                  Text(label,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(fontSize: 11.5, color: p.textMuted)),
                ],
              ),
            ),
          ],
        ),
      );

  Future<void> _openScopePicker(AppState s, AppPalette p) async {
    await showModalBottomSheet<void>(
      context: context,
      backgroundColor: p.card,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
      ),
      builder: (ctx) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 14),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              AppSheetHandle(palette: p),
              Text('选择分析范围',
                  style: TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const SizedBox(height: 10),
              ConstrainedBox(
                constraints: const BoxConstraints(maxHeight: 360),
                child: ListView(
                  shrinkWrap: true,
                  children: [
                    ListTile(
                      leading: Icon(Icons.all_inclusive_rounded, color: p.bar),
                      title: const Text('全部题库'),
                      trailing: _scopeType == 'all'
                          ? Icon(Icons.check_rounded, color: p.bar)
                          : null,
                      onTap: () {
                        setState(() {
                          _scopeType = 'all';
                          _scopeId = '';
                        });
                        Navigator.pop(ctx);
                      },
                    ),
                    if (s.bankSets.isNotEmpty) ...[
                      Padding(
                        padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
                        child: Text('题库集',
                            style: TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w700,
                                color: p.textMuted)),
                      ),
                      ...s.bankSets.map((bs) {
                        final cnt =
                            s.banks.where((b) => b.setId == bs.id).length;
                        final selected =
                            _scopeType == 'set' && _scopeId == bs.id;
                        return ListTile(
                          leading: Icon(Icons.folder_outlined, color: p.bar),
                          title: Text(bs.name),
                          subtitle: Text('$cnt 个题库'),
                          trailing: selected
                              ? Icon(Icons.check_rounded, color: p.bar)
                              : null,
                          onTap: () {
                            setState(() {
                              _scopeType = 'set';
                              _scopeId = bs.id;
                            });
                            Navigator.pop(ctx);
                          },
                        );
                      }),
                    ],
                    if (s.banks.isNotEmpty) ...[
                      Padding(
                        padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
                        child: Text('单个题库',
                            style: TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w700,
                                color: p.textMuted)),
                      ),
                      ...s.banks.map((b) {
                        final selected =
                            _scopeType == 'bank' && _scopeId == b.id;
                        return ListTile(
                          leading:
                              Icon(Icons.menu_book_outlined, color: p.bar),
                          title: Text(b.title),
                          subtitle: Text('${b.questions.length} 题'),
                          trailing: selected
                              ? Icon(Icons.check_rounded, color: p.bar)
                              : null,
                          onTap: () {
                            setState(() {
                              _scopeType = 'bank';
                              _scopeId = b.id;
                            });
                            Navigator.pop(ctx);
                          },
                        );
                      }),
                    ],
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildScoreTrendCard({
    required List<PracticeRecord> scopedRecords,
    required AppPalette palette,
    required String surfaceMode,
  }) {
    final sorted = List<PracticeRecord>.from(scopedRecords)
      ..sort((a, b) => a.finishedAt.compareTo(b.finishedAt));
    final recent = sorted.length > 10 ? sorted.sublist(sorted.length - 10) : sorted;
    final pcts = recent.map((r) => (r.accuracy * 100).round().clamp(0, 100)).toList();
    final avgPct = pcts.isEmpty
        ? 0
        : (pcts.reduce((a, b) => a + b) / pcts.length).round();
    final maxPct = pcts.isEmpty ? 0 : pcts.reduce(math.max);
    final minPct = pcts.isEmpty ? 0 : pcts.reduce(math.min);
    final fmt = DateFormat('MM-dd');
    final startLabel = recent.isEmpty
        ? '--'
        : fmt.format(DateTime.fromMillisecondsSinceEpoch(recent.first.finishedAt));
    final endLabel = recent.isEmpty
        ? '--'
        : fmt.format(DateTime.fromMillisecondsSinceEpoch(recent.last.finishedAt));

    return GlassCard(
      palette: palette,
      surfaceMode: surfaceMode,
      borderRadius: BorderRadius.circular(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text(
                '成绩走势',
                style: TextStyle(
                  fontSize: 15,
                  fontWeight: FontWeight.w700,
                  color: palette.textPrimary,
                ),
              ),
              const Spacer(),
              Text(
                '最近 ${recent.length} 次',
                style: TextStyle(
                  fontSize: 12,
                  color: palette.textMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              _trendStat('平均', '$avgPct%', palette),
              const SizedBox(width: 14),
              _trendStat('最高', '$maxPct%', palette),
              const SizedBox(width: 14),
              _trendStat('最低', '$minPct%', palette),
            ],
          ),
          const SizedBox(height: 12),
          if (recent.isEmpty)
            SizedBox(
              height: 120,
              child: Center(
                child: Text(
                  '当前范围暂无练习记录',
                  style: TextStyle(fontSize: 12.5, color: palette.textMuted),
                ),
              ),
            )
          else ...[
            SizedBox(
              height: 132,
              width: double.infinity,
              child: RepaintBoundary(
                child: CustomPaint(
                painter: _ScoreTrendPainter(
                  values: pcts,
                  lineColor: palette.bar,
                  gridColor: palette.line,
                  dotBorderColor: palette.card,
                ),
                ),
              ),
            ),
            const SizedBox(height: 6),
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(startLabel,
                    style: TextStyle(fontSize: 11, color: palette.textMuted)),
                if (recent.length > 1)
                  Text(endLabel,
                      style: TextStyle(fontSize: 11, color: palette.textMuted)),
              ],
            ),
          ],
        ],
      ),
    );
  }

  Widget _trendStat(String label, String value, AppPalette palette) {
    return RichText(
      text: TextSpan(
        style: TextStyle(fontSize: 12.5, color: palette.textMuted),
        children: [
          TextSpan(text: '$label '),
          TextSpan(
            text: value,
            style: TextStyle(
              fontWeight: FontWeight.w700,
              color: palette.textPrimary,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildWeeklyAccuracyCard({
    required List<PracticeRecord> scopedRecords,
    required AppPalette palette,
    required String surfaceMode,
  }) {
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    final fmtKey = DateFormat('yyyy-MM-dd');
    final fmtMd = DateFormat('MM-dd');
    const weekNames = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'];

    final dayBuckets = <String, List<double>>{};
    for (final r in scopedRecords) {
      final key = fmtKey.format(DateTime.fromMillisecondsSinceEpoch(r.finishedAt));
      (dayBuckets[key] ??= []).add(r.accuracy * 100);
    }

    int practicedDays = 0;
    double sumActive = 0;
    final days = List.generate(7, (i) {
      final d = today.subtract(Duration(days: 6 - i));
      final key = fmtKey.format(d);
      final list = dayBuckets[key];
      final hasData = list != null && list.isNotEmpty;
      final avg = hasData
          ? (list.reduce((a, b) => a + b) / list.length).round().clamp(0, 100)
          : 0;
      if (hasData) {
        practicedDays++;
        sumActive += avg;
      }
      return (
        md: fmtMd.format(d),
        wk: weekNames[d.weekday - 1],
        hasData: hasData,
        pct: avg,
      );
    });

    final overallAvg =
        practicedDays == 0 ? 0 : (sumActive / practicedDays).round();

    return GlassCard(
      palette: palette,
      surfaceMode: surfaceMode,
      borderRadius: BorderRadius.circular(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text(
                '近 7 天正确率',
                style: TextStyle(
                  fontSize: 15,
                  fontWeight: FontWeight.w700,
                  color: palette.textPrimary,
                ),
              ),
              const Spacer(),
              Text(
                '平均 $overallAvg% · $practicedDays 天有练习',
                style: TextStyle(
                  fontSize: 12,
                  color: palette.textMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),
          SizedBox(
            height: 152,
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.end,
              children: days.map((d) {
                final barH = d.hasData
                    ? math.max(8.0, (d.pct / 100.0) * 92.0)
                    : 6.0;
                return Expanded(
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.end,
                    children: [
                      if (d.hasData) ...[
                        Text(
                          '${d.pct}%',
                          style: TextStyle(
                            fontSize: 11,
                            fontWeight: FontWeight.w700,
                            color: palette.bar,
                          ),
                        ),
                        const SizedBox(height: 4),
                      ],
                      Container(
                        width: 24,
                        height: barH,
                        decoration: BoxDecoration(
                          color: d.hasData
                              ? palette.bar
                              : palette.bar.withValues(alpha: 0.16),
                          borderRadius: BorderRadius.circular(999),
                        ),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        d.md,
                        style: TextStyle(
                          fontSize: 11.0,
                          color: d.hasData
                              ? palette.textPrimary
                              : palette.textMuted,
                          fontWeight:
                              d.hasData ? FontWeight.w600 : FontWeight.w400,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        d.wk,
                        style: TextStyle(
                          fontSize: 11.0,
                          color: palette.textMuted,
                        ),
                      ),
                    ],
                  ),
                );
              }).toList(),
            ),
          ),
        ],
      ),
    );
  }
}

class _ScoreTrendPainter extends CustomPainter {
  final List<int> values;
  final Color lineColor;
  final Color gridColor;
  final Color dotBorderColor;

  const _ScoreTrendPainter({
    required this.values,
    required this.lineColor,
    required this.gridColor,
    required this.dotBorderColor,
  });

  @override
  void paint(Canvas canvas, Size size) {
    const padX = 8.0;
    const padY = 10.0;
    final usableW = math.max(1.0, size.width - padX * 2);
    final usableH = math.max(1.0, size.height - padY * 2);

    // 水平虚线参考线（0%、50%、100%）
    final dashPaint = Paint()
      ..color = gridColor.withValues(alpha: 0.85)
      ..strokeWidth = 1.0;
    for (final frac in [0.0, 0.5, 1.0]) {
      final y = padY + usableH * frac;
      double x = 0;
      while (x < size.width) {
        canvas.drawLine(
          Offset(x, y),
          Offset(math.min(size.width, x + 4), y),
          dashPaint,
        );
        x += 8;
      }
    }

    if (values.isEmpty) return;

    final points = <Offset>[];
    for (int i = 0; i < values.length; i++) {
      final x = values.length == 1
          ? size.width / 2
          : padX + (i / (values.length - 1)) * usableW;
      final y = padY + usableH * (1.0 - (values[i].clamp(0, 100) / 100.0));
      points.add(Offset(x, y));
    }

    if (points.length >= 2) {
      final path = Path()..moveTo(points.first.dx, points.first.dy);
      for (int i = 1; i < points.length; i++) {
        path.lineTo(points[i].dx, points[i].dy);
      }
      canvas.drawPath(
        path,
        Paint()
          ..color = lineColor
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.0
          ..strokeJoin = StrokeJoin.round
          ..strokeCap = StrokeCap.round,
      );
    }

    final borderPaint = Paint()
      ..color = dotBorderColor
      ..style = PaintingStyle.fill;
    final dotPaint = Paint()
      ..color = lineColor
      ..style = PaintingStyle.fill;
    for (final pt in points) {
      canvas.drawCircle(pt, 5.2, borderPaint);
      canvas.drawCircle(pt, 3.6, dotPaint);
    }
  }

  @override
  bool shouldRepaint(covariant _ScoreTrendPainter old) =>
      old.values != values ||
      old.lineColor != lineColor ||
      old.gridColor != gridColor;
}
