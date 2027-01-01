import 'package:flutter/material.dart';
import '../theme/app_theme.dart';
import '../models/models.dart';
import '../services/error_diagnosis_service.dart';
import '../services/hesitation_service.dart';
import '../state/app_state.dart';
import '../widgets/mini_components.dart';
import 'quiz_screen.dart';

/// 错题根因图谱与薄弱知识点诊断页面
class ErrorDiagnosisScreen extends StatefulWidget {
  final AppState state;
  const ErrorDiagnosisScreen({super.key, required this.state});

  @override
  State<ErrorDiagnosisScreen> createState() => _ErrorDiagnosisScreenState();
}

class _ErrorDiagnosisScreenState extends State<ErrorDiagnosisScreen> {
  Map<String, ErrorRootCause> _overrides = {};
  Map<String, HesitationRecord> _hesitations = {};
  bool _loading = true;

  AppState get state => widget.state;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final ov = await ErrorDiagnosisService.loadOverrides();
    final hs = await HesitationService.loadAll();
    if (!mounted) return;
    setState(() {
      _overrides = ov;
      _hesitations = hs;
      _loading = false;
    });
  }

  void _startWeakDrill(DiagnosisReport report) {
    final targetIds = report.entries.take(15).map((e) => e.questionId).toSet();
    final questions = <Question>[];
    for (final b in state.banks) {
      for (final q in b.questions) {
        if (targetIds.contains(q.id)) {
          questions.add(q);
        }
      }
    }
    if (questions.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('当前没有可特训的未掌握错题')),
      );
      return;
    }
    final tempBank = QuestionBank(
      id: 'diag_drill',
      title: '薄弱错因特训',
      createdAt: DateTime.now().millisecondsSinceEpoch,
      updatedAt: DateTime.now().millisecondsSinceEpoch,
      questions: questions,
    );
    Navigator.push(
      context,
      MaterialPageRoute(
        builder: (_) => QuizScreen(
          state: state,
          bank: tempBank,
          questions: questions,
          mode: StudyMode.drill,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    final report = ErrorDiagnosisService.buildReport(
      banks: state.banks,
      wrongItems: state.wrongItems,
      overrides: _overrides,
    );
    final lowConfCount =
        _hesitations.values.where((r) => r.lowConfidence).length;

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('错题根因图谱')),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: _loading
          ? const Center(child: CircularProgressIndicator())
          : SafeArea(
              top: false,
              child: ListView(
              padding: const EdgeInsets.only(bottom: 48),
              children: [
                PageHead(
                  palette: p,
                  tag: '智能诊断',
                  title: '薄弱知识点热力图',
                ),
                Center(
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 760),
                    child: Padding(
                      padding: const EdgeInsets.all(16),
                      child: Column(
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
                                Row(
                                  children: [
                                    Text(
                                      '根因分布（${report.entries.length} 题）',
                                      style: TextStyle(
                                        fontSize: 15.5,
                                        fontWeight: FontWeight.w700,
                                        fontFeatures: const [FontFeature.tabularFigures()],
                                        color: p.textPrimary,
                                      ),
                                    ),
                                    const Spacer(),
                                    if (lowConfCount > 0)
                                      Semantics(
                                        label: '低信心但已答对 $lowConfCount 题',
                                        child: PillBadge(
                                          text: '低信心已对 $lowConfCount',
                                          color: p.warning,
                                        ),
                                      ),
                                  ],
                                ),
                                const SizedBox(height: 12),
                                Wrap(
                                  spacing: 8,
                                  runSpacing: 8,
                                  children: ErrorRootCause.values.map((c) {
                                    final cnt = report.causeCounts[c] ?? 0;
                                    return Container(
                                      padding: const EdgeInsets.symmetric(
                                          horizontal: 12, vertical: 8),
                                      decoration: BoxDecoration(
                                        color: p.bg,
                                        borderRadius: BorderRadius.circular(12),
                                      ),
                                      child: Text(
                                        '${c.label}：$cnt 题',
                                        style: TextStyle(
                                          fontSize: 12.5,
                                          fontWeight: FontWeight.w600,
                                          fontFeatures: const [FontFeature.tabularFigures()],
                                          color: p.textPrimary,
                                        ),
                                      ),
                                    );
                                  }).toList(),
                                ),
                                const SizedBox(height: 14),
                                SizedBox(
                                  width: double.infinity,
                                  child: FilledButton.icon(
                                    onPressed: report.entries.isEmpty
                                        ? null
                                        : () => _startWeakDrill(report),
                                    icon: const Icon(Icons.bolt_rounded),
                                    label: const Text('一键生成薄弱错因特训（最多 15 题）'),
                                  ),
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(height: 14),
                          if (report.weakChapters.isNotEmpty)
                            GlassCard(
                              palette: p,
                              surfaceMode: state.settings.surfaceMode,
                              borderRadius: BorderRadius.circular(20),
                              padding: const EdgeInsets.all(16),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    '章节 × 错因热力图',
                                    style: TextStyle(
                                      fontSize: 15,
                                      fontWeight: FontWeight.w700,
                                      color: p.textPrimary,
                                    ),
                                  ),
                                  const SizedBox(height: 10),
                                  ...report.weakChapters.take(12).map((ch) {
                                    final row = report.chapterMatrix[ch]!;
                                    return Padding(
                                      padding: const EdgeInsets.only(bottom: 10),
                                      child: Column(
                                        crossAxisAlignment: CrossAxisAlignment.start,
                                        children: [
                                          Text(
                                            ch,
                                            maxLines: 1,
                                            overflow: TextOverflow.ellipsis,
                                            style: TextStyle(
                                              fontSize: 13,
                                              fontWeight: FontWeight.w600,
                                              color: p.textPrimary,
                                            ),
                                          ),
                                          const SizedBox(height: 5),
                                          Row(
                                            children: ErrorRootCause.values.map((c) {
                                              final v = row[c] ?? 0;
                                              final alpha = v == 0
                                                  ? 0.06
                                                  : (0.20 + v * 0.16).clamp(0.20, 0.85);
                                              final highCellFg = p.danger.computeLuminance() > 0.5
                                                  ? const Color(0xFF0F172A)
                                                  : Colors.white;
                                              return Expanded(
                                                child: Semantics(
                                                  label: '$ch，${c.label}错题 $v 题',
                                                  child: Container(
                                                    margin: const EdgeInsets.only(right: 4),
                                                    padding: const EdgeInsets.symmetric(
                                                        vertical: 6),
                                                    decoration: BoxDecoration(
                                                      color: p.danger
                                                          .withValues(alpha: alpha),
                                                      borderRadius:
                                                          BorderRadius.circular(8),
                                                    ),
                                                    alignment: Alignment.center,
                                                    child: Text(
                                                      '${c.label.substring(0, 2)} $v',
                                                      style: TextStyle(
                                                        fontSize: 11,
                                                        fontWeight: FontWeight.w600,
                                                        fontFeatures: const [FontFeature.tabularFigures()],
                                                        color: v >= 3
                                                            ? highCellFg
                                                            : p.textPrimary,
                                                      ),
                                                    ),
                                                  ),
                                                ),
                                              );
                                            }).toList(),
                                          ),
                                        ],
                                      ),
                                    );
                                  }),
                                ],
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
      ),
    );
  }
}
