import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:pdf/pdf.dart';
import 'package:pdf/widgets.dart' as pw;
import 'package:printing/printing.dart';
import 'package:share_plus/share_plus.dart';
import '../models/models.dart';
import '../theme/app_theme.dart';
import '../widgets/markdown_math_view.dart';
import 'cloze_parser.dart';

typedef PdfProgressCallback = void Function(double progress, String status);

/// PDF 导出服务：
/// 优先使用 Printing.convertHtml（调用 Android 系统 Chromium WebView 打印引擎，
/// 离线 100% 正常渲染中文、Unicode 数学公式、内嵌图片与样式，彻底消除方框乱码），
/// 并提供统一的悬浮进度弹窗。
class PdfExporterService {
  static const _esc = HtmlEscape();
  static const MethodChannel _nativePdfChannel =
      MethodChannel('com.xiaoxintiku.flutter/native_pdf');

  static String _formatPlainText(String raw) {
    if (raw.isEmpty) return '';
    String text = raw;
    if (text.contains('{{')) {
      text = ClozeParser.stripCloze(text);
    }
    if (text.contains('\$') || text.contains('\\')) {
      text = MarkdownMathView.formatInlineMath(text);
    }
    return text;
  }

  static Map<String, dynamic> _buildPaperPayload(
    QuestionBank bank, {
    required bool includeAnswers,
  }) {
    final orderedTypes = <QuestionType>[
      QuestionType.singleChoice,
      QuestionType.multipleChoice,
      QuestionType.fillInTheBlank,
      QuestionType.shortAnswer,
    ];
    final grouped = <QuestionType, List<Question>>{};
    for (final q in bank.questions) {
      (grouped[q.type] ??= []).add(q);
    }
    final presentTypes =
        orderedTypes.where((t) => (grouped[t]?.isNotEmpty ?? false)).toList();
    final shouldGroup = presentTypes.length > 1;
    const cnNums = ['一', '二', '三', '四'];

    Map<String, dynamic> encodeQuestion(Question q, int number) {
      final ans = q.answerIndices.isNotEmpty
          ? q.answerIndices.map((idx) => String.fromCharCode(65 + idx)).join(', ')
          : q.correctAnswers.join(' / ');
      final opts = <String>[];
      for (int j = 0; j < q.options.length; j++) {
        opts.add('${String.fromCharCode(65 + j)}. ${_formatPlainText(q.options[j])}');
      }
      return {
        'stem': '$number. [${q.type.label}] ${_formatPlainText(q.stem)}',
        'options': opts,
        'images': q.images.where((s) => s.trim().startsWith('data:image/')).toList(),
        'answer': _formatPlainText(ans),
        'explanation': includeAnswers ? _formatPlainText(q.explanation.trim()) : '',
      };
    }

    int globalNo = 1;
    final sections = <Map<String, dynamic>>[];
    if (shouldGroup) {
      for (int tIdx = 0; tIdx < presentTypes.length; tIdx++) {
        final t = presentTypes[tIdx];
        final list = grouped[t]!;
        sections.add({
          'title': '${cnNums[tIdx]}、${t.label}（共 ${list.length} 题）',
          'questions': [for (final q in list) encodeQuestion(q, globalNo++)],
        });
      }
    } else {
      sections.add({
        'title': '',
        'questions': [for (final q in bank.questions) encodeQuestion(q, globalNo++)],
      });
    }

    return {
      'title': bank.title,
      'totalCount': bank.questions.length,
      'includeAnswers': includeAnswers,
      'sections': sections,
    };
  }

  static String _escapeAndFormat(String raw) {
    if (raw.isEmpty) return '';
    String text = raw;
    if (text.contains('{{')) {
      text = ClozeParser.stripCloze(text);
    }
    if (text.contains('\$') || text.contains('\\')) {
      text = MarkdownMathView.formatInlineMath(text);
    }
    // 快路径：纯文本直接返回，减少 HtmlEscape 与字符串分配
    if (!text.contains('&') &&
        !text.contains('<') &&
        !text.contains('>') &&
        !text.contains('"') &&
        !text.contains('\n')) {
      return text;
    }
    final escaped = _esc.convert(text);
    return escaped.contains('\n') ? escaped.replaceAll('\n', '<br/>') : escaped;
  }

