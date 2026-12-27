import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/cloze_parser.dart';
import '../services/pdf_exporter.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import 'quiz_screen.dart';

/// 对应小程序 pages/result/result（独立交卷成绩与逐题解析页）
class ResultScreen extends StatelessWidget {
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
  Widget build(BuildContext context) {
    final p = state.palette;
    final pass = record.accuracy >= 0.6;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('练习结果')),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 36),
        children: [
          PageHead(
            palette: p,
            tag: record.mode.label,
            title: bank.title,
            bottom: Row(
              mainAxisAlignment: MainAxisAlignment.spaceAround,
              children: [
                _stat('${record.scorePercent}%', '正确率',
                    pass ? p.success : p.danger, p),
                _stat('${record.correct}/${record.total}', '答对/总题', p.bar, p),
                _stat('${record.durationSeconds}s', '用时', p.textPrimary, p),
                _stat('${wrongQuestions.length}', '错题', p.warning, p),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    if (wrongQuestions.isNotEmpty) ...[
                      Expanded(
                        child: MiniBtn(
                          label: '重练错题 (${wrongQuestions.length})',
                          palette: p,
                          primary: true,
                          onTap: () => Navigator.pushReplacement(
                            context,
                            MaterialPageRoute(
                              builder: (_) => QuizScreen(
                                state: state,
                                bank: bank,
                                questions: wrongQuestions,
                                mode: StudyMode.wrong,
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(width: 10),
                    ],
                    Expanded(
                      child: MiniBtn(
                        label: '导出报告 PDF',
                        palette: p,
                        primary: wrongQuestions.isEmpty,
                        onTap: () => PdfExporterService.exportWithProgress(
                          context: context,
                          palette: p,
                          title: '导出学习报告 PDF',
                          filename: '${record.bankTitle}_report.pdf',
                          builder: (report) => PdfExporterService.buildReportPdf(
                            record,
                            onProgress: report,
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
                if (wrongQuestions.isNotEmpty) ...[
                  const SizedBox(height: 16),
                  Text('本次错题回顾',
                      style: TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: p.textPrimary)),
                  const SizedBox(height: 8),
                  ...wrongQuestions.map((q) => GlassCard(
                        palette: p,
                        surfaceMode: state.settings.surfaceMode,
                        margin: const EdgeInsets.only(bottom: 10),
                        borderRadius: BorderRadius.circular(14),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            PillBadge(text: q.type.label, color: p.danger),
                            const SizedBox(height: 6),
                            Text(
                              ClozeParser.stripCloze(q.stem),
                              style: TextStyle(
                                  fontWeight: FontWeight.w600,
                                  color: p.textPrimary),
                            ),
                            if (q.explanation.isNotEmpty) ...[
                              const SizedBox(height: 6),
                              Text(
                                '解析：${ClozeParser.stripCloze(q.explanation)}',
                                style: TextStyle(
                                    fontSize: 12.5, color: p.textSecondary),
                              ),
                            ],
                          ],
                        ),
                      )),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _stat(String val, String label, Color c, AppPalette p) => Column(
        children: [
          Text(val,
              style: TextStyle(fontSize: 19, fontWeight: FontWeight.w800, color: c)),
          const SizedBox(height: 2),
          Text(label, style: TextStyle(fontSize: 11, color: p.textMuted)),
        ],
      );
}
