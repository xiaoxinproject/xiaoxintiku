import 'dart:async';
import 'dart:convert';
import 'package:http/http.dart' as http;
import '../models/models.dart';
import 'package:flutter/foundation.dart';

class LlmResponse {
  final String text;
  final String reasoning;
  final int promptTokens;
  final int completionTokens;
  final int cachedTokens;

  const LlmResponse({
    required this.text,
    this.reasoning = '',
    this.promptTokens = 0,
    this.completionTokens = 0,
    this.cachedTokens = 0,
  });
}

class DeepSeekBalance {
  final bool isAvailable;
  final String currency;
  final double totalBalance;
  final double grantedBalance;
  final double toppedUpBalance;

  const DeepSeekBalance({
    required this.isAvailable,
    required this.currency,
    required this.totalBalance,
    required this.grantedBalance,
    required this.toppedUpBalance,
  });
}

/// 统一 BYOK 多协议 LLM 客户端：
/// - 支持 OpenAI 兼容 / Anthropic 原生 / OpenAI Responses / Gemini 原生
/// - 支持 SSE `reasoning_content` 流式思考回调
/// - 支持 DeepSeek 官方 `/user/balance` 余额查询
/// - 支持前缀缓存友好的固定 System Prompt

class GenProgressInfo {
  final int progress; // 0..100
  final String stage; // preparing | splitting | analyzing | merging | saving | done
  final String title;
  final String detail;
  final int chunkIndex;
  final int chunkTotal;
  final int completedChunks;
  final int extractedCount;
  final String activeModel;
  final List<GenSegmentStatus> segments;

  const GenProgressInfo({
    required this.progress,
    required this.stage,
    required this.title,
    required this.detail,
    this.chunkIndex = 0,
    this.chunkTotal = 1,
    this.completedChunks = 0,
    this.extractedCount = 0,
    this.activeModel = '',
    this.segments = const [],
  });
}

class GenSegmentStatus {
  final int index; // 1-based
  final String status; // pending | running | done | error
  final int count;

  const GenSegmentStatus({
    required this.index,
    required this.status,
    this.count = 0,
  });
}

class LlmClientService {
  /// 固定前缀，提升 DeepSeek / OpenAI / Anthropic / Gemini 隐式缓存命中率
  static const String cacheFriendlyQuizSystemPrompt = r'''
你是「小新题库」专业出题引擎。请直接输出严格合法的 JSON 对象（不要输出任何解释、不要包裹 markdown 代码块）。

【严格 JSON 规范】
1. 只能使用英文双引号 "，禁止尾随逗号，禁止在字符串内出现未转义的换行符。
2. 若题干、选项或解析包含数学/物理公式，请统一用标准 LaTeX $...$ 包裹（如 $u_2 = \\sqrt{u_1^2 + 2(h_1 - h_2)}$），禁止写成纯文本 sqrt(...)，且所有反斜杠必须双写（例如 \\frac、\\lambda、\\Delta、\\rho）。
3. 将 "questions" 放在最前面；"summaryMarkdown" 简明扼要（不超过 200 字），放在最后。
4. 题型字段 type 只能是：SINGLE_CHOICE、MULTIPLE_CHOICE、FILL_IN_THE_BLANK、SHORT_ANSWER。
5. 选择题必须提供 options 数组和 answerIndices 数组（0-based）；填空/简答题提供 correctAnswers 数组。
6. 【图片关联规则（按需使用，严禁滥用）】
   - 若用户提供了图片附件清单（编号 1, 2, ...），且某道题确实对应其中某张图片，请在该题中填入 "imageRefs": [1]（1-based 编号数组）；无对应图片则省略或填 []。
   - 仅当某道题**必须依赖示意图/实物图/解剖图/电路图/地理图等才能作答**且没有匹配的用户附件图片时，才可填入简短英文或中文检索词 "imageQuery": "Carnot cycle P-V diagram"；普通文字概念题、计算题严禁填写 imageQuery。
7. 【命题质量规则】
   - 干扰项必须合理且与正确答案长度/语法风格相近；
   - 解析需给出关键推导步骤或易错辨析；
   - 重要背诵知识点可适度使用 {{c1::答案::提示}} 挖空语法。

【输出结构】
{
  "title": "题库标题",
  "questions": [
    {
      "type": "SINGLE_CHOICE",
      "stem": "题干（填空用 ___；背诵重点可用 {{c1::答案::提示}}）",
      "options": ["选项A", "选项B", "选项C", "选项D"],
      "answerIndices": [0],
      "correctAnswers": ["参考答案或关键词"],
      "keywords": ["采分点1", "采分点2"],
      "explanation": "简洁解析",
      "chapter": "章节名",
      "tags": ["标签"],
      "imageRefs": [],
      "imageQuery": ""
    }
  ],
  "summaryMarkdown": "简明知识点摘要"
}
''';

  /// 将网络/DNS/模型不可用/限流等原始异常转换为清晰简短的中文提示
  static String formatFriendlyError(Object err, {String modelName = ''}) {
    final raw = err.toString();
    final low = raw.toLowerCase();
    if (low.contains('failed host lookup') ||
        low.contains('no address associated with hostname') ||
        low.contains('socketexception')) {
      final hostMatch = RegExp(r"Failed host lookup:\s*'([^']+)'").firstMatch(raw);
      final host = hostMatch != null ? '「${hostMatch.group(1)}」' : '';
      return '无法解析接口域名$host，请检查网络连接，或前往「模型设置」核对 Base URL 是否填写正确。';
    }
    if (low.contains('timeout') || low.contains('timed out')) {
      return '请求超时，请检查网络状况或稍后重试。';
    }
    if (raw.contains('MODEL_NOT_AVAILABLE') || raw.contains('模型不可用')) {
      final m = modelName.isNotEmpty
          ? '「$modelName」'
          : (RegExp(r'模型不可用[：:]\s*([^\s",}]+)').firstMatch(raw)?.group(1) ?? '');
      final label = m.isNotEmpty && !m.startsWith('「') ? '「$m」' : m;
      return '当前模型$label不可用，请前往「模型设置」或在模型选择中切换其他可用模型。';
    }
    if (raw.contains('401') || low.contains('invalid_api_key') || low.contains('unauthorized')) {
      return 'API Key 无效或已过期，请前往「模型设置」检查配置。';
    }
    if (raw.contains('429') || low.contains('rate_limit')) {
      return '请求过于频繁或账户额度不足，请稍后重试或切换其他模型。';
    }
    if (low.contains('handshakeexception') || low.contains('certificate')) {
      return 'SSL 安全连接失败，请检查网络环境或接口地址是否支持 HTTPS。';
    }
    final clean = raw.replaceFirst(RegExp(r'^Exception:\s*'), '').trim();
    return clean.length > 160 ? '${clean.substring(0, 160)}…' : clean;
  }