  /// 清理文件名中的非法字符，防止 Android 分享/写入失败
  static String sanitizeFilename(String raw, {String suffix = '.pdf'}) {
    final cleaned = raw
        .replaceAll(RegExp(r'[\\/:*?"<>|\r\n]+'), '_')
        .replaceAll(RegExp(r'\s+'), '_')
        .trim();
    final base = cleaned.isEmpty ? 'xiaoxintiku_export' : cleaned;
    return base.endsWith(suffix) ? base : '$base$suffix';
  }

  static String _safeImgHtml(List<String> images) {
    final buf = StringBuffer();
    for (final raw in images) {
      final src = raw.trim();
      if (src.startsWith('data:image/') ||
          src.startsWith('http://') ||
          src.startsWith('https://')) {
        buf.writeln(
          '<div class="q-img-wrap"><img class="q-img" loading="eager" decoding="sync" src="${_esc.convert(src)}" /></div>',
        );
      }
    }
    return buf.toString();
  }

  static String _buildPaperHtml(QuestionBank bank, {required bool includeAnswers}) {
    final buf = StringBuffer();
    buf.writeln('''<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<style>
  @page {
    size: A4;
    margin: 16mm 14mm 18mm 14mm;
    @bottom-center {
      content: "第 " counter(page) " / " counter(pages) " 页";
      font-size: 9pt;
      color: #6b7280;
    }
  }
  body {
    font-family: "Noto Sans SC", sans-serif;
    color: #111827;
    font-size: 10.5pt;
    line-height: 1.5;
    margin: 0;
  }
  .header {
    border-bottom: 1.5px solid #1f2937;
    padding-bottom: 6px;
    margin-bottom: 10px;
  }
  .title { font-size: 17pt; font-weight: 700; margin: 0 0 4px 0; text-align: center; }
  .meta { font-size: 9.5pt; color: #4b5563; text-align: center; }
  .exam-bar {
    margin-top: 6px;
    padding: 5px 8px;
    background: #f8fafc;
    border: 1px solid #cbd5e1;
    font-size: 9.5pt;
    color: #334155;
    text-align: center;
  }
  .exam-bar span { margin: 0 10px; }
  .section-head {
    margin: 12px 0 6px 0;
    padding: 4px 8px;
    background: #eef2ff;
    border-left: 3px solid #3730a3;
    font-size: 11pt;
    font-weight: 700;
    color: #1e1b4b;
    page-break-after: avoid;
  }
  .q { margin-bottom: 10px; page-break-inside: avoid; contain: layout style; }
  .stem { font-weight: 600; margin-bottom: 3px; }
  .q-img-wrap { margin: 4px 0; }
  .q-img { max-width: 90%; max-height: 220px; border: 1px solid #e5e7eb; }
  .opt { padding-left: 16px; margin: 2px 0; font-size: 10pt; color: #1f2937; }
  .ans-box {
    margin-top: 4px;
    padding: 5px 8px;
    background: #ecfdf5;
    border-left: 3px solid #10b981;
    font-size: 9.5pt;
    color: #065f46;
  }
  .exp { margin-top: 3px; color: #374151; }
</style>
</head>
<body>
<div class="header">
  <div class="title">${_esc.convert(bank.title)}</div>
  <div class="meta">共 ${bank.questions.length} 题 · 小新题库导出${includeAnswers ? '（含答案与解析）' : '（空白试卷）'}</div>
  <div class="exam-bar">
    <span>姓名：____________</span>
    <span>班级：____________</span>
    <span>学号：____________</span>
    <span>得分：________</span>
  </div>
</div>
''');

    final orderedTypes = <QuestionType>[
      QuestionType.singleChoice,
      QuestionType.multipleChoice,
      QuestionType.fillInTheBlank,
      QuestionType.shortAnswer,
    ];
    final grouped = <QuestionType, List<Question>>{};
    for (final q in bank.questions) {
      (grouped[q.type] ??= []).add(q);
    }
    final presentTypes =
        orderedTypes.where((t) => (grouped[t]?.isNotEmpty ?? false)).toList();
    final shouldGroup = presentTypes.length > 1;
    const cnNums = ['一', '二', '三', '四'];

    int globalNo = 1;
    if (shouldGroup) {
      for (int tIdx = 0; tIdx < presentTypes.length; tIdx++) {
        final t = presentTypes[tIdx];
        final list = grouped[t]!;
        buf.writeln(
          '<div class="section-head">${cnNums[tIdx]}、${_esc.convert(t.label)}（共 ${list.length} 题）</div>',
        );
        for (final q in list) {
          _writeQuestionHtml(buf, q, globalNo++, includeAnswers: includeAnswers);
        }
      }
    } else {
      for (final q in bank.questions) {
        _writeQuestionHtml(buf, q, globalNo++, includeAnswers: includeAnswers);
      }
    }
    buf.writeln('</body></html>');
    return buf.toString();
  }

