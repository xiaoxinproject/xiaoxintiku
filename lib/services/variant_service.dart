import 'dart:convert';
import 'dart:math';
import '../models/models.dart';
import 'llm_client.dart';

/// 变式题裂变服务：支持 AI 同考点变式生成（换数值/换问法/换干扰项）与本地离线选项乱序回退。
class VariantService {
  static Future<List<Question>> generateVariants({
    required Question source,
    required LlmProvider provider,
    int count = 2,
  }) async {
    if (provider.apiKey.trim().isNotEmpty) {
      try {
        final systemPrompt =
            '你是一位严谨的理工科命题专家。请根据用户提供的原题，生成 $count 道考察相同知识点、相同题型但更换数值/场景/干扰项的变式题。'
            '只输出纯 JSON 数组，不要包含 Markdown 代码块或任何多余解释。'
            '每项格式：{"stem":"","options":[...],"answerIndices":[0],"correctAnswers":[...],"explanation":"","keywords":[...]}';
        final userPrompt = jsonEncode({
          'type': source.type.code,
          'stem': source.stem,
          'options': source.options,
          'answerIndices': source.answerIndices,
          'correctAnswers': source.correctAnswers,
          'explanation': source.explanation,
          'chapter': source.chapter,
        });
        final resp = await LlmClientService.chat(
          provider: provider,
          systemPrompt: systemPrompt,
          userPrompt: userPrompt,
          maxTokens: 2048,
        );
        final parsed = _parseVariantArray(resp.text, source);
        if (parsed.isNotEmpty) return parsed.take(count).toList();
      } catch (_) {
        // AI 失败时优雅回退到本地变式
      }
    }
    return buildLocalVariants(source, count: count);
  }

  static List<Question> _parseVariantArray(String raw, Question source) {
    final cleaned = raw
        .replaceAll(RegExp(r'^```(?:json)?\s*', multiLine: true), '')
        .replaceAll(RegExp(r'\s*```$', multiLine: true), '')
        .trim();
    final start = cleaned.indexOf('[');
    final end = cleaned.lastIndexOf(']');
    if (start < 0 || end <= start) return const [];
    final decoded = jsonDecode(cleaned.substring(start, end + 1)) as List<dynamic>;
    final now = DateTime.now().millisecondsSinceEpoch;
    final out = <Question>[];
    for (var i = 0; i < decoded.length; i++) {
      final item = decoded[i];
      if (item is! Map<String, dynamic>) continue;
      final merged = Map<String, dynamic>.from(item);
      merged['id'] = 'q_var_${now}_$i';
      merged['type'] = source.type.code;
      merged['chapter'] = source.chapter;
      merged['tags'] = {...source.tags, '变式题'}.toList();
      out.add(Question.fromJson(merged));
    }
    return out;
  }

  /// 离线回退：重排选项位置并微调提示词，防止背选项字母
  static List<Question> buildLocalVariants(Question source, {int count = 1}) {
    final rng = Random();
    final now = DateTime.now().millisecondsSinceEpoch;
    final out = <Question>[];
    for (var k = 0; k < count; k++) {
      if (source.options.isNotEmpty) {
        final indexed = List.generate(
          source.options.length,
          (i) => (orig: i, text: source.options[i]),
        )..shuffle(rng);
        final newOpts = indexed.map((e) => e.text).toList();
        final newAns = <int>[];
        for (var i = 0; i < indexed.length; i++) {
          if (source.answerIndices.contains(indexed[i].orig)) {
            newAns.add(i);
          }
        }
        out.add(source.copyWith(
          id: 'q_var_${now}_$k',
          stem: '【变式练习】${source.stem}',
          options: newOpts,
          answerIndices: newAns,
          tags: {...source.tags, '变式题'}.toList(),
        ));
      } else {
        out.add(source.copyWith(
          id: 'q_var_${now}_$k',
          stem: '【复述变式】请换一种表达完整说明：${source.stem}',
          tags: {...source.tags, '变式题'}.toList(),
        ));
      }
    }
    return out;
  }
}