  /// 计费估算（不重复计算 cachedTokens：仅对未命中缓存的 input 计原价）
  static double calcCostCny({
    required LlmProvider provider,
    required int promptTokens,
    required int completionTokens,
    int cachedTokens = 0,
  }) {
    final prices = provider.priceFor(provider.model);
    final inP = prices['input'] ?? 0.0;
    final cacheP = prices['cacheRead'] ?? 0.0;
    final outP = prices['output'] ?? 0.0;
    final uncached = (promptTokens - cachedTokens).clamp(0, promptTokens);
    final inCost = (uncached / 1e6) * inP;
    final cacheCost = (cachedTokens / 1e6) * (cacheP > 0 ? cacheP : inP);
    final outCost = (completionTokens / 1e6) * outP;
    return inCost + cacheCost + outCost;
  }

  /// 规范化第三方 Base URL（去除尾部斜杠与重复端点后缀）
  static String normalizeBaseUrl(String raw) {
    var base = raw.trim().replaceAll(RegExp(r'/+$'), '');
    for (final suffix in ['/chat/completions', '/responses', '/messages']) {
      if (base.toLowerCase().endsWith(suffix)) {
        base = base.substring(0, base.length - suffix.length);
      }
    }
    return base;
  }

  /// 一键测试连通性（兼容各类第三方中转与推理模型）
  static Future<String> testConnection(LlmProvider provider) async {
    final cleanKey = provider.apiKey.trim();
    if (cleanKey.isEmpty) {
      throw Exception('请先填写 API Key');
    }
    final cleanBase = normalizeBaseUrl(provider.baseUrl);
    if (cleanBase.isEmpty) {
      throw Exception('请先填写 Base URL');
    }
    final sanitized = provider.copyWith(
      baseUrl: cleanBase,
      apiKey: cleanKey,
      reasoningEffort: '',
    );

    try {
      final res = await chat(
        provider: sanitized,
        systemPrompt: '',
        userPrompt: 'Hi',
        maxTokens: 64,
      );
      return res.text.trim().isEmpty ? '连接成功' : res.text.trim();
    } catch (firstErr) {
      // 回退：部分第三方中转或模型不接受 max_tokens 参数，改用 /models 校验 Key 与地址连通性
      if (sanitized.protocol == LlmProtocol.openai ||
          sanitized.protocol == LlmProtocol.responses ||
          sanitized.protocol == LlmProtocol.anthropic) {
        try {
          final uri = Uri.parse('$cleanBase/models');
          final headers = <String, String>{
            if (sanitized.protocol == LlmProtocol.anthropic) ...{
              'x-api-key': cleanKey,
              'anthropic-version': '2023-06-01',
            } else
              'Authorization': 'Bearer $cleanKey',
            'Accept': 'application/json',
          };
          final resp = await http
              .get(uri, headers: headers)
              .timeout(const Duration(seconds: 15));
          if (resp.statusCode >= 200 && resp.statusCode < 300) {
            return '接口连通（/models 验证通过）';
          }
        } catch (e) { debugPrint('[llm_client] $e'); }
      }
      rethrow;
    }
  }

  /// 查询 DeepSeek 官方账户余额 (`/user/balance`)
  static Future<DeepSeekBalance> fetchDeepSeekBalance(LlmProvider provider) async {
    final base = provider.baseUrl.replaceAll(RegExp(r'/$'), '');
    final root = base.endsWith('/v1') ? base.substring(0, base.length - 3) : base;
    final uri = Uri.parse('$root/user/balance');
    final resp = await http.get(
      uri,
      headers: {
        'Authorization': 'Bearer ${provider.apiKey.trim()}',
        'Accept': 'application/json',
      },
    ).timeout(const Duration(seconds: 15));

    if (resp.statusCode != 200) {
      throw Exception('查询余额失败 (${resp.statusCode})：${resp.body}');
    }
    final data = jsonDecode(resp.body) as Map<String, dynamic>;
    final infos = (data['balance_infos'] as List? ?? const []);
    final first = infos.isNotEmpty && infos.first is Map
        ? Map<String, dynamic>.from(infos.first as Map)
        : <String, dynamic>{};

    return DeepSeekBalance(
      isAvailable: data['is_available'] == true,
      currency: (first['currency'] ?? 'CNY').toString(),
      totalBalance: double.tryParse('${first['total_balance'] ?? 0}') ?? 0.0,
      grantedBalance: double.tryParse('${first['granted_balance'] ?? 0}') ?? 0.0,
      toppedUpBalance: double.tryParse('${first['topped_up_balance'] ?? 0}') ?? 0.0,
    );
  }