  static void _writeQuestionHtml(
    StringBuffer buf,
    Question q,
    int number, {
    required bool includeAnswers,
  }) {
    buf.writeln('<div class="q">');
    buf.writeln(
      '<div class="stem">$number. [${_esc.convert(q.type.label)}] ${_escapeAndFormat(q.stem)}</div>',
    );
    if (q.images.isNotEmpty) {
      buf.write(_safeImgHtml(q.images));
    }
    for (int j = 0; j < q.options.length; j++) {
      final letter = String.fromCharCode(65 + j);
      buf.writeln('<div class="opt">$letter. ${_escapeAndFormat(q.options[j])}</div>');
    }
    if (includeAnswers) {
      final ans = q.answerIndices.isNotEmpty
          ? q.answerIndices.map((idx) => String.fromCharCode(65 + idx)).join(', ')
          : q.correctAnswers.join(' / ');
      buf.writeln('<div class="ans-box">');
      buf.writeln('<div><strong>答案：</strong>${_escapeAndFormat(ans)}</div>');
      if (q.explanation.trim().isNotEmpty) {
        buf.writeln(
          '<div class="exp"><strong>解析：</strong>${_escapeAndFormat(q.explanation)}</div>',
        );
      }
      buf.writeln('</div>');
    }
    buf.writeln('</div>');
  }

  static String _buildReportHtml(PracticeRecord record) {
    return '''<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<style>
  @page {
    size: A4;
    margin: 18mm 16mm;
    @bottom-center {
      content: "第 " counter(page) " / " counter(pages) " 页";
      font-size: 9pt;
      color: #6b7280;
    }
  }
  body {
    font-family: -apple-system, "Noto Sans SC", "MiSans", "HarmonyOS Sans SC", "PingFang SC", sans-serif;
    color: #111827;
    font-size: 11.5pt;
    line-height: 1.65;
  }
  .header { border-bottom: 2px solid #1e3a8a; padding-bottom: 10px; margin-bottom: 18px; }
  .title { font-size: 20pt; font-weight: 700; color: #1e3a8a; margin: 0; }
  .card {
    background: #f8fafc;
    border: 1px solid #e2e8f0;
    border-radius: 10px;
    padding: 16px 20px;
  }
  .score { font-size: 28pt; font-weight: 800; color: #1d4ed8; margin: 8px 0 12px 0; }
  .row { padding: 6px 0; border-bottom: 1px dashed #cbd5e1; }
  .row:last-child { border-bottom: none; }
</style>
</head>
<body>
  <div class="header">
    <div class="title">小新题库 · 学习评测报告</div>
  </div>
  <div class="card">
    <div class="score">${record.scorePercent}%</div>
    <div class="row"><strong>题库名称：</strong>${_esc.convert(record.bankTitle)}</div>
    <div class="row"><strong>练习模式：</strong>${_esc.convert(record.mode.label)}</div>
    <div class="row"><strong>答对 / 总题数：</strong>${record.correct} / ${record.total}</div>
    <div class="row"><strong>用时：</strong>${record.durationSeconds} 秒</div>
  </div>
</body>
</html>''';
  }

  static Future<Uint8List> _convertHtmlToPdfSafe(String html) async {
    return Printing.convertHtml(
      html: html,
      format: PdfPageFormat.a4,
    );
  }

