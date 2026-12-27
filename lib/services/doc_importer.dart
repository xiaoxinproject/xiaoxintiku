import 'dart:convert';
import 'dart:typed_data';
import 'package:archive/archive.dart';
import 'package:xml/xml.dart';

class ImportedDocument {
  final String title;
  final String text;
  final String ext;
  final bool needsOcrFallback;
  final String? note;

  const ImportedDocument({
    required this.title,
    required this.text,
    required this.ext,
    this.needsOcrFallback = false,
    this.note,
  });
}

/// 文档导入解析器（纯 Dart 支持 .docx、.txt/.md，并为 .pdf 提供文字层检测与 OCR 回退指引）
class DocImporterService {
  static Future<ImportedDocument> extractFromBytes({
    required String filename,
    required Uint8List bytes,
  }) async {
    final lower = filename.toLowerCase();
    final title = filename.replaceAll(RegExp(r'\.[^.]+$'), '');

    if (lower.endsWith('.docx')) {
      final text = extractDocxText(bytes);
      return ImportedDocument(title: title, text: text, ext: 'docx');
    }

    if (lower.endsWith('.txt') || lower.endsWith('.md')) {
      final text = utf8.decode(bytes, allowMalformed: true);
      return ImportedDocument(title: title, text: text, ext: lower.endsWith('.md') ? 'md' : 'txt');
    }

    if (lower.endsWith('.pdf')) {
      // 提取 ASCII/UTF-8 可见文字流（复杂字体或扫描版提示走本地 OCR）
      final extracted = _extractBasicPdfText(bytes);
      if (extracted.trim().length < 40) {
        return ImportedDocument(
          title: title,
          text: '',
          ext: 'pdf',
          needsOcrFallback: true,
          note: '该 PDF 可能是扫描版或使用了压缩中文字体，请使用「拍照 / 相册 OCR」导入页面截图后识别。',
        );
      }
      return ImportedDocument(title: title, text: extracted, ext: 'pdf');
    }

    throw UnsupportedError('暂不支持的文件格式：$filename');
  }

  /// 纯 Dart 解压 .docx 中的 word/document.xml 并提取段落与表格文字
  static String extractDocxText(Uint8List bytes) {
    final archive = ZipDecoder().decodeBytes(bytes);
    final docFile = archive.files.firstWhere(
      (f) => f.name == 'word/document.xml',
      orElse: () => throw const FormatException('不是有效的 .docx 文件（缺少 word/document.xml）'),
    );
    final xmlText = utf8.decode(docFile.content as List<int>, allowMalformed: true);
    final doc = XmlDocument.parse(xmlText);
    final buf = StringBuffer();
    for (final p in doc.findAllElements('w:p')) {
      final line = p.findAllElements('w:t').map((e) => e.innerText).join();
      if (line.trim().isNotEmpty) {
        buf.writeln(line.trim());
      }
    }
    return buf.toString().trim();
  }

  static String _extractBasicPdfText(Uint8List bytes) {
    final raw = latin1.decode(bytes, allowInvalid: true);
    final buf = StringBuffer();
    final paren = RegExp(r'\(([^()\\]{2,200})\)\s*Tj');
    for (final m in paren.allMatches(raw)) {
      buf.write(m.group(1));
      buf.write(' ');
    }
    return buf.toString().trim();
  }
}