  /// 普通对话（支持可选 SSE 流式文本与 reasoning_content 回调）
  static Future<LlmResponse> chat({
    required LlmProvider provider,
    required String systemPrompt,
    required String userPrompt,
    int maxTokens = 4096,
    void Function(String delta)? onTextDelta,
    void Function(String delta)? onReasoningDelta,
  }) async {
    if (provider.apiKey.trim().isEmpty) {
      throw Exception('请先在「设置 → AI 服务商」中填写 API Key');
    }

    switch (provider.protocol) {
      case LlmProtocol.gemini:
        return _callGeminiNative(
          provider: provider,
          systemPrompt: systemPrompt,
          userPrompt: userPrompt,
          maxTokens: maxTokens,
        );
      case LlmProtocol.anthropic:
        return _callAnthropic(
          provider: provider,
          systemPrompt: systemPrompt,
          userPrompt: userPrompt,
          maxTokens: maxTokens,
        );
      case LlmProtocol.responses:
      case LlmProtocol.openai:
        if (onTextDelta != null || onReasoningDelta != null) {
          return _streamOpenAi(
            provider: provider,
            systemPrompt: systemPrompt,
            userPrompt: userPrompt,
            maxTokens: maxTokens,
            onTextDelta: onTextDelta,
            onReasoningDelta: onReasoningDelta,
          );
        }
        return _callOpenAi(
          provider: provider,
          systemPrompt: systemPrompt,
          userPrompt: userPrompt,
          maxTokens: maxTokens,
        );
    }
  }

  static Future<LlmResponse> _callOpenAi({
    required LlmProvider provider,
    required String systemPrompt,
    required String userPrompt,
    required int maxTokens,
  }) async {
    final base = normalizeBaseUrl(provider.baseUrl);
    final endpoint = provider.protocol == LlmProtocol.responses
        ? '$base/responses'
        : '$base/chat/completions';
    final body = <String, dynamic>{
      'model': provider.model,
      'max_tokens': maxTokens,
      'messages': [
        if (systemPrompt.isNotEmpty) {'role': 'system', 'content': systemPrompt},
        {'role': 'user', 'content': userPrompt},
      ],
    };
    if (provider.reasoningEffort.isNotEmpty) {
      body['reasoning_effort'] = provider.reasoningEffort;
    }

    final resp = await http
        .post(
          Uri.parse(endpoint),
          headers: {
            'Content-Type': 'application/json',
            'Authorization': 'Bearer ${provider.apiKey.trim()}',
          },
          body: jsonEncode(body),
        )
        .timeout(const Duration(seconds: 90));

    if (resp.statusCode < 200 || resp.statusCode >= 300) {
      throw Exception('API 请求失败 (${resp.statusCode})：${resp.body}');
    }
    if (resp.body.trim().isEmpty) {
      throw Exception('接口返回为空（HTTP ${resp.statusCode}），请检查 Base URL、模型名称或服务商状态');
    }
    final dynamic decoded;
    try {
      decoded = jsonDecode(resp.body);
    } catch (_) {
      final preview = resp.body.trim();
      final short = preview.length > 160 ? '${preview.substring(0, 160)}…' : preview;
      throw Exception('接口返回的不是有效 JSON（HTTP ${resp.statusCode}）：$short');
    }
    if (decoded is! Map) {
      throw Exception('接口返回结构异常（非 JSON 对象），请检查兼容协议设置');
    }
    final data = Map<String, dynamic>.from(decoded);
    final choices = data['choices'] as List? ?? const [];
    final first = choices.isNotEmpty && choices.first is Map
        ? Map<String, dynamic>.from(choices.first as Map)
        : <String, dynamic>{};
    final msg = first['message'] is Map
        ? Map<String, dynamic>.from(first['message'] as Map)
        : <String, dynamic>{};

    // 兼容 content 为字符串或块数组（如 [{type: "text", text: "..."}]），以及 Responses API output 数组
    String extractText(dynamic raw) {
      if (raw == null) return '';
      if (raw is String) return raw;
      if (raw is List) {
        final buf = StringBuffer();
        for (final item in raw) {
          if (item is String) {
            buf.write(item);
          } else if (item is Map) {
            if (item['text'] != null) buf.write(item['text'].toString());
            if (item['content'] is List) buf.write(extractText(item['content']));
          }
        }
        return buf.toString();
      }
      return raw.toString();
    }

    var text = extractText(msg['content']);
    if (text.trim().isEmpty) text = extractText(data['output_text']);
    if (text.trim().isEmpty) text = extractText(data['output']);
    if (text.trim().isEmpty && first['text'] != null) {
      text = first['text'].toString();
    }
    final reasoning = (msg['reasoning_content'] ?? msg['reasoning'] ?? '').toString();

    final usage = data['usage'] is Map
        ? Map<String, dynamic>.from(data['usage'] as Map)
        : <String, dynamic>{};
    final details = usage['prompt_tokens_details'] is Map
        ? Map<String, dynamic>.from(usage['prompt_tokens_details'] as Map)
        : <String, dynamic>{};

    return LlmResponse(
      text: text,
      reasoning: reasoning,
      promptTokens: (usage['prompt_tokens'] as num?)?.toInt() ?? 0,
      completionTokens: (usage['completion_tokens'] as num?)?.toInt() ?? 0,
      cachedTokens: (details['cached_tokens'] as num?)?.toInt() ??
          (usage['prompt_cache_hit_tokens'] as num?)?.toInt() ??
          0,
    );
  }