  static Future<Uint8List> buildQuestionPaperPdf(
    QuestionBank bank, {
    bool includeAnswers = false,
    PdfProgressCallback? onProgress,
  }) async {
    onProgress?.call(0.18, '正在准备 ${bank.questions.length} 道题目…');
    // 优先走 Android 原生 PdfDocument + StaticLayout 矢量渲染（免 WebView 冷启动，极速出图）
    if (Platform.isAndroid) {
      try {
        final payload = await compute(
          _buildPaperPayloadIsolate,
          _PaperHtmlArgs(bank, includeAnswers),
        );
        onProgress?.call(0.55, '正在原生矢量引擎极速渲染…');
        final bytes = await _nativePdfChannel.invokeMethod<Uint8List>(
          'renderPaperPdf',
          payload,
        );
        if (bytes != null && bytes.isNotEmpty) {
          onProgress?.call(0.92, 'PDF 生成完成，准备分享…');
          return bytes;
        }
      } catch (_) {
        // 原生引擎异常时自动回退至 WebView HTML 打印引擎
      }
    }
    final html = await compute(
      _buildPaperHtmlIsolate,
      _PaperHtmlArgs(bank, includeAnswers),
    );
    onProgress?.call(0.55, '正在兼容渲染中文、图片与公式…');
    try {
      final bytes = await _convertHtmlToPdfSafe(html);
      onProgress?.call(0.88, 'PDF 生成完成，准备分享…');
      return bytes;
    } catch (_) {
      onProgress?.call(0.65, '正在使用兼容模式生成…');
      final doc = pw.Document();
      doc.addPage(
        pw.MultiPage(
          pageFormat: PdfPageFormat.a4,
          build: (ctx) => [
            pw.Header(level: 0, child: pw.Text(bank.title)),
            ...List.generate(bank.questions.length, (i) {
              final q = bank.questions[i];
              return pw.Padding(
                padding: const pw.EdgeInsets.only(bottom: 8),
                child: pw.Text(
                  '${i + 1}. [${q.type.label}] ${ClozeParser.stripCloze(q.stem)}',
                ),
              );
            }),
          ],
        ),
      );
      return doc.save();
    }
  }

  static Future<Uint8List> buildReportPdf(
    PracticeRecord record, {
    PdfProgressCallback? onProgress,
  }) async {
    onProgress?.call(0.22, '正在整理本次练习数据…');
    if (Platform.isAndroid) {
      try {
        onProgress?.call(0.6, '正在原生引擎极速生成报告…');
        final bytes = await _nativePdfChannel.invokeMethod<Uint8List>(
          'renderReportPdf',
          {
            'bankTitle': record.bankTitle,
            'modeLabel': record.mode.label,
            'scorePercent': record.scorePercent,
            'correct': record.correct,
            'total': record.total,
            'durationSeconds': record.durationSeconds,
          },
        );
        if (bytes != null && bytes.isNotEmpty) {
          onProgress?.call(0.92, '报告生成完成，准备分享…');
          return bytes;
        }
      } catch (_) {
        // 回退至 WebView HTML 打印引擎
      }
    }
    final html = await compute(_buildReportHtmlIsolate, record);
    onProgress?.call(0.6, '正在渲染报告页面…');
    try {
      final bytes = await _convertHtmlToPdfSafe(html);
      onProgress?.call(0.9, '报告生成完成，准备分享…');
      return bytes;
    } catch (_) {
      final doc = pw.Document();
      doc.addPage(
        pw.Page(
          pageFormat: PdfPageFormat.a4,
          build: (ctx) => pw.Column(
            crossAxisAlignment: pw.CrossAxisAlignment.start,
            children: [
              pw.Text('Xiaoxintiku Report: ${record.scorePercent}%'),
              pw.Text('Correct: ${record.correct} / ${record.total}'),
              pw.Text('Time: ${record.durationSeconds}s'),
            ],
          ),
        ),
      );
      return doc.save();
    }
  }

