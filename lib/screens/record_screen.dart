import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../models/models.dart';
import '../services/pdf_exporter.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';

/// 对应小程序 pages/record/record（练习历史记录详情页）
class RecordScreen extends StatelessWidget {
  final AppState state;
  final PracticeRecord record;
  const RecordScreen({super.key, required this.state, required this.record});

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    final dt = DateFormat('yyyy-MM-dd HH:mm')
        .format(DateTime.fromMillisecondsSinceEpoch(record.finishedAt));

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('记录详情')),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 36),
        children: [
          PageHead(
            palette: p,
            tag: record.mode.label,
            title: record.bankTitle,
            subtitle: '完成时间：$dt',
          ),
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                GlassCard(
                  palette: p,
                  surfaceMode: state.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(16),
                  child: Column(
                    children: [
                      _row('得分', '${record.scorePercent}%', p),
                      const Divider(height: 18),
                      _row('答对 / 总题数', '${record.correct} / ${record.total}', p),
                      const Divider(height: 18),
                      _row('用时', '${record.durationSeconds} 秒', p),
                      const Divider(height: 18),
                      _row('模式', record.mode.label, p),
                    ],
                  ),
                ),
                const SizedBox(height: 14),
                MiniBtn(
                  label: '导出本次学习报告 PDF',
                  palette: p,
                  primary: true,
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
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _row(String k, String v, AppPalette p) => Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Text(k, style: TextStyle(fontSize: 13.5, color: p.textMuted)),
          Text(v,
              style: TextStyle(
                  fontSize: 14.5,
                  fontWeight: FontWeight.w700,
                  color: p.textPrimary)),
        ],
      );
}