  /// SSE 流式请求：实时回调 `reasoning_content`（思考过程）与 `content`（正文）
  static Future<LlmResponse> _streamOpenAi({
    required LlmProvider provider,
    required String systemPrompt,
    required String userPrompt,
    required int maxTokens,
    void Function(String delta)? onTextDelta,
    void Function(String delta)? onReasoningDelta,
  }) async {
    final base = provider.baseUrl.replaceAll(RegExp(r'/$'), '');
    final req = http.Request('POST', Uri.parse('$base/chat/completions'));
    req.headers['Content-Type'] = 'application/json';
    req.headers['Accept'] = 'text/event-stream';
    req.headers['Authorization'] = 'Bearer ${provider.apiKey.trim()}';
    final body = <String, dynamic>{
      'model': provider.model,
      'max_tokens': maxTokens,
      'stream': true,
      'stream_options': {'include_usage': true},
      'messages': [
        if (systemPrompt.isNotEmpty) {'role': 'system', 'content': systemPrompt},
        {'role': 'user', 'content': userPrompt},
      ],
    };
    if (provider.reasoningEffort.isNotEmpty) {
      body['reasoning_effort'] = provider.reasoningEffort;
    }
    req.body = jsonEncode(body);

    final client = http.Client();
    try {
      final streamed = await client.send(req).timeout(const Duration(seconds: 90));
      if (streamed.statusCode < 200 || streamed.statusCode >= 300) {
        final err = await streamed.stream.bytesToString();
        throw Exception('流式请求失败 (${streamed.statusCode})：$err');
      }

      final textBuf = StringBuffer();
      final reasonBuf = StringBuffer();
      int promptTokens = 0;
      int completionTokens = 0;
      int cachedTokens = 0;

      final lines = streamed.stream
          .transform(utf8.decoder)
          .transform(const LineSplitter());
      await for (final line in lines) {
        if (!line.startsWith('data:')) continue;
        final payload = line.substring(5).trim();
        if (payload == '[DONE]' || payload.isEmpty) continue;
        try {
          final obj = jsonDecode(payload) as Map<String, dynamic>;
          final usage = obj['usage'];
          if (usage is Map<String, dynamic>) {
            promptTokens = (usage['prompt_tokens'] as num?)?.toInt() ?? promptTokens;
            completionTokens =
                (usage['completion_tokens'] as num?)?.toInt() ?? completionTokens;
            final details = usage['prompt_tokens_details'];
            if (details is Map<String, dynamic>) {
              cachedTokens =
                  (details['cached_tokens'] as num?)?.toInt() ?? cachedTokens;
            }
          }
          final choices = obj['choices'] as List? ?? const [];
          if (choices.isEmpty) continue;
          final delta =
              ((choices.first as Map)['delta'] as Map<String, dynamic>?) ?? const {};
          final r = delta['reasoning_content'];
          if (r is String && r.isNotEmpty) {
            reasonBuf.write(r);
            onReasoningDelta?.call(r);
          }
          final c = delta['content'];
          if (c is String && c.isNotEmpty) {
            textBuf.write(c);
            onTextDelta?.call(c);
          }
        } catch (_) {
          // 忽略单个残缺分片
        }
      }

      return LlmResponse(
        text: textBuf.toString(),
        reasoning: reasonBuf.toString(),
        promptTokens: promptTokens,
        completionTokens: completionTokens,
        cachedTokens: cachedTokens,
      );
    } finally {
      client.close();
    }
  }

  static Future<LlmResponse> _callAnthropic({
    required LlmProvider provider,
    required String systemPrompt,
    required String userPrompt,
    required int maxTokens,
  }) async {
    final base = provider.baseUrl.replaceAll(RegExp(r'/$'), '');
    final resp = await http
        .post(
          Uri.parse('$base/v1/messages'),
          headers: {
            'Content-Type': 'application/json',
            'x-api-key': provider.apiKey.trim(),
            'anthropic-version': '2023-06-01',
          },
          body: jsonEncode({
            'model': provider.model,
            'max_tokens': maxTokens,
            if (systemPrompt.isNotEmpty) 'system': systemPrompt,
            'messages': [
              {'role': 'user', 'content': userPrompt},
            ],
          }),
        )
        .timeout(const Duration(seconds: 90));

    if (resp.statusCode < 200 || resp.statusCode >= 300) {
      throw Exception('Anthropic 请求失败 (${resp.statusCode})：${resp.body}');
    }
    final data = jsonDecode(resp.body) as Map<String, dynamic>;
    final blocks = data['content'] as List? ?? const [];
    final text = blocks
        .whereType<Map>()
        .where((b) => b['type'] == 'text')
        .map((b) => b['text'].toString())
        .join('\n');
    final usage = (data['usage'] as Map<String, dynamic>?) ?? const {};
    return LlmResponse(
      text: text,
      promptTokens: (usage['input_tokens'] as num?)?.toInt() ?? 0,
      completionTokens: (usage['output_tokens'] as num?)?.toInt() ?? 0,
      cachedTokens: (usage['cache_read_input_tokens'] as num?)?.toInt() ?? 0,
    );
  }

  /// Google Gemini 原生 REST 协议 (`/v1beta/models/{model}:generateContent`)
  static Future<LlmResponse> _callGeminiNative({
    required LlmProvider provider,
    required String systemPrompt,
    required String userPrompt,
    required int maxTokens,
  }) async {
    final base = provider.baseUrl.replaceAll(RegExp(r'/$'), '');
    final uri = Uri.parse(
      '$base/v1beta/models/${provider.model}:generateContent?key=${Uri.encodeQueryComponent(provider.apiKey.trim())}',
    );
    final body = <String, dynamic>{
      if (systemPrompt.isNotEmpty)
        'systemInstruction': {
          'parts': [
            {'text': systemPrompt},
          ],
        },
      'contents': [
        {
          'role': 'user',
          'parts': [
            {'text': userPrompt},
          ],
        },
      ],
      'generationConfig': {
        'maxOutputTokens': maxTokens,
      },
    };

    final resp = await http
        .post(
          uri,
          headers: {'Content-Type': 'application/json'},
          body: jsonEncode(body),
        )
        .timeout(const Duration(seconds: 90));

    if (resp.statusCode < 200 || resp.statusCode >= 300) {
      throw Exception('Gemini 请求失败 (${resp.statusCode})：${resp.body}');
    }
    final data = jsonDecode(resp.body) as Map<String, dynamic>;
    final cands = data['candidates'] as List? ?? const [];
    final first = cands.isNotEmpty ? cands.first as Map<String, dynamic> : {};
    final content = (first['content'] as Map<String, dynamic>?) ?? const {};
    final parts = content['parts'] as List? ?? const [];
    final text = parts
        .whereType<Map>()
        .map((p) => (p['text'] ?? '').toString())
        .join();
    final usage = (data['usageMetadata'] as Map<String, dynamic>?) ?? const {};

    return LlmResponse(
      text: text,
      promptTokens: (usage['promptTokenCount'] as num?)?.toInt() ?? 0,
      completionTokens: (usage['candidatesTokenCount'] as num?)?.toInt() ?? 0,
      cachedTokens: (usage['cachedContentTokenCount'] as num?)?.toInt() ?? 0,
    );
  }