  static Future<void> sharePdf(Uint8List bytes, String filename) async {
    final safeName = sanitizeFilename(filename);
    try {
      await Printing.sharePdf(bytes: bytes, filename: safeName);
      return;
    } catch (_) {
      final dir = await getTemporaryDirectory();
      final outFile = File(p.join(dir.path, safeName));
      await outFile.writeAsBytes(bytes, flush: true);
      await Share.shareXFiles(
        [XFile(outFile.path, mimeType: 'application/pdf', name: safeName)],
        text: safeName,
      );
    }
  }

  /// 带悬浮毛玻璃进度窗的统一 PDF 导出入口
  static Future<void> exportWithProgress({
    required BuildContext context,
    required AppPalette palette,
    required String title,
    required String filename,
    required Future<Uint8List> Function(PdfProgressCallback report) builder,
  }) async {
    final progress = ValueNotifier<(double, String)>((0.08, '正在准备导出…'));
    bool dialogOpen = true;

    showDialog<void>(
      context: context,
      barrierDismissible: false,
      barrierColor: Colors.black.withValues(alpha: 0.35),
      builder: (ctx) => PopScope(
        canPop: false,
        child: Center(
          child: Material(
            color: Colors.transparent,
            child: Container(
              width: 280,
              padding: const EdgeInsets.fromLTRB(22, 20, 22, 20),
              decoration: BoxDecoration(
                color: palette.card,
                borderRadius: BorderRadius.circular(22),
                border: Border.all(color: palette.line),
                boxShadow: [
                  BoxShadow(
                    color: Colors.black.withValues(alpha: 0.16),
                    blurRadius: 24,
                    offset: const Offset(0, 10),
                  ),
                ],
              ),
              child: ValueListenableBuilder<(double, String)>(
                valueListenable: progress,
                builder: (_, val, __) {
                  final ratio = val.$1.clamp(0.0, 1.0);
                  final pct = (ratio * 100).round();
                  return Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Row(
                        children: [
                          Icon(Icons.picture_as_pdf_rounded,
                              size: 20, color: palette.bar),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text(
                              title,
                              style: TextStyle(
                                fontSize: 15,
                                fontWeight: FontWeight.w700,
                                color: palette.textPrimary,
                              ),
                            ),
                          ),
                          Text(
                            '$pct%',
                            style: TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w800,
                              color: palette.bar,
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 14),
                      ClipRRect(
                        borderRadius: BorderRadius.circular(999),
                        child: LinearProgressIndicator(
                          value: ratio,
                          minHeight: 8,
                          color: palette.bar,
                          backgroundColor: palette.line.withValues(alpha: 0.5),
                        ),
                      ),
                      const SizedBox(height: 10),
                      Text(
                        val.$2,
                        style: TextStyle(
                          fontSize: 12.5,
                          color: palette.textSecondary,
                        ),
                      ),
                    ],
                  );
                },
              ),
            ),
          ),
        ),
      ),
    ).whenComplete(() => dialogOpen = false);

    try {
      final bytes = await builder((r, msg) {
        progress.value = (r, msg);
      });
      progress.value = (1.0, '正在打开分享…');
      if (dialogOpen && context.mounted) {
        Navigator.of(context, rootNavigator: true).pop();
        dialogOpen = false;
      }
      await sharePdf(bytes, sanitizeFilename(filename));
    } catch (e) {
      if (dialogOpen && context.mounted) {
        Navigator.of(context, rootNavigator: true).pop();
        dialogOpen = false;
      }
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('导出 PDF 失败：$e')),
        );
      }
    } finally {
      progress.dispose();
    }
  }
}

class _PaperHtmlArgs {
  final QuestionBank bank;
  final bool includeAnswers;
  const _PaperHtmlArgs(this.bank, this.includeAnswers);
}

Map<String, dynamic> _buildPaperPayloadIsolate(_PaperHtmlArgs args) =>
    PdfExporterService._buildPaperPayload(args.bank, includeAnswers: args.includeAnswers);

String _buildPaperHtmlIsolate(_PaperHtmlArgs args) =>
    PdfExporterService._buildPaperHtml(args.bank, includeAnswers: args.includeAnswers);

String _buildReportHtmlIsolate(PracticeRecord record) =>
    PdfExporterService._buildReportHtml(record);
