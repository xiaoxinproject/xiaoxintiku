/// 背诵挖空遮罩解析器（兼容小程序 2.1.1beta `{{c1::答案}}` 与 `{{c1::答案::提示}}`）
class ClozeSegment {
  final bool isCloze;
  final String text; // 普通文本 或 挖空答案
  final String? hint; // 提示
  final int index; // c1 -> 1
  final int start; // 原文起始下标
  final int end; // 原文结束下标

  const ClozeSegment({
    required this.isCloze,
    required this.text,
    this.hint,
    this.index = 0,
    required this.start,
    required this.end,
  });
}

class ClozeParser {
  static final RegExp _pattern = RegExp(r'\{\{c(\d+)::([^}:]+?)(?:::([^}]+?))?\}\}');

  static bool hasCloze(String input) => _pattern.hasMatch(input);

  static List<ClozeSegment> parse(String input) {
    final segments = <ClozeSegment>[];
    int cursor = 0;
    for (final m in _pattern.allMatches(input)) {
      if (m.start > cursor) {
        segments.add(ClozeSegment(
          isCloze: false,
          text: input.substring(cursor, m.start),
          start: cursor,
          end: m.start,
        ));
      }
      segments.add(ClozeSegment(
        isCloze: true,
        index: int.tryParse(m.group(1) ?? '1') ?? 1,
        text: m.group(2) ?? '',
        hint: m.group(3),
        start: m.start,
        end: m.end,
      ));
      cursor = m.end;
    }
    if (cursor < input.length) {
      segments.add(ClozeSegment(
        isCloze: false,
        text: input.substring(cursor),
        start: cursor,
        end: input.length,
      ));
    }
    return segments;
  }

  /// 剥离所有挖空标记，返回纯文本
  static String stripCloze(String input) {
    return input.replaceAllMapped(_pattern, (m) => m.group(2) ?? '');
  }

  /// 智能自动挖空：优先挖取 `keywords` 中的术语或书名号/引号内关键词
  static String autoMaskText(String input, {List<String> keywords = const []}) {
    String out = input;
    int nextId = 1;
    for (final m in _pattern.allMatches(out)) {
      final n = int.tryParse(m.group(1) ?? '1') ?? 1;
      if (n >= nextId) nextId = n + 1;
    }
    final cleanKeywords = keywords
        .map((e) => e.trim())
        .where((e) => e.length >= 2 && !e.contains('{') && !e.contains('}'))
        .toSet()
        .toList()
      ..sort((a, b) => b.length.compareTo(a.length));

    for (final kw in cleanKeywords) {
      if (!out.contains(kw)) continue;
      // 避免重复包裹已有挖空内的词
      final idx = out.indexOf(kw);
      if (idx < 0) continue;
      final before = out.substring(0, idx);
      final openCount = '{{c'.allMatches(before).length;
      final closeCount = '}}'.allMatches(before).length;
      if (openCount > closeCount) continue;
      out = out.replaceFirst(kw, '{{c$nextId::$kw}}');
      nextId++;
    }
    return out;
  }

  /// 将指定短语包裹为新的挖空遮罩（可选提示词）
  static String wrapPhrase(String input, String phrase, {String? hint}) {
    final p = phrase.trim();
    if (p.isEmpty || !input.contains(p)) return input;
    int maxIdx = 0;
    for (final m in _pattern.allMatches(input)) {
      final n = int.tryParse(m.group(1) ?? '1') ?? 1;
      if (n > maxIdx) maxIdx = n;
    }
    final id = maxIdx + 1;
    final tag = (hint != null && hint.trim().isNotEmpty)
        ? '{{c$id::$p::${hint.trim()}}}'
        : '{{c$id::$p}}';
    return input.replaceFirst(p, tag);
  }

  /// 移除第 [ordinal] 个（0-based）挖空标记，还原为明文
  static String removeClozeAt(String input, int ordinal) {
    final matches = _pattern.allMatches(input).toList();
    if (ordinal < 0 || ordinal >= matches.length) return input;
    final m = matches[ordinal];
    final answer = m.group(2) ?? '';
    return input.replaceRange(m.start, m.end, answer);
  }

  /// 获取当前文本中的所有挖空答案列表
  static List<ClozeSegment> listClozes(String input) =>
      parse(input).where((s) => s.isCloze).toList();
}