  /// 基于文档/OCR/粘贴文本智能生成题库
  static Future<QuestionBank> generateBankFromText({
    required LlmProvider provider,
    required String title,
    required String sourceText,
    String questionCountHint = '自适应',
  }) async {
    final trimmed = sourceText.length > 24000
        ? sourceText.substring(0, 24000)
        : sourceText;
    final res = await chat(
      provider: provider,
      systemPrompt: cacheFriendlyQuizSystemPrompt,
      userPrompt:
          '请根据以下学习资料生成高质量题库（标题：$title；题目数量要求：$questionCountHint）。\n'
          '请覆盖单选、多选、填空、简答四种题型，重要知识点可使用 {{c1::答案::提示}} 背诵挖空。\n\n'
          '资料正文：\n$trimmed',
      maxTokens: 6000,
    );

    final obj = _parseQuizJson(res);
    final now = DateTime.now().millisecondsSinceEpoch;
    return QuestionBank.fromJson({
      'id': 'bank_ai_$now',
      'title': (obj['title'] ?? title).toString(),
      'summaryMarkdown': (obj['summaryMarkdown'] ?? '').toString(),
      'createdAt': now,
      'updatedAt': now,
      'questions': obj['questions'] ?? const [],
    });
  }


  /// 估算分段批次数（同时兼顾长文本长度与单批最大题数上限）
  static int estimateBatchCount(String text, int targetCount, {int maxChunkChars = 3200, int maxPerBatch = 10}) {
    final textChunks = splitTextIntoChunks(text, maxChunkChars: maxChunkChars).length.clamp(1, 99);
    final countBatches = (targetCount / maxPerBatch).ceil().clamp(1, 99);
    return textChunks >= countBatches ? textChunks : countBatches;
  }

  /// 将超长文本按章节/段落/换行/句号边界智能切分（每段约 3200 字，降低单次 token 与截断风险）
  static List<String> splitTextIntoChunks(String text, {int maxChunkChars = 3200}) {
    final cleaned = text.trim();
    if (cleaned.isEmpty) return const [];
    if (cleaned.length <= maxChunkChars) return [cleaned];

    final paras = cleaned.split(RegExp(r'\n{2,}'));
    final chunks = <String>[];
    final buf = StringBuffer();

    void flush() {
      final s = buf.toString().trim();
      if (s.isNotEmpty) chunks.add(s);
      buf.clear();
    }

    for (final p in paras) {
      if (buf.length + p.length + 2 > maxChunkChars && buf.isNotEmpty) {
        flush();
      }
      if (p.length > maxChunkChars) {
        // 按单行或中文句末标点再细分
        final parts = p.split(RegExp(r'(?<=[。！？；\n])'));
        for (final seg in parts) {
          if (seg.isEmpty) continue;
          if (buf.length + seg.length > maxChunkChars && buf.isNotEmpty) {
            flush();
          }
          if (seg.length > maxChunkChars) {
            for (int i = 0; i < seg.length; i += maxChunkChars) {
              final end = (i + maxChunkChars) < seg.length ? (i + maxChunkChars) : seg.length;
              chunks.add(seg.substring(i, end));
            }
          } else {
            buf.write(seg);
          }
        }
      } else {
        if (buf.isNotEmpty) buf.write('\n\n');
        buf.write(p);
      }
    }
    flush();
    return chunks;
  }

  /// 按题干规范化文本合并去重
  static List<Question> mergeAndDedupeQuestions(List<List<Question>> groups) {
    final seen = <String>{};
    final out = <Question>[];
    for (final list in groups) {
      for (final q in list) {
        final norm = q.stem
            .replaceAll(RegExp(r'\s+'), '')
            .replaceAll(RegExp(r'[，。？！；：、“”‘’（）().,?!;:"\u0027]'), '')
            .toLowerCase();
        if (norm.isEmpty) continue;
        if (seen.add(norm)) out.add(q);
      }
    }
    return out;
  }

