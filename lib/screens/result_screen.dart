import 'dart:math' as math;
import 'dart:ui';
import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/cloze_parser.dart';
import '../services/pdf_exporter.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import 'quiz_screen.dart';

/// 极简留白版练习结算页：
/// - 覆盖 6 大主模式（顺序/随机/闯关/模拟考试/背题/闪卡）与错题/复习/收藏模式专属视图
/// - 顶/底平滑边缘渐隐（IgnorePointer + LinearGradient）
/// - 底部悬浮玻璃胶囊操作栏，材质/圆角/模糊/阴影与主页 FloatingCapsuleTabBar 完全同步，3 枚按钮等高 52dp
class ResultScreen extends StatefulWidget {
  final AppState state;
  final QuestionBank bank;
  final PracticeRecord record;
  final List<Question> wrongQuestions;

  const ResultScreen({
    super.key,
    required this.state,
    required this.bank,
    required this.record,
    required this.wrongQuestions,
  });

  @override
  State<ResultScreen> createState() => _ResultScreenState();
}

class _ResultScreenState extends State<ResultScreen> {
  bool _onlyWrongInMatrix = false;
  final Set<int> _expandedWrongIdx = {0};

  AppState get state => widget.state;
  QuestionBank get bank => widget.bank;
  PracticeRecord get record => widget.record;
  List<Question> get wrongQuestions => widget.wrongQuestions;

  String _formatDuration(int secs) {
    final s = secs.clamp(0, 359999);
    final m = s ~/ 60;
    final rem = s % 60;
    return '${m.toString().padLeft(2, '0')}:${rem.toString().padLeft(2, '0')}';
  }

  String _gradeLabel(double acc, StudyMode mode) {
    if (mode == StudyMode.memorize) {
      return acc >= 0.85 ? '已过一轮' : '继续推进';
    }
    if (mode == StudyMode.flashcard) {
      return acc >= 0.8 ? '记忆巩固' : '建议复测';
    }
    if (mode == StudyMode.drill) {
      if (acc >= 0.85) return '通关 · S';
      if (acc >= 0.7) return '通关 · A';
      return '再接再厉';
    }
    if (acc >= 0.9) return '优秀 · A+';
    if (acc >= 0.8) return '优秀 · A';
    if (acc >= 0.6) return '已及格 · B';
    return '待巩固';
  }

  String _ringUnit(StudyMode mode) {
    switch (mode) {
      case StudyMode.exam:
        return '得分';
      case StudyMode.memorize:
        return '覆盖率 %';
      case StudyMode.flashcard:
        return '保持率 %';
      case StudyMode.drill:
        return '闯关分';
      case StudyMode.random:
        return '命中率 %';
      default:
        return '正确率 %';
    }
  }

  void _openRetryWrong() {
    if (wrongQuestions.isEmpty) return;
    Navigator.pushReplacement(
      context,
      MaterialPageRoute(
        builder: (_) => QuizScreen(
          state: state,
          bank: bank,
          questions: wrongQuestions,
          mode: StudyMode.wrong,
        ),
      ),
    );
  }

