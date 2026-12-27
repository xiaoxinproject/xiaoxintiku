import '../models/models.dart';

/// 批量文本制题解析器（对应小程序 utils/batch-parse.js）
/// 支持格式示例：
/// ```
/// 1. 下列哪个是 FSRS 默认保留率？
/// A. 0.75
/// B. 0.85
/// C. 0.90
/// D. 0.95
/// 答案：C
/// 解析：平衡记忆效果与复习频率。
/// ```
class BatchParseService {
  static List<Question> parse(String rawText) {
    final blocks = rawText
        .replaceAll('\r\n', '\n')
        .split(RegExp(r'\n\s*\n+'))
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .toList();

    final out = <Question>[];
    final now = DateTime.now().millisecondsSinceEpoch;

    for (int bi = 0; bi < blocks.length; bi++) {
      final lines = blocks[bi]
          .split('\n')
          .map((e) => e.trim())
          .where((e) => e.isNotEmpty)
          .toList();
      if (lines.isEmpty) continue;

      final stemLines = <String>[];
      final options = <String>[];
      String answerRaw = '';
      String explanation = '';
      String chapter = '';

      for (final line in lines) {
        final optM = RegExp(r'^([A-Ha-h])[.、．:：\s]\s*(.+)$').firstMatch(line);
        final ansM = RegExp(r'^(?:答案|参考答案|正确答案)\s*[:：]\s*(.+)$').firstMatch(line);
        final expM = RegExp(r'^(?:解析|答案解析|说明)\s*[:：]\s*(.+)$').firstMatch(line);
        final chM = RegExp(r'^(?:章节|分类)\s*[:：]\s*(.+)$').firstMatch(line);

        if (ansM != null) {
          answerRaw = ansM.group(1)!.trim();
        } else if (expM != null) {
          explanation = expM.group(1)!.trim();
        } else if (chM != null) {
          chapter = chM.group(1)!.trim();
        } else if (optM != null && answerRaw.isEmpty && explanation.isEmpty) {
          options.add(optM.group(2)!.trim());
        } else if (options.isEmpty && answerRaw.isEmpty && explanation.isEmpty) {
          stemLines.add(line.replaceFirst(RegExp(r'^\d+[.、．\s]+'), ''));
        }
      }

      final stem = stemLines.join(' ').trim();
      if (stem.isEmpty) continue;

      QuestionType type;
      List<int> answerIndices = [];
      List<String> correctAnswers = [];

      if (options.isNotEmpty) {
        final letters = RegExp(r'[A-Ha-h]')
            .allMatches(answerRaw.toUpperCase())
            .map((m) => m.group(0)!.codeUnitAt(0) - 65)
            .where((i) => i >= 0 && i < options.length)
            .toSet()
            .toList()
          ..sort();
        answerIndices = letters;
        type = letters.length > 1
            ? QuestionType.multipleChoice
            : QuestionType.singleChoice;
      } else if (stem.contains('___') || stem.contains('（）') || stem.contains('()')) {
        type = QuestionType.fillInTheBlank;
        if (answerRaw.isNotEmpty) {
          correctAnswers = answerRaw
              .split(RegExp(r'[/；;|]'))
              .map((e) => e.trim())
              .where((e) => e.isNotEmpty)
              .toList();
        }
      } else {
        type = QuestionType.shortAnswer;
        if (answerRaw.isNotEmpty) correctAnswers = [answerRaw];
      }

      out.add(Question(
        id: 'q_bp_${now}_$bi',
        type: type,
        stem: stem,
        options: options,
        answerIndices: answerIndices,
        correctAnswers: correctAnswers,
        explanation: explanation,
        chapter: chapter,
      ));
    }
    return out;
  }
}