  /// 分段增量出题引擎：
  /// 1) 长文本按 ~3200 字智能切段，多题量按每批 ≤10 题自动拆批；
  /// 2) 每完成一段立即通过 onPartialBank 写入本地快照，防止中途异常/取消浪费已消耗 token；
  /// 3) 全部完成后去重汇总；若中途取消或部分分段失败，仍保留已成功提取的题目。
  static Future<QuestionBank> generateBankWithProgress({
    required List<LlmProvider> providers,
    required LlmProvider masterProvider,
    required String title,
    required int targetCount,
    required String sourceText,
    List<String> allowedTypes = const ['单选题', '多选题', '填空题', '简答题'],
    String difficulty = '进阶',
    bool autoChapter = true,
    List<String> attachedImageDataUris = const [],
    List<String> attachedImageNames = const [],
    required void Function(GenProgressInfo info) onProgress,
    required bool Function() isCancelled,
    void Function(LlmProvider provider, LlmResponse resp)? onUsage,
    FutureOr<void> Function(QuestionBank partial)? onPartialBank,
  }) async {
    const int maxChunkChars = 3200;
    const int maxPerBatch = 10;

    final rawChunks = splitTextIntoChunks(sourceText, maxChunkChars: maxChunkChars);
    final baseChunks = rawChunks.isEmpty ? [sourceText.trim()] : rawChunks;

    // 双维度拆批：内容段数不足以分散题量时，按每批 ≤10 题均匀拆分
    final int minBatchesByCount = (targetCount / maxPerBatch).ceil().clamp(1, 20);
    final List<String> chunkList;
    if (baseChunks.length >= minBatchesByCount) {
      chunkList = baseChunks;
    } else {
      chunkList = List.generate(
        minBatchesByCount,
        (i) => baseChunks[i % baseChunks.length],
      );
    }

    final total = chunkList.length;
    final isMulti = total > 1;
    final segStates = List.generate(
      total,
      (i) => GenSegmentStatus(index: i + 1, status: 'pending'),
    );

    final nowStart = DateTime.now().millisecondsSinceEpoch;
    final bankId = 'bank_ai_$nowStart';
    final collectedGroups = <List<Question>>[];
    final summaries = <String>[];
    int extracted = 0;
    int completed = 0;
    int failed = 0;
    Object? lastError;

    // 为每批分配均衡题数（总和贴近 targetCount）
    final int basePerBatch = targetCount ~/ total;
    final int remainder = targetCount % total;

    final typeText = allowedTypes.join('、');
    final chapterRule = autoChapter ? '请尽量按原资料章节填写 chapter 字段。' : 'chapter 字段可留空。';

    QuestionBank buildSnapshot({bool partial = false}) {
      final deduped = mergeAndDedupeQuestions(collectedGroups);
      final ts = DateTime.now().millisecondsSinceEpoch;
      final note = partial
          ? '（已自动保留阶段成果：$completed/$total 段成功，共 ${deduped.length} 题）'
          : (summaries.isNotEmpty
              ? summaries.join('\n\n---\n\n')
              : '由 AI 分段生成并去重汇总，共 ${deduped.length} 题');
      return QuestionBank(
        id: bankId,
        title: title,
        summaryMarkdown: note,
        createdAt: nowStart,
        updatedAt: ts,
        questions: deduped,
      );
    }

    for (int i = 0; i < total; i++) {
      if (isCancelled()) break;

      final active = providers[i % providers.length];
      final batchTarget = (basePerBatch + (i < remainder ? 1 : 0)).clamp(2, maxPerBatch);
      segStates[i] = GenSegmentStatus(index: i + 1, status: 'running');

      final startPct = 8 + ((i / total) * 76).round();
      onProgress(GenProgressInfo(
        progress: startPct,
        stage: 'analyzing',
        title: isMulti ? '正在分段解析第 ${i + 1}/$total 批' : '模型正在深度解析出题',
        detail: '当前模型：${active.model} · 本批约 $batchTarget 题',
        chunkIndex: i + 1,
        chunkTotal: total,
        completedChunks: completed,
        extractedCount: extracted,
        activeModel: active.model,
        segments: List.from(segStates),
      ));

      // 若已生成过题目，附加简短已出题干提示以降低跨段重复率
      final existingStems = mergeAndDedupeQuestions(collectedGroups)
          .reversed
          .take(15)
          .map((q) {
            final s = q.stem.replaceAll(RegExp(r'\s+'), ' ').trim();
            return s.length > 28 ? '${s.substring(0, 28)}…' : s;
          })
          .where((s) => s.isNotEmpty)
          .toList();
      final dedupeHint = existingStems.isEmpty
          ? ''
          : '\n\n【去重提示】前序分段已出过以下考点/题干，本批请避免重复：\n- ${existingStems.join('\n- ')}';

      final imgCatalog = attachedImageNames.isEmpty
          ? ''
          : '\n\n【用户已附加图片清单（如需关联请在对应题目的 imageRefs 中填 1-based 编号）】\n'
              '${List.generate(attachedImageNames.length, (k) => '${k + 1}. ${attachedImageNames[k]}').join('\n')}';

      final userPrompt =
          '请根据以下学习资料生成高质量题库。\n'
          '标题：$title\n'
          '本批预计题数：$batchTarget 题（请优先保证题目完整与 JSON 合法）\n'
          '允许题型：$typeText\n'
          '目标难度：$difficulty\n'
          '$chapterRule\n'
          '重要背诵知识点可使用 {{c1::答案::提示}} 挖空语法。'
          '$imgCatalog'
          '$dedupeHint\n\n'
          '资料正文（第 ${i + 1}/$total 批）：\n${chunkList[i]}';

      try {
        Map<String, dynamic> obj;
        try {
          final res = await chat(
            provider: active,
            systemPrompt: cacheFriendlyQuizSystemPrompt,
            userPrompt: userPrompt,
            maxTokens: 8192,
          );
          if (isCancelled()) break;
          onUsage?.call(active, res);
          obj = _parseQuizJson(res);
        } catch (firstErr) {
          if (isCancelled()) break;
          final errText = firstErr.toString().toLowerCase();
          final isFatalForModel = errText.contains('model_not_available') ||
              errText.contains('模型不可用') ||
              errText.contains('failed host lookup') ||
              errText.contains('socketexception');
          // 若当前模型不可用或域名无法连接，且配置了其他模型，则自动切换备用模型重试
          final fallback = (isFatalForModel && providers.length > 1)
              ? providers[(i + 1) % providers.length]
              : active;
          final retryCount = (batchTarget * 0.7).ceil().clamp(2, batchTarget);
          final retryPrompt = fallback != active
              ? userPrompt
              : '$userPrompt\n\n【重要提醒】上次输出未能解析，请严格只输出合法 JSON 对象（不要 markdown 代码块，反斜杠双写），本批生成 $retryCount 题即可，summaryMarkdown 请留空。';
          final retryRes = await chat(
            provider: fallback,
            systemPrompt: cacheFriendlyQuizSystemPrompt,
            userPrompt: retryPrompt,
            maxTokens: 8192,
          );
          if (isCancelled()) break;
          onUsage?.call(fallback, retryRes);
          obj = _parseQuizJson(retryRes);
        }

        final rawQs = <Question>[];
        for (final entry in (obj['questions'] as List? ?? const []).whereType<Map>()) {
          final m = Map<String, dynamic>.from(entry);
          var q = Question.fromJson(m);
          final attached = <String>[...q.images];
          // 1) 关联用户提供的资料图片（imageRefs，1-based）
          final refs = m['imageRefs'];
          if (refs is List && attachedImageDataUris.isNotEmpty) {
            for (final r in refs) {
              final idx = r is num ? r.toInt() - 1 : int.tryParse(r.toString()) ?? -1;
              if (idx >= 0 && idx < attachedImageDataUris.length) {
                final uri = attachedImageDataUris[idx];
                if (!attached.contains(uri)) attached.add(uri);
              }
            }
          }
          // 2) 仅当题目确实需要图片且无本地匹配图片时，按 imageQuery 安全检索公开配图
          final imgQuery = (m['imageQuery'] ?? '').toString().trim();
          if (attached.isEmpty && imgQuery.isNotEmpty) {
            final foundUrl = await _searchRequiredQuestionImage(imgQuery);
            if (foundUrl != null && foundUrl.isNotEmpty) {
              attached.add(foundUrl);
            }
          }
          if (attached.length != q.images.length) {
            q = q.copyWith(images: attached);
          }
          rawQs.add(q);
        }
        if (rawQs.isNotEmpty) {
          collectedGroups.add(rawQs);
          final sm = (obj['summaryMarkdown'] ?? '').toString().trim();
          if (sm.isNotEmpty) summaries.add(sm);
          extracted = mergeAndDedupeQuestions(collectedGroups).length;
          completed++;
          segStates[i] = GenSegmentStatus(index: i + 1, status: 'done', count: rawQs.length);
          // 每段完成立即增量保存本地快照，避免后续出错浪费已消耗 token
          if (onPartialBank != null) {
            await onPartialBank(buildSnapshot(partial: completed < total));
          }
        } else {
          failed++;
          segStates[i] = GenSegmentStatus(index: i + 1, status: 'error');
        }
      } catch (e) {
        if (isCancelled()) break;
        lastError = e;
        failed++;
        segStates[i] = GenSegmentStatus(index: i + 1, status: 'error');
      }

      final endPct = 8 + (((i + 1) / total) * 76).round();
      onProgress(GenProgressInfo(
        progress: endPct,
        stage: 'analyzing',
        title: isMulti ? '已完成 $completed/$total 批（已保留 $extracted 题）' : '解析完成，准备整理',
        detail: failed > 0 ? '已有 $failed 批异常，已自动保留成功结果' : '已自动保存阶段进度，共 $extracted 题',
        chunkIndex: i + 1,
        chunkTotal: total,
        completedChunks: completed,
        extractedCount: extracted,
        activeModel: active.model,
        segments: List.from(segStates),
      ));
    }

    final finalDeduped = mergeAndDedupeQuestions(collectedGroups);
    if (finalDeduped.isEmpty) {
      if (isCancelled()) throw Exception('已取消生成');
      if (lastError != null) throw lastError;
      throw Exception('未生成有效题目，请检查资料内容或模型配置后重试。');
    }

    onProgress(GenProgressInfo(
      progress: 90,
      stage: 'merging',
      title: '正在去重汇总与校对',
      detail: '已汇总 $completed/$total 批 · 共 ${finalDeduped.length} 题',
      chunkIndex: total,
      chunkTotal: total,
      completedChunks: completed,
      extractedCount: finalDeduped.length,
      activeModel: masterProvider.model,
      segments: List.from(segStates),
    ));

    return buildSnapshot(partial: isCancelled() || failed > 0);
  }