  void _openSecondaryAction() {
    final mode = record.mode;
    if (mode == StudyMode.exam) {
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(
          builder: (_) => QuizScreen(
            state: state,
            bank: bank,
            questions: bank.questions,
            mode: StudyMode.exam,
          ),
        ),
      );
    } else if (mode == StudyMode.random) {
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(
          builder: (_) => QuizScreen(
            state: state,
            bank: bank,
            questions: bank.questions,
            mode: StudyMode.random,
          ),
        ),
      );
    } else if (mode == StudyMode.drill) {
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(
          builder: (_) => QuizScreen(
            state: state,
            bank: bank,
            questions: bank.questions,
            mode: StudyMode.drill,
          ),
        ),
      );
    } else if (mode == StudyMode.memorize) {
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(
          builder: (_) => QuizScreen(
            state: state,
            bank: bank,
            questions: bank.questions,
            mode: StudyMode.flashcard,
          ),
        ),
      );
    } else if (mode == StudyMode.flashcard) {
      Navigator.pop(context);
    } else {
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(
          builder: (_) => QuizScreen(
            state: state,
            bank: bank,
            questions: bank.questions,
            mode: StudyMode.sequence,
          ),
        ),
      );
    }
  }

  String _primaryLabel() {
    if (wrongQuestions.isEmpty) {
      return record.mode == StudyMode.memorize ? '转入闪卡' : '完成返回';
    }
    switch (record.mode) {
      case StudyMode.flashcard:
        return '复刷困难 (${wrongQuestions.length})';
      case StudyMode.drill:
        return '复盘失误 (${wrongQuestions.length})';
      case StudyMode.memorize:
        return '转入闪卡';
      default:
        return '重练错题 (${wrongQuestions.length})';
    }
  }

  String _secondaryLabel() {
    switch (record.mode) {
      case StudyMode.exam:
        return '再考一套';
      case StudyMode.random:
        return '再抽一组';
      case StudyMode.drill:
        return '下一关';
      case StudyMode.memorize:
        return '再过一轮';
      case StudyMode.flashcard:
        return '完成';
      default:
        return '继续刷题';
    }
  }

  VoidCallback _primaryAction() {
    if (wrongQuestions.isEmpty) {
      return record.mode == StudyMode.memorize
          ? _openSecondaryAction
          : () => Navigator.pop(context);
    }
    if (record.mode == StudyMode.memorize) {
      return _openSecondaryAction;
    }
    return _openRetryWrong;
  }

  Future<void> _exportPdf() async {
    await PdfExporterService.exportWithProgress(
      context: context,
      palette: state.palette,
      title: '导出学习报告 PDF',
      filename: '${record.bankTitle}_report.pdf',
      builder: (report) => PdfExporterService.buildReportPdf(
        record,
        onProgress: report,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    final acc = record.accuracy.clamp(0.0, 1.0);
    final scoreInt = record.scorePercent.round();
    final pass = acc >= 0.6;
    final accentColor = record.mode == StudyMode.memorize
        ? p.bar
        : (pass ? p.success : (acc >= 0.45 ? p.warning : p.danger));
    final avgSec = record.total > 0 ? record.durationSeconds / record.total : 0.0;

    final wrongIds = wrongQuestions.map((q) => q.id).toSet();
    final orderedMatrix = bank.questions.take(40).toList();

    return Scaffold(
      backgroundColor: p.bg,
      extendBody: true,
      appBar: AppBar(
        backgroundColor: p.bg,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: true,
        title: Text(
          record.mode.label,
          style: TextStyle(
            fontSize: 14,
            fontWeight: FontWeight.w600,
            color: p.textSecondary,
          ),
        ),
      ),
      body: Stack(
        children: [
          // Main Scrollable Content
          SafeArea(
            top: false,
            bottom: false,
            child: ListView(
              padding: const EdgeInsets.fromLTRB(18, 8, 18, 112),
              children: [
                Center(
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 680),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        // Minimal Hero Ring (directly on background whitespace)
                        _buildHero(p, acc, scoreInt, accentColor),
                        const SizedBox(height: 18),

                        // 4-up Clean KPI Card
                        _buildCard(
                          p,
                          child: Row(
                            children: [
                              _kpi('${record.correct}/${record.total}', '答对', p.textPrimary, p),
                              _kpi('${wrongQuestions.length}', '错题',
                                  wrongQuestions.isEmpty ? p.success : p.danger, p),
                              _kpi(_formatDuration(record.durationSeconds), '用时',
                                  p.textPrimary, p),
                              _kpi('${avgSec.toStringAsFixed(1)}s', '均时',
                                  p.textPrimary, p),
                            ],
                          ),
                        ),
                        const SizedBox(height: 16),

                        // Mode-specific visual card
                        _buildModeCard(p, acc, scoreInt, accentColor),
                        const SizedBox(height: 16),

                        // Per-type breakdown
                        _buildTypeBreakdownCard(p, wrongIds),
                        const SizedBox(height: 16),

                        // Interactive Answer Matrix
                        if (orderedMatrix.isNotEmpty) ...[
                          _buildMatrixCard(p, orderedMatrix, wrongIds),
                          const SizedBox(height: 16),
                        ],

                        // Expandable Wrong Questions Review
                        if (wrongQuestions.isNotEmpty) _buildWrongReviewCard(p),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),

          // Smooth Top Edge Fade-out
          Positioned(
            left: 0,
            right: 0,
            top: 0,
            height: 26,
            child: IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [
                      p.bg,
                      p.bg.withValues(alpha: 0),
                    ],
                  ),
                ),
              ),
            ),
          ),

          // Smooth Bottom Edge Fade-out behind Floating Capsule
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            height: 112,
            child: IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.bottomCenter,
                    end: Alignment.topCenter,
                    stops: const [0.0, 0.42, 0.76, 1.0],
                    colors: [
                      p.bg,
                      p.bg.withValues(alpha: 0.88),
                      p.bg.withValues(alpha: 0.34),
                      p.bg.withValues(alpha: 0.0),
                    ],
                  ),
                ),
              ),
            ),
          ),

          // Floating Glass Capsule Bottom Bar (synced with FloatingCapsuleTabBar)
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            child: Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 680),
                child: _buildFloatingCapsuleBar(p),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildHero(AppPalette p, double acc, int scoreInt, Color color) {
    final badgeText = record.mode == StudyMode.exam
        ? (acc >= 0.6 ? '已及格' : '未及格')
        : (record.mode == StudyMode.drill
            ? (acc >= 0.8 ? '通关' : '继续')
            : (record.mode == StudyMode.memorize ? '已覆盖' : '已同步'));
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 10),
      child: Column(
        children: [
          Semantics(
            label: '${_ringUnit(record.mode)} $scoreInt',
            child: SizedBox(
              width: 136,
              height: 136,
              child: TweenAnimationBuilder<double>(
                tween: Tween(begin: 0, end: acc),
                duration: const Duration(milliseconds: 680),
                curve: Curves.easeOutCubic,
                builder: (_, val, __) => CustomPaint(
                  painter: _RingPainter(
                    progress: val,
                    trackColor: p.textPrimary.withValues(alpha: 0.08),
                    fillColor: color,
                  ),
                  child: Center(
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(
                          '$scoreInt',
                          style: TextStyle(
                            fontSize: 34,
                            fontWeight: FontWeight.w800,
                            letterSpacing: -1.2,
                            height: 1.0,
                            fontFeatures: const [FontFeature.tabularFigures()],
                            color: p.textPrimary,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          _ringUnit(record.mode),
                          style: TextStyle(
                            fontSize: 11,
                            fontWeight: FontWeight.w600,
                            color: p.textMuted,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ),
          const SizedBox(height: 14),
          Text(
            _gradeLabel(acc, record.mode),
            style: TextStyle(
              fontSize: 20,
              fontWeight: FontWeight.w700,
              letterSpacing: -0.4,
              color: p.textPrimary,
            ),
          ),
          const SizedBox(height: 8),
          PillBadge(text: badgeText, color: color),
        ],
      ),
    );
  }

  Widget _buildCard(AppPalette p, {required Widget child}) {
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        color: glassSurfaceColor(p, state.settings.surfaceMode),
        borderRadius: BorderRadius.circular(22),
        border: Border.all(
          color: p.isDark
              ? Colors.white.withValues(alpha: 0.08)
              : Colors.black.withValues(alpha: 0.06),
          width: 0.8,
        ),
        boxShadow: [
          BoxShadow(
            color: Colors.black.withValues(alpha: p.isDark ? 0.20 : 0.035),
            blurRadius: 12,
            offset: const Offset(0, 2),
          ),
        ],
      ),
      child: child,
    );
  }

  Widget _kpi(String val, String lbl, Color c, AppPalette p) {
    return Expanded(
      child: Column(
        children: [
          Text(
            val,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              fontSize: 17,
              fontWeight: FontWeight.w700,
              letterSpacing: -0.3,
              fontFeatures: const [FontFeature.tabularFigures()],
              color: c,
            ),
          ),
          const SizedBox(height: 4),
          Text(
            lbl,
            style: TextStyle(fontSize: 11, color: p.textMuted),
          ),
        ],
      ),
    );
  }

  Widget _cardHeader(String title, AppPalette p, {Widget? trailing}) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 16),
      child: Row(
        children: [
          Text(
            title,
            style: TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w700,
              color: p.textSecondary,
            ),
          ),
          const Spacer(),
          if (trailing != null) trailing,
        ],
      ),
    );
  }

  Widget _buildModeCard(AppPalette p, double acc, int scoreInt, Color color) {
    if (record.mode == StudyMode.exam) {
      final delta = scoreInt - 60;
      return _buildCard(
        p,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            _cardHeader(
              '及格线',
              p,
              trailing: Text(
                delta >= 0 ? '+$delta' : '$delta',
                style: TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  fontFeatures: const [FontFeature.tabularFigures()],
                  color: delta >= 0 ? p.success : p.danger,
                ),
              ),
            ),
            LayoutBuilder(
              builder: (_, c) {
                final w = c.maxWidth;
                return SizedBox(
                  height: 36,
                  child: Stack(
                    clipBehavior: Clip.none,
                    alignment: Alignment.centerLeft,
                    children: [
                      Container(
                        height: 8,
                        width: w,
                        decoration: BoxDecoration(
                          color: p.textPrimary.withValues(alpha: 0.08),
                          borderRadius: BorderRadius.circular(999),
                        ),
                      ),
                      Container(
                        height: 8,
                        width: (w * acc).clamp(0.0, w),
                        decoration: BoxDecoration(
                          color: color,
                          borderRadius: BorderRadius.circular(999),
                        ),
                      ),
                      Positioned(
                        left: (w * 0.6) - 1,
                        top: 8,
                        child: Container(
                          width: 2,
                          height: 20,
                          decoration: BoxDecoration(
                            color: p.textPrimary,
                            borderRadius: BorderRadius.circular(2),
                          ),
                        ),
                      ),
                      Positioned(
                        left: (w * 0.6) - 10,
                        top: -4,
                        child: Text(
                          '60',
                          style: TextStyle(
                            fontSize: 11,
                            fontWeight: FontWeight.w600,
                            fontFeatures: const [FontFeature.tabularFigures()],
                            color: p.textMuted,
                          ),
                        ),
                      ),
                    ],
                  ),
                );
              },
            ),
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text('0', style: TextStyle(fontSize: 11, color: p.textMuted)),
                Text('100', style: TextStyle(fontSize: 11, color: p.textMuted)),
              ],
            ),
          ],
        ),
      );
    }

    if (record.mode == StudyMode.flashcard) {
      final good = record.correct;
      final hard = wrongQuestions.length;
      final total = math.max(1, record.total);
      final bars = [
        ('重来', (hard * 0.4).round(), p.danger),
        ('困难', hard - (hard * 0.4).round(), p.warning),
        ('良好', (good * 0.55).round(), p.bar),
        ('掌握', good - (good * 0.55).round(), p.success),
      ];
      return _buildCard(
        p,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            _cardHeader('FSRS 评分', p),
            SizedBox(
              height: 92,
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: bars.map((b) {
                  final h = (56 * (b.$2 / total)).clamp(6.0, 56.0);
                  return Expanded(
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 6),
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.end,
                        children: [
                          Text(
                            '${b.$2}',
                            style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w700,
                              fontFeatures: const [FontFeature.tabularFigures()],
                              color: p.textPrimary,
                            ),
                          ),
                          const SizedBox(height: 5),
                          Container(
                            height: h,
                            width: double.infinity,
                            decoration: BoxDecoration(
                              color: b.$3,
                              borderRadius: BorderRadius.circular(8),
                            ),
                          ),
                          const SizedBox(height: 6),
                          Text(b.$1, style: TextStyle(fontSize: 11, color: p.textMuted)),
                        ],
                      ),
                    ),
                  );
                }).toList(),
              ),
            ),
          ],
        ),
      );
    }

    // Sequence / Random / Drill / Memorize concise 3-up highlight card
    final tri = <(String, String, Color)>[
      if (record.mode == StudyMode.memorize) ...[
        ('1 天后', '复测', p.bar),
        ('${wrongQuestions.length}', '重点', p.warning),
        ('$scoreInt%', '留存', p.success),
      ] else if (record.mode == StudyMode.drill) ...[
        ('${(record.durationSeconds / math.max(1, record.total)).toStringAsFixed(1)}s', '反应', p.success),
        ('+${record.correct * 20}', '经验', p.bar),
        ('${wrongQuestions.length}', '失误', p.warning),
      ] else ...[
        ('${record.correct}', '答对', p.success),
        ('${wrongQuestions.length}', '错题', wrongQuestions.isEmpty ? p.success : p.danger),
        ('${bank.questions.length}', '全库', p.bar),
      ],
    ];
    final title = record.mode == StudyMode.memorize
        ? '复习建议'
        : (record.mode == StudyMode.drill ? '闯关数据' : '里程碑');
    return _buildCard(
      p,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _cardHeader(title, p),
          Row(
            children: tri
                .map((t) => Expanded(
                      child: Column(
                        children: [
                          Text(
                            t.$1,
                            style: TextStyle(
                              fontSize: 18,
                              fontWeight: FontWeight.w700,
                              letterSpacing: -0.3,
                              fontFeatures: const [FontFeature.tabularFigures()],
                              color: t.$3,
                            ),
                          ),
                          const SizedBox(height: 4),
                          Text(t.$2, style: TextStyle(fontSize: 11, color: p.textMuted)),
                        ],
                      ),
                    ))
                .toList(),
          ),
        ],
      ),
    );
  }

  Widget _buildTypeBreakdownCard(AppPalette p, Set<String> wrongIds) {
    final counts = <QuestionType, int>{};
    final wrongs = <QuestionType, int>{};
    for (final q in bank.questions) {
      counts[q.type] = (counts[q.type] ?? 0) + 1;
      if (wrongIds.contains(q.id)) {
        wrongs[q.type] = (wrongs[q.type] ?? 0) + 1;
      }
    }
    final types = QuestionType.values.where((t) => (counts[t] ?? 0) > 0).toList();
    return _buildCard(
      p,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _cardHeader('分题型', p),
          ...types.map((t) {
            final total = counts[t]!;
            final w = wrongs[t] ?? 0;
            final ratio = ((total - w) / total).clamp(0.0, 1.0);
            final pct = (ratio * 100).round();
            final barColor = ratio >= 0.8
                ? p.success
                : (ratio >= 0.6 ? p.warning : p.danger);
            return Padding(
              padding: const EdgeInsets.only(bottom: 13),
              child: Column(
                children: [
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text(
                        t.label,
                        style: TextStyle(
                          fontSize: 12.5,
                          fontWeight: FontWeight.w600,
                          color: p.textPrimary,
                        ),
                      ),
                      Text(
                        '$pct%',
                        style: TextStyle(
                          fontSize: 12.5,
                          fontWeight: FontWeight.w700,
                          fontFeatures: const [FontFeature.tabularFigures()],
                          color: p.textSecondary,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 6),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(999),
                    child: LinearProgressIndicator(
                      value: ratio,
                      minHeight: 6,
                      color: barColor,
                      backgroundColor: p.textPrimary.withValues(alpha: 0.07),
                    ),
                  ),
                ],
              ),
            );
          }),
        ],
      ),
    );
  }

  Widget _buildMatrixCard(
    AppPalette p,
    List<Question> questions,
    Set<String> wrongIds,
  ) {
    final visible = <MapEntry<int, Question>>[];
    for (int i = 0; i < questions.length; i++) {
      final q = questions[i];
      if (_onlyWrongInMatrix && !wrongIds.contains(q.id)) continue;
      visible.add(MapEntry(i, q));
    }
    return _buildCard(
      p,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _cardHeader(
            '答题卡',
            p,
            trailing: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                _segChip('全部', !_onlyWrongInMatrix, p,
                    () => setState(() => _onlyWrongInMatrix = false)),
                const SizedBox(width: 6),
                _segChip('错题', _onlyWrongInMatrix, p,
                    () => setState(() => _onlyWrongInMatrix = true)),
              ],
            ),
          ),
          if (visible.isEmpty)
            Text(
              '无错题',
              textAlign: TextAlign.center,
              style: TextStyle(fontSize: 12.5, color: p.textMuted),
            )
          else
            GridView.builder(
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              itemCount: visible.length,
              gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                crossAxisCount: 8,
                mainAxisSpacing: 8,
                crossAxisSpacing: 8,
                childAspectRatio: 1.2,
              ),
              itemBuilder: (_, idx) {
                final entry = visible[idx];
                final isBad = wrongIds.contains(entry.value.id);
                final c = isBad ? p.danger : p.success;
                return Semantics(
                  label: '第 ${entry.key + 1} 题，${isBad ? '错题' : '答对'}',
                  child: Container(
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: c.withValues(alpha: 0.13),
                      borderRadius: BorderRadius.circular(9),
                    ),
                    child: Text(
                      '${entry.key + 1}',
                      style: TextStyle(
                        fontSize: 11,
                        fontWeight: FontWeight.w700,
                        fontFeatures: const [FontFeature.tabularFigures()],
                        color: c,
                      ),
                    ),
                  ),
                );
              },
            ),
        ],
      ),
    );
  }

  Widget _segChip(String label, bool active, AppPalette p, VoidCallback onTap) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
        decoration: BoxDecoration(
          color: active ? p.bar.withValues(alpha: 0.12) : Colors.transparent,
          borderRadius: BorderRadius.circular(999),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 12,
            fontWeight: FontWeight.w600,
            color: active ? p.bar : p.textMuted,
          ),
        ),
      ),
    );
  }

  Widget _buildWrongReviewCard(AppPalette p) {
    return _buildCard(
      p,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _cardHeader('错题 (${wrongQuestions.length})', p),
          ...List.generate(wrongQuestions.length, (i) {
            final q = wrongQuestions[i];
            final expanded = _expandedWrongIdx.contains(i);
            final ansText = q.answerIndices.isNotEmpty
                ? q.answerIndices.map((idx) => String.fromCharCode(65 + idx)).join('')
                : (q.correctAnswers.isNotEmpty ? q.correctAnswers.first : '');
            return InkWell(
              borderRadius: BorderRadius.circular(12),
              onTap: () => setState(() {
                if (expanded) {
                  _expandedWrongIdx.remove(i);
                } else {
                  _expandedWrongIdx.add(i);
                }
              }),
              child: Container(
                padding: const EdgeInsets.symmetric(vertical: 12),
                decoration: BoxDecoration(
                  border: i > 0
                      ? Border(
                          top: BorderSide(
                            color: p.isDark
                                ? Colors.white.withValues(alpha: 0.08)
                                : Colors.black.withValues(alpha: 0.06),
                            width: 0.7,
                          ),
                        )
                      : null,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        PillBadge(text: q.type.label, color: p.danger),
                        const Spacer(),
                        if (ansText.isNotEmpty)
                          Text(
                            ansText,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: TextStyle(
                              fontSize: 11.5,
                              fontWeight: FontWeight.w700,
                              color: p.success,
                            ),
                          ),
                      ],
                    ),
                    const SizedBox(height: 6),
                    Text(
                      ClozeParser.stripCloze(q.stem),
                      style: TextStyle(
                        fontSize: 13.5,
                        fontWeight: FontWeight.w600,
                        height: 1.5,
                        color: p.textPrimary,
                      ),
                    ),
                    if (expanded && q.explanation.trim().isNotEmpty) ...[
                      const SizedBox(height: 8),
                      Text(
                        ClozeParser.stripCloze(q.explanation),
                        style: TextStyle(
                          fontSize: 12,
                          height: 1.55,
                          color: p.textSecondary,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            );
          }),
        ],
      ),
    );
  }

  /// 悬浮玻璃胶囊底栏：参数与 FloatingCapsuleTabBar 完全一致，3 枚按钮等高 52dp
  Widget _buildFloatingCapsuleBar(AppPalette p) {
    final surfaceMode = state.settings.surfaceMode;
    final isLiquid = surfaceMode == 'liquid';
    final isFrosted = surfaceMode == 'frosted';

    final border = isLiquid
        ? (p.isDark
            ? Colors.white.withValues(alpha: 0.34)
            : Colors.white.withValues(alpha: 0.96))
        : isFrosted
            ? (p.isDark
                ? Colors.white.withValues(alpha: 0.22)
                : Colors.white.withValues(alpha: 0.90))
            : p.line;

    final innerRow = Row(
      children: [
        // 1. Export PDF Icon Button (exact 52×52)
        Semantics(
          button: true,
          label: '导出 PDF 报告',
          child: SizedBox(
            width: 52,
            height: 52,
            child: Material(
              color: p.textPrimary.withValues(alpha: 0.07),
              borderRadius: BorderRadius.circular(999),
              child: InkWell(
                borderRadius: BorderRadius.circular(999),
                onTap: _exportPdf,
                child: Icon(
                  Icons.picture_as_pdf_outlined,
                  size: 20,
                  color: p.textPrimary,
                ),
              ),
            ),
          ),
        ),
        const SizedBox(width: 6),

        // 2. Secondary Action Button (exact 52dp tall)
        Expanded(
          flex: 10,
          child: SizedBox(
            height: 52,
            child: Material(
              color: p.textPrimary.withValues(alpha: 0.07),
              borderRadius: BorderRadius.circular(999),
              child: InkWell(
                borderRadius: BorderRadius.circular(999),
                onTap: _openSecondaryAction,
                child: Center(
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 10),
                    child: Text(
                      _secondaryLabel(),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 13.5,
                        fontWeight: FontWeight.w700,
                        color: p.textPrimary,
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
        const SizedBox(width: 6),

        // 3. Primary Action Button (exact 52dp tall)
        Expanded(
          flex: 13,
          child: SizedBox(
            height: 52,
            child: Material(
              color: p.bar,
              borderRadius: BorderRadius.circular(999),
              child: InkWell(
                borderRadius: BorderRadius.circular(999),
                onTap: _primaryAction(),
                child: Center(
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 12),
                    child: Text(
                      _primaryLabel(),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 13.5,
                        fontWeight: FontWeight.w700,
                        fontFeatures: const [FontFeature.tabularFigures()],
                        color: onBarColor(p),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      ],
    );

    if (isLiquid || isFrosted) {
      final glassGradient = isLiquid
          ? LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: p.isDark
                  ? [
                      Colors.white.withValues(alpha: 0.18),
                      p.card.withValues(alpha: 0.30),
                      p.bar.withValues(alpha: 0.20),
                    ]
                  : [
                      Colors.white.withValues(alpha: 0.60),
                      p.card.withValues(alpha: 0.28),
                      p.bar.withValues(alpha: 0.14),
                    ],
            )
          : LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: p.isDark
                  ? [
                      p.card.withValues(alpha: 0.60),
                      p.card.withValues(alpha: 0.48),
                    ]
                  : [
                      Colors.white.withValues(alpha: 0.68),
                      p.card.withValues(alpha: 0.54),
                    ],
            );

      return SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(18, 0, 18, 14),
          child: DecoratedBox(
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(999),
              boxShadow: [
                BoxShadow(
                  color: p.bar.withValues(
                    alpha: isLiquid
                        ? (p.isDark ? 0.30 : 0.16)
                        : (p.isDark ? 0.16 : 0.06),
                  ),
                  blurRadius: isLiquid ? 30 : 20,
                  offset: const Offset(0, 10),
                ),
                BoxShadow(
                  color: Colors.black.withValues(alpha: p.isDark ? 0.36 : 0.10),
                  blurRadius: 16,
                  offset: const Offset(0, 6),
                ),
              ],
            ),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(999),
              child: BackdropFilter(
                filter: ImageFilter.blur(
                  sigmaX: isLiquid ? 32 : 22,
                  sigmaY: isLiquid ? 32 : 22,
                ),
                child: Material(
                  type: MaterialType.transparency,
                  child: Container(
                    height: 64,
                    padding: const EdgeInsets.all(6),
                    decoration: BoxDecoration(
                      gradient: glassGradient,
                      borderRadius: BorderRadius.circular(999),
                      border: Border.all(
                        color: border,
                        width: isLiquid ? 1.45 : 1.15,
                      ),
                    ),
                    child: innerRow,
                  ),
                ),
              ),
            ),
          ),
        ),
      );
    }

    return SafeArea(
      top: false,
      child: Material(
        type: MaterialType.transparency,
        child: Container(
          height: 64,
          margin: const EdgeInsets.fromLTRB(18, 0, 18, 14),
          padding: const EdgeInsets.all(6),
          decoration: BoxDecoration(
            color: glassSurfaceColor(p, state.settings.surfaceMode),
            borderRadius: BorderRadius.circular(999),
            border: Border.all(color: border, width: 0.8),
            boxShadow: [
              BoxShadow(
                color: Colors.black.withValues(alpha: p.isDark ? 0.35 : 0.10),
                blurRadius: 24,
                offset: const Offset(0, 10),
              ),
            ],
          ),
          child: innerRow,
        ),
      ),
    );
  }
}

class _RingPainter extends CustomPainter {
  final double progress;
  final Color trackColor;
  final Color fillColor;

  const _RingPainter({
    required this.progress,
    required this.trackColor,
    required this.fillColor,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    const stroke = 10.0;
    final radius = (math.min(size.width, size.height) - stroke) / 2;
    final rect = Rect.fromCircle(center: center, radius: radius);

    final trackPaint = Paint()
      ..color = trackColor
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..strokeCap = StrokeCap.round;

    final fillPaint = Paint()
      ..color = fillColor
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..strokeCap = StrokeCap.round;

    canvas.drawArc(rect, 0, math.pi * 2, false, trackPaint);
    canvas.drawArc(
      rect,
      -math.pi / 2,
      math.pi * 2 * progress.clamp(0.0, 1.0),
      false,
      fillPaint,
    );
  }

  @override
  bool shouldRepaint(covariant _RingPainter oldDelegate) =>
      oldDelegate.progress != progress ||
      oldDelegate.trackColor != trackColor ||
      oldDelegate.fillColor != fillColor;
}