  /// 仅当题目必须配图且用户未提供附件图时，从 Wikimedia Commons 检索公开学术示意图
  static Future<String?> _searchRequiredQuestionImage(String query) async {
    try {
      final uri = Uri.https('commons.wikimedia.org', '/w/api.php', {
        'action': 'query',
        'generator': 'search',
        'gsrsearch': '$query filetype:bitmap',
        'gsrnamespace': '6',
        'gsrlimit': '1',
        'prop': 'imageinfo',
        'iiprop': 'url',
        'iiurlwidth': '640',
        'format': 'json',
      });
      final resp = await http.get(uri, headers: {
        'User-Agent': 'XiaoxintikuApp/3.0.1',
      }).timeout(const Duration(seconds: 6));
      if (resp.statusCode != 200) return null;
      final data = jsonDecode(resp.body) as Map<String, dynamic>;
      final pages = (data['query'] as Map?)?['pages'];
      if (pages is! Map || pages.isEmpty) return null;
      final firstPage = pages.values.first;
      if (firstPage is! Map) return null;
      final infos = firstPage['imageinfo'];
      if (infos is! List || infos.isEmpty) return null;
      final firstInfo = infos.first;
      if (firstInfo is! Map) return null;
      final thumb = (firstInfo['thumburl'] ?? firstInfo['url'] ?? '').toString().trim();
      return thumb.startsWith('http') ? thumb : null;
    } catch (_) {
      return null;
    }
  }

  static Map<String, dynamic> _parseQuizJson(LlmResponse res) {
    final candidates = <String>[];
    final cleanedText = _stripCodeFence(res.text);
    if (cleanedText.isNotEmpty) candidates.add(cleanedText);
    final cleanedReasoning = _stripCodeFence(res.reasoning);
    if (cleanedReasoning.isNotEmpty && cleanedReasoning != cleanedText) {
      candidates.add(cleanedReasoning);
    }

    if (candidates.isEmpty) {
      if (res.reasoning.trim().isNotEmpty) {
        throw Exception('模型未输出题库正文（可能思考过程耗尽了 token 上限）。请调低思考强度、换用非推理模型或减少单次出题数量后重试。');
      }
      throw Exception('模型返回内容为空，请检查模型名称、API Key 额度或切换其他服务商后重试。');
    }

    String lastSnippet = '';
    for (final raw in candidates) {
      lastSnippet = raw;
      // 1) 直接解析
      final direct = _tryDecodeQuiz(raw);
      if (direct != null) return direct;

      // 2) 自动修复（非法反斜杠转义、未转义换行、尾随逗号等）
      final repaired = _repairJson(raw);
      final afterRepair = _tryDecodeQuiz(repaired);
      if (afterRepair != null) return afterRepair;

      // 3) 截断抢救：从已生成的部分 JSON 中提取所有完整的题目对象
      final salvaged = _salvageQuestions(raw);
      if (salvaged.isNotEmpty) {
        final titleMatch = RegExp(r'"title"\s*:\s*"((?:\\.|[^"\\])*)"').firstMatch(raw);
        final rescuedTitle = titleMatch != null ? titleMatch.group(1)!.replaceAll(r'\"', '"') : '';
        return {
          if (rescuedTitle.isNotEmpty) 'title': rescuedTitle,
          'questions': salvaged,
          'summaryMarkdown': '',
        };
      }
    }

    final preview = lastSnippet.length > 140 ? '${lastSnippet.substring(0, 140)}…' : lastSnippet;
    throw Exception('模型返回格式异常（已尝试自动修复与抢救）：$preview');
  }

  static Map<String, dynamic>? _tryDecodeQuiz(String text) {
    try {
      final decoded = jsonDecode(text);
      if (decoded is Map) return Map<String, dynamic>.from(decoded);
      if (decoded is List) return {'questions': decoded};
    } catch (e) { debugPrint('[llm_client] $e'); }
    return null;
  }

  /// 修复常见 LLM JSON 缺陷：非法反斜杠（如 LaTeX \frac/\lambda）、字符串内原始换行/制表符、尾随逗号
  static String _repairJson(String input) {
    final s = input.trim();
    final buf = StringBuffer();
    bool inStr = false;
    int i = 0;
    while (i < s.length) {
      final ch = s[i];
      if (!inStr) {
        if (ch == '"') inStr = true;
        buf.write(ch);
        i++;
        continue;
      }
      if (ch == '\\') {
        if (i + 1 >= s.length) {
          buf.write(r'\\');
          i++;
          continue;
        }
        final nxt = s[i + 1];
        if (nxt == '"' || nxt == '\\' || nxt == '/' || nxt == 'b' || nxt == 'f' || nxt == 'n' || nxt == 'r' || nxt == 't') {
          buf.write('\\');
          buf.write(nxt);
          i += 2;
          continue;
        }
        if (nxt == 'u' && i + 5 < s.length && RegExp(r'^[0-9a-fA-F]{4}$').hasMatch(s.substring(i + 2, i + 6))) {
          buf.write(s.substring(i, i + 6));
          i += 6;
          continue;
        }
        // 非法转义（常见于 LaTeX \lambda、\cdot、\alpha 等）-> 双写反斜杠
        buf.write(r'\\');
        i++;
        continue;
      }
      if (ch == '"') {
        inStr = false;
        buf.write(ch);
        i++;
        continue;
      }
      if (ch == '\n') {
        buf.write(r'\n');
        i++;
        continue;
      }
      if (ch == '\r') {
        i++;
        continue;
      }
      if (ch == '\t') {
        buf.write(r'\t');
        i++;
        continue;
      }
      buf.write(ch);
      i++;
    }
    var out = buf.toString();
    // 移除对象或数组末尾多余的逗号
    out = out.replaceAll(RegExp(r',\s*([}\]])'), r'$1');
    return out;
  }

  /// 当 JSON 因超出 max_tokens 或末尾格式损坏而截断时，逐个抢救完整的题目对象
  static List<Map<String, dynamic>> _salvageQuestions(String raw) {
    final qKeyIdx = raw.indexOf('"questions"');
    final searchFrom = qKeyIdx >= 0 ? raw.indexOf('[', qKeyIdx) : 0;
    if (searchFrom < 0) return const [];

    final results = <Map<String, dynamic>>[];
    int i = searchFrom;
    final n = raw.length;
    while (i < n) {
      if (raw[i] != '{') {
        i++;
        continue;
      }
      final start = i;
      int depth = 0;
      bool inStr = false;
      bool esc = false;
      int j = start;
      for (; j < n; j++) {
        final ch = raw[j];
        if (esc) {
          esc = false;
          continue;
        }
        if (ch == '\\' && inStr) {
          esc = true;
          continue;
        }
        if (ch == '"') {
          inStr = !inStr;
          continue;
        }
        if (inStr) continue;
        if (ch == '{') {
          depth++;
        } else if (ch == '}') {
          depth--;
          if (depth == 0) break;
        }
      }
      if (depth == 0 && j < n) {
        final chunk = raw.substring(start, j + 1);
        final obj = _tryDecodeQuiz(chunk) ?? _tryDecodeQuiz(_repairJson(chunk));
        if (obj != null && obj.containsKey('stem') && obj['stem'].toString().trim().isNotEmpty) {
          results.add(obj);
        }
        i = j + 1;
      } else {
        break;
      }
    }
    return results;
  }

  static String _stripCodeFence(String raw) {
    // 剔除 <think>...</think> 思考块
    var s = raw.replaceAll(RegExp(r'<think>[\s\S]*?</think>', caseSensitive: false), '').trim();
    if (s.isEmpty) return '';
    final m = RegExp(r'```(?:json)?\s*([\s\S]*?)```', caseSensitive: false).firstMatch(s);
    if (m != null) s = m.group(1)!.trim();
    final objStart = s.indexOf('{');
    if (objStart >= 0) {
      final objEnd = s.lastIndexOf('}');
      if (objEnd > objStart) {
        return s.substring(objStart, objEnd + 1).trim();
      }
      // 即使缺少末尾 '}'（响应截断），也保留从 '{' 开始的部分供 _salvageQuestions 抢救
      return s.substring(objStart).trim();
    }
    final arrStart = s.indexOf('[');
    if (arrStart >= 0) {
      final arrEnd = s.lastIndexOf(']');
      if (arrEnd > arrStart) {
        return s.substring(arrStart, arrEnd + 1).trim();
      }
      return s.substring(arrStart).trim();
    }
    return s;
  }
}
