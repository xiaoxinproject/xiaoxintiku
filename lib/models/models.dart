import 'dart:convert';

enum QuestionType {
  singleChoice('SINGLE_CHOICE', '单选'),
  multipleChoice('MULTIPLE_CHOICE', '多选'),
  fillInTheBlank('FILL_IN_THE_BLANK', '填空'),
  shortAnswer('SHORT_ANSWER', '简答');

  final String code;
  final String label;
  const QuestionType(this.code, this.label);

  static QuestionType fromCode(String? raw) {
    final s = (raw ?? '').toUpperCase().trim();
    switch (s) {
      case 'MULTIPLE_CHOICE':
      case 'MULTI':
      case 'MULTI_CHOICE':
        return QuestionType.multipleChoice;
      case 'FILL_IN_THE_BLANK':
      case 'FILL':
      case 'BLANK':
        return QuestionType.fillInTheBlank;
      case 'SHORT_ANSWER':
      case 'ESSAY':
      case 'QA':
        return QuestionType.shortAnswer;
      default:
        return QuestionType.singleChoice;
    }
  }
}

enum StudyMode {
  sequence('sequence', '顺序刷题'),
  random('random', '随机乱序'),
  drill('drill', '强化闯关'),
  exam('exam', '模拟考试'),
  memorize('memorize', '背题模式'),
  flashcard('flashcard', '闪卡模式'),
  wrong('wrong', '错题重练'),
  due('due', '今日复习'),
  starred('starred', '只练收藏');

  final String code;
  final String label;
  const StudyMode(this.code, this.label);
}

enum OcrEngineType {
  none('none', '关闭本地 OCR（直接发给 AI）'),
  mlKit('mlkit', 'ML Kit 中文（轻量）'),
  ppOcrV6('ppocrv6', 'PP-OCRv6（高精度）');

  final String code;
  final String label;
  const OcrEngineType(this.code, this.label);

  static OcrEngineType fromCode(String? code) {
    if (code == 'none') return OcrEngineType.none;
    if (code == 'ppocrv6') return OcrEngineType.ppOcrV6;
    return OcrEngineType.mlKit;
  }
}

enum LlmProtocol {
  openai('openai', 'OpenAI 兼容'),
  anthropic('anthropic', 'Anthropic 原生'),
  responses('responses', 'OpenAI Responses'),
  gemini('gemini', 'Gemini 原生');

  final String code;
  final String label;
  const LlmProtocol(this.code, this.label);

  static LlmProtocol fromCode(String? code) {
    switch (code) {
      case 'anthropic':
        return LlmProtocol.anthropic;
      case 'responses':
        return LlmProtocol.responses;
      case 'gemini':
        return LlmProtocol.gemini;
      default:
        return LlmProtocol.openai;
    }
  }
}

/// 四态题目标记（兼容原安卓版 .xxt v2 容器）
class FourStateFlags {
  final bool mastered;
  final bool favorite;
  final bool important;
  final bool slashed;

  const FourStateFlags({
    this.mastered = false,
    this.favorite = false,
    this.important = false,
    this.slashed = false,
  });

  FourStateFlags copyWith({
    bool? mastered,
    bool? favorite,
    bool? important,
    bool? slashed,
  }) =>
      FourStateFlags(
        mastered: mastered ?? this.mastered,
        favorite: favorite ?? this.favorite,
        important: important ?? this.important,
        slashed: slashed ?? this.slashed,
      );

  Map<String, dynamic> toJson() => {
        'mastered': mastered,
        'favorite': favorite,
        'important': important,
        'slashed': slashed,
      };

  factory FourStateFlags.fromJson(Map<String, dynamic>? json) {
    if (json == null) return const FourStateFlags();
    return FourStateFlags(
      mastered: json['mastered'] == true,
      favorite: json['favorite'] == true,
      important: json['important'] == true,
      slashed: json['slashed'] == true,
    );
  }
}

/// FSRS v4.5 状态
class FsrsState {
  final double s; // Stability (days)
  final double d; // Difficulty (1..10)
  final int reps;
  final int lapses;
  final int lastReview; // epoch ms
  final String state; // 'new' | 'learning' | 'review' | 'relearning'

  const FsrsState({
    required this.s,
    required this.d,
    this.reps = 0,
    this.lapses = 0,
    this.lastReview = 0,
    this.state = 'review',
  });

  Map<String, dynamic> toJson() => {
        's': s,
        'd': d,
        'reps': reps,
        'lapses': lapses,
        'lastReview': lastReview,
        'state': state,
      };

  factory FsrsState.fromJson(Map<String, dynamic>? json) {
    if (json == null) {
      return const FsrsState(s: 0.4, d: 4.93, state: 'new');
    }
    return FsrsState(
      s: (json['s'] as num?)?.toDouble() ?? 0.4,
      d: (json['d'] as num?)?.toDouble() ?? 4.93,
      reps: (json['reps'] as num?)?.toInt() ?? 0,
      lapses: (json['lapses'] as num?)?.toInt() ?? 0,
      lastReview: (json['lastReview'] as num?)?.toInt() ?? 0,
      state: (json['state'] as String?) ?? 'review',
    );
  }
}

class FsrsConfig {
  final double desiredRetention;
  final int maxInterval;
  final int leechThreshold;
  final String examDate; // YYYY-MM-DD

  const FsrsConfig({
    this.desiredRetention = 0.90,
    this.maxInterval = 365,
    this.leechThreshold = 4,
    this.examDate = '',
  });

  FsrsConfig copyWith({
    double? desiredRetention,
    int? maxInterval,
    int? leechThreshold,
    String? examDate,
  }) =>
      FsrsConfig(
        desiredRetention: desiredRetention ?? this.desiredRetention,
        maxInterval: maxInterval ?? this.maxInterval,
        leechThreshold: leechThreshold ?? this.leechThreshold,
        examDate: examDate ?? this.examDate,
      );

  Map<String, dynamic> toJson() => {
        'desiredRetention': desiredRetention,
        'maxInterval': maxInterval,
        'leechThreshold': leechThreshold,
        'examDate': examDate,
      };

  factory FsrsConfig.fromJson(Map<String, dynamic>? json) {
    if (json == null) return const FsrsConfig();
    return FsrsConfig(
      desiredRetention: (json['desiredRetention'] as num?)?.toDouble() ?? 0.90,
      maxInterval: (json['maxInterval'] as num?)?.toInt() ?? 365,
      leechThreshold: (json['leechThreshold'] as num?)?.toInt() ?? 4,
      examDate: (json['examDate'] as String?) ?? '',
    );
  }
}

class Question {
  final String id;
  final QuestionType type;
  final String stem;
  final List<String> options;
  final List<int> answerIndices;
  final List<String> correctAnswers;
  final String explanation;
  final List<String> keywords;
  final String chapter;
  final List<String> tags;
  final String note;
  final List<String> images;
  final FourStateFlags flags;

  const Question({
    required this.id,
    required this.type,
    required this.stem,
    this.options = const [],
    this.answerIndices = const [],
    this.correctAnswers = const [],
    this.explanation = '',
    this.keywords = const [],
    this.chapter = '',
    this.tags = const [],
    this.note = '',
    this.images = const [],
    this.flags = const FourStateFlags(),
  });

  Question copyWith({
    String? id,
    QuestionType? type,
    String? stem,
    List<String>? options,
    List<int>? answerIndices,
    List<String>? correctAnswers,
    String? explanation,
    List<String>? keywords,
    String? chapter,
    List<String>? tags,
    String? note,
    List<String>? images,
    FourStateFlags? flags,
  }) =>
      Question(
        id: id ?? this.id,
        type: type ?? this.type,
        stem: stem ?? this.stem,
        options: options ?? this.options,
        answerIndices: answerIndices ?? this.answerIndices,
        correctAnswers: correctAnswers ?? this.correctAnswers,
        explanation: explanation ?? this.explanation,
        keywords: keywords ?? this.keywords,
        chapter: chapter ?? this.chapter,
        tags: tags ?? this.tags,
        note: note ?? this.note,
        images: images ?? this.images,
        flags: flags ?? this.flags,
      );

  bool get isStarred => flags.favorite;

  Map<String, dynamic> toJson() => {
        'id': id,
        'type': type.code,
        'stem': stem,
        'options': options,
        'answerIndices': answerIndices,
        'correctAnswers': correctAnswers,
        'explanation': explanation,
        'keywords': keywords,
        'chapter': chapter,
        'tags': tags,
        'note': note,
        'images': images,
        'flags': flags.toJson(),
      };

  factory Question.fromJson(Map<String, dynamic> json) {
    final type = QuestionType.fromCode(json['type'] as String?);
    final rawOpts = json['options'] as List<dynamic>? ?? const [];
    final rawIdx = (json['answerIndices'] ?? json['correctOptionIndices']) as List<dynamic>? ?? const [];
    final rawAnsField = json['correctAnswers'];
    final rawAns = rawAnsField is List
        ? rawAnsField
        : (rawAnsField != null && rawAnsField.toString().trim().isNotEmpty
            ? [rawAnsField]
            : const <dynamic>[]);
    final rawKw = json['keywords'] as List<dynamic>? ?? const [];
    final rawTags = json['tags'] as List<dynamic>? ?? const [];
    final rawImgs = json['images'] as List<dynamic>? ?? const [];

    List<int> parsedIdx = rawIdx
        .map((e) => e is num ? e.toInt() : int.tryParse(e.toString()) ?? -1)
        .where((e) => e >= 0)
        .toList();

    // 兼容小程序 answerIndex / correctOptionIndex 字段
    if (parsedIdx.isEmpty) {
      final singleIdx = json['answerIndex'] ?? json['correctOptionIndex'];
      if (singleIdx is num) {
        parsedIdx = [singleIdx.toInt()];
      } else if (singleIdx != null) {
        final parsed = int.tryParse(singleIdx.toString());
        if (parsed != null && parsed >= 0) parsedIdx = [parsed];
      }
    }

    // 兼容字母格式答案（如 answer: "B" / "AB" / ["A","C"] / correctAnswers: ["B"] 或选项原文匹配）
    if (parsedIdx.isEmpty && rawOpts.isNotEmpty) {
      final candidateStrings = <String>[
        ...rawAns.map((e) => e.toString().trim()),
        if (json['answer'] != null) json['answer'].toString().trim(),
        if (json['correctAnswer'] != null) json['correctAnswer'].toString().trim(),
      ].where((s) => s.isNotEmpty).toList();
      final optStrings = rawOpts.map((e) => e.toString().trim()).toList();
      final resolved = <int>{};
      for (final raw in candidateStrings) {
        final upper = raw.toUpperCase();
        // 纯选项字母（支持 "B" / "A,C" / "AB" / "A、B"）
        final lettersOnly = upper.replaceAll(RegExp(r'[,，、;；\s]+'), '');
        if (lettersOnly.isNotEmpty &&
            RegExp(r'^[A-Z]+$').hasMatch(lettersOnly) &&
            lettersOnly.length <= optStrings.length) {
          var allValid = true;
          final temp = <int>[];
          for (var i = 0; i < lettersOnly.length; i++) {
            final idx = lettersOnly.codeUnitAt(i) - 65;
            if (idx >= 0 && idx < optStrings.length) {
              temp.add(idx);
            } else {
              allValid = false;
            }
          }
          if (allValid && temp.isNotEmpty) {
            resolved.addAll(temp);
            continue;
          }
        }
        // 精确匹配选项文本
        final matchIdx = optStrings.indexWhere((o) => o == raw || o.toLowerCase() == raw.toLowerCase());
        if (matchIdx >= 0) {
          resolved.add(matchIdx);
        }
      }
      if (resolved.isNotEmpty) {
        parsedIdx = resolved.toList()..sort();
      }
    }

    return Question(
      id: (json['id'] as String?) ??
          'q_${DateTime.now().microsecondsSinceEpoch}_${json['stem'].hashCode}',
      type: type,
      stem: (json['stem'] ?? json['question'] ?? '').toString(),
      options: rawOpts.map((e) => e.toString()).toList(),
      answerIndices: parsedIdx,
      correctAnswers: rawAns.map((e) => e.toString()).toList(),
      explanation: (json['explanation'] ?? json['analysis'] ?? '').toString(),
      keywords: rawKw.map((e) => e.toString()).toList(),
      chapter: (json['chapter'] ?? '').toString(),
      tags: rawTags.map((e) => e.toString()).toList(),
      note: (json['note'] ?? '').toString(),
      images: rawImgs.map((e) => e.toString()).toList(),
      flags: json['flags'] is Map<String, dynamic>
          ? FourStateFlags.fromJson(json['flags'] as Map<String, dynamic>)
          : FourStateFlags(favorite: json['starred'] == true),
    );
  }
}

class QuestionBank {
  final String id;
  final String title;
  final String description;
  final String summaryMarkdown;
  final String setId;
  final int createdAt;
  final int updatedAt;
  final List<Question> questions;

  const QuestionBank({
    required this.id,
    required this.title,
    this.description = '',
    this.summaryMarkdown = '',
    this.setId = '',
    required this.createdAt,
    required this.updatedAt,
    this.questions = const [],
  });

  QuestionBank copyWith({
    String? id,
    String? title,
    String? description,
    String? summaryMarkdown,
    String? setId,
    int? createdAt,
    int? updatedAt,
    List<Question>? questions,
  }) =>
      QuestionBank(
        id: id ?? this.id,
        title: title ?? this.title,
        description: description ?? this.description,
        summaryMarkdown: summaryMarkdown ?? this.summaryMarkdown,
        setId: setId ?? this.setId,
        createdAt: createdAt ?? this.createdAt,
        updatedAt: updatedAt ?? this.updatedAt,
        questions: questions ?? this.questions,
      );

  List<String> get chapters {
    final s = <String>{};
    for (final q in questions) {
      if (q.chapter.trim().isNotEmpty) s.add(q.chapter.trim());
    }
    return s.toList()..sort();
  }

  List<String> get tags {
    final s = <String>{};
    for (final q in questions) {
      for (final t in q.tags) {
        if (t.trim().isNotEmpty) s.add(t.trim());
      }
    }
    return s.toList()..sort();
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'title': title,
        'description': description,
        'summaryMarkdown': summaryMarkdown,
        'setId': setId,
        'createdAt': createdAt,
        'updatedAt': updatedAt,
        'questions': questions.map((q) => q.toJson()).toList(),
      };

  factory QuestionBank.fromJson(Map<String, dynamic> json) {
    final now = DateTime.now().millisecondsSinceEpoch;
    final rawQ = json['questions'] as List<dynamic>? ?? const [];
    return QuestionBank(
      id: (json['id'] as String?) ?? 'bank_${now}_${json['title'].hashCode}',
      title: (json['title'] ?? json['name'] ?? '未命名题库').toString(),
      description: (json['description'] ?? '').toString(),
      summaryMarkdown: (json['summaryMarkdown'] ?? json['summary'] ?? '').toString(),
      setId: (json['setId'] ?? '').toString(),
      createdAt: (json['createdAt'] as num?)?.toInt() ?? now,
      updatedAt: (json['updatedAt'] as num?)?.toInt() ?? now,
      questions: rawQ
          .whereType<Map>()
          .map((e) => Question.fromJson(Map<String, dynamic>.from(e)))
          .toList(),
    );
  }
}

class BankSet {
  final String id;
  final String name;
  final int createdAt;

  const BankSet({
    required this.id,
    required this.name,
    required this.createdAt,
  });

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'createdAt': createdAt,
      };

  factory BankSet.fromJson(Map<String, dynamic> json) => BankSet(
        id: (json['id'] as String?) ?? 'set_${DateTime.now().millisecondsSinceEpoch}',
        name: (json['name'] ?? '默认分组').toString(),
        createdAt: (json['createdAt'] as num?)?.toInt() ??
            DateTime.now().millisecondsSinceEpoch,
      );
}

class WrongItem {
  final String bankId;
  final String questionId;
  final int wrongCount;
  final int correctStreak;
  final int lapses;
  final bool mastered;
  final int lastWrongAt;
  final int nextReviewAt;
  final int intervalDays;
  final FsrsState fsrs;
  final bool isLeech;

  const WrongItem({
    required this.bankId,
    required this.questionId,
    this.wrongCount = 1,
    this.correctStreak = 0,
    this.lapses = 0,
    this.mastered = false,
    required this.lastWrongAt,
    required this.nextReviewAt,
    this.intervalDays = 1,
    required this.fsrs,
    this.isLeech = false,
  });

  String get key => '$bankId::$questionId';

  WrongItem copyWith({
    int? wrongCount,
    int? correctStreak,
    int? lapses,
    bool? mastered,
    int? lastWrongAt,
    int? nextReviewAt,
    int? intervalDays,
    FsrsState? fsrs,
    bool? isLeech,
  }) =>
      WrongItem(
        bankId: bankId,
        questionId: questionId,
        wrongCount: wrongCount ?? this.wrongCount,
        correctStreak: correctStreak ?? this.correctStreak,
        lapses: lapses ?? this.lapses,
        mastered: mastered ?? this.mastered,
        lastWrongAt: lastWrongAt ?? this.lastWrongAt,
        nextReviewAt: nextReviewAt ?? this.nextReviewAt,
        intervalDays: intervalDays ?? this.intervalDays,
        fsrs: fsrs ?? this.fsrs,
        isLeech: isLeech ?? this.isLeech,
      );

  Map<String, dynamic> toJson() => {
        'bankId': bankId,
        'questionId': questionId,
        'wrongCount': wrongCount,
        'correctStreak': correctStreak,
        'lapses': lapses,
        'mastered': mastered,
        'lastWrongAt': lastWrongAt,
        'nextReviewAt': nextReviewAt,
        'intervalDays': intervalDays,
        'fsrs': fsrs.toJson(),
        'isLeech': isLeech,
      };

  factory WrongItem.fromJson(Map<String, dynamic> json) {
    final now = DateTime.now().millisecondsSinceEpoch;
    return WrongItem(
      bankId: (json['bankId'] ?? '').toString(),
      questionId: (json['questionId'] ?? '').toString(),
      wrongCount: (json['wrongCount'] as num?)?.toInt() ?? 1,
      correctStreak: (json['correctStreak'] as num?)?.toInt() ?? 0,
      lapses: (json['lapses'] as num?)?.toInt() ?? 0,
      mastered: json['mastered'] == true,
      lastWrongAt: (json['lastWrongAt'] as num?)?.toInt() ?? now,
      nextReviewAt: (json['nextReviewAt'] as num?)?.toInt() ?? now,
      intervalDays: (json['intervalDays'] as num?)?.toInt() ?? 1,
      fsrs: FsrsState.fromJson(
        json['fsrs'] is Map ? Map<String, dynamic>.from(json['fsrs'] as Map) : null,
      ),
      isLeech: json['isLeech'] == true,
    );
  }
}

class PracticeRecord {
  final String id;
  final String bankId;
  final String bankTitle;
  final StudyMode mode;
  final int total;
  final int correct;
  final int durationSeconds;
  final int finishedAt;

  const PracticeRecord({
    required this.id,
    required this.bankId,
    required this.bankTitle,
    required this.mode,
    required this.total,
    required this.correct,
    required this.durationSeconds,
    required this.finishedAt,
  });

  double get accuracy => total == 0 ? 0 : correct / total;
  double get scorePercent => (accuracy * 1000).round() / 10;

  Map<String, dynamic> toJson() => {
        'id': id,
        'bankId': bankId,
        'bankTitle': bankTitle,
        'mode': mode.code,
        'total': total,
        'correct': correct,
        'durationSeconds': durationSeconds,
        'finishedAt': finishedAt,
      };

  factory PracticeRecord.fromJson(Map<String, dynamic> json) => PracticeRecord(
        id: (json['id'] as String?) ?? 'rec_${DateTime.now().millisecondsSinceEpoch}',
        bankId: (json['bankId'] ?? '').toString(),
        bankTitle: (json['bankTitle'] ?? '').toString(),
        mode: StudyMode.values.firstWhere(
          (m) => m.code == json['mode'],
          orElse: () => StudyMode.sequence,
        ),
        total: (json['total'] as num?)?.toInt() ?? 0,
        correct: (json['correct'] as num?)?.toInt() ?? 0,
        durationSeconds: (json['durationSeconds'] as num?)?.toInt() ?? 0,
        finishedAt: (json['finishedAt'] as num?)?.toInt() ??
            DateTime.now().millisecondsSinceEpoch,
      );
}

class LlmProvider {
  final String id;
  final String name;
  final LlmProtocol protocol;
  final String baseUrl;
  final String apiKey;
  final String model;
  final List<String> models;
  final Map<String, Map<String, double>> modelPrices; // model -> {input, cacheRead, output}
  final String reasoningEffort; // '' | 'low' | 'medium' | 'high'
  final double inputPricePerMillion;
  final double outputPricePerMillion;
  final double cacheReadPricePerMillion;

  const LlmProvider({
    required this.id,
    required this.name,
    required this.protocol,
    required this.baseUrl,
    this.apiKey = '',
    required this.model,
    this.models = const [],
    this.modelPrices = const {},
    this.reasoningEffort = '',
    this.inputPricePerMillion = 0.0,
    this.outputPricePerMillion = 0.0,
    this.cacheReadPricePerMillion = 0.0,
  });

  List<String> get allModels {
    final out = <String>[];
    for (final m in models) {
      final t = m.trim();
      if (t.isNotEmpty && !out.contains(t)) out.add(t);
    }
    final cur = model.trim();
    if (cur.isNotEmpty && !out.contains(cur)) out.insert(0, cur);
    return out;
  }

  Map<String, double> priceFor(String modelName) {
    final specific = modelPrices[modelName];
    if (specific != null) {
      return {
        'input': specific['input'] ?? inputPricePerMillion,
        'cacheRead': specific['cacheRead'] ?? cacheReadPricePerMillion,
        'output': specific['output'] ?? outputPricePerMillion,
      };
    }
    return {
      'input': inputPricePerMillion,
      'cacheRead': cacheReadPricePerMillion,
      'output': outputPricePerMillion,
    };
  }

  LlmProvider copyWith({
    String? id,
    String? name,
    LlmProtocol? protocol,
    String? baseUrl,
    String? apiKey,
    String? model,
    List<String>? models,
    Map<String, Map<String, double>>? modelPrices,
    String? reasoningEffort,
    double? inputPricePerMillion,
    double? outputPricePerMillion,
    double? cacheReadPricePerMillion,
  }) =>
      LlmProvider(
        id: id ?? this.id,
        name: name ?? this.name,
        protocol: protocol ?? this.protocol,
        baseUrl: baseUrl ?? this.baseUrl,
        apiKey: apiKey ?? this.apiKey,
        model: model ?? this.model,
        models: models ?? this.models,
        modelPrices: modelPrices ?? this.modelPrices,
        reasoningEffort: reasoningEffort ?? this.reasoningEffort,
        inputPricePerMillion: inputPricePerMillion ?? this.inputPricePerMillion,
        outputPricePerMillion: outputPricePerMillion ?? this.outputPricePerMillion,
        cacheReadPricePerMillion:
            cacheReadPricePerMillion ?? this.cacheReadPricePerMillion,
      );

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'protocol': protocol.code,
        'baseUrl': baseUrl,
        'apiKey': apiKey,
        'model': model,
        'models': allModels,
        'modelPrices': modelPrices,
        'reasoningEffort': reasoningEffort,
        'inputPricePerMillion': inputPricePerMillion,
        'outputPricePerMillion': outputPricePerMillion,
        'cacheReadPricePerMillion': cacheReadPricePerMillion,
      };

  factory LlmProvider.fromJson(Map<String, dynamic> json) {
    final modelStr = (json['model'] ?? '').toString();
    final rawModels = json['models'];
    final parsedModels = <String>[];
    if (rawModels is List) {
      for (final e in rawModels) {
        final s = e.toString().trim();
        if (s.isNotEmpty && !parsedModels.contains(s)) parsedModels.add(s);
      }
    }
    if (modelStr.trim().isNotEmpty && !parsedModels.contains(modelStr.trim())) {
      parsedModels.insert(0, modelStr.trim());
    }
    final parsedPrices = <String, Map<String, double>>{};
    final rawPrices = json['modelPrices'];
    if (rawPrices is Map) {
      rawPrices.forEach((k, v) {
        if (v is Map) {
          parsedPrices[k.toString()] = {
            'input': (v['input'] as num?)?.toDouble() ?? 0.0,
            'cacheRead': (v['cacheRead'] as num?)?.toDouble() ?? 0.0,
            'output': (v['output'] as num?)?.toDouble() ?? 0.0,
          };
        }
      });
    }
    return LlmProvider(
      id: (json['id'] as String?) ?? 'llm_${DateTime.now().millisecondsSinceEpoch}',
      name: (json['name'] ?? '自定义服务商').toString(),
      protocol: LlmProtocol.fromCode(json['protocol'] as String?),
      baseUrl: (json['baseUrl'] ?? '').toString(),
      apiKey: (json['apiKey'] ?? '').toString(),
      model: modelStr.isNotEmpty ? modelStr : (parsedModels.isNotEmpty ? parsedModels.first : ''),
      models: parsedModels,
      modelPrices: parsedPrices,
      reasoningEffort: (json['reasoningEffort'] ?? '').toString(),
      inputPricePerMillion:
          (json['inputPricePerMillion'] as num?)?.toDouble() ?? 0.0,
      outputPricePerMillion:
          (json['outputPricePerMillion'] as num?)?.toDouble() ?? 0.0,
      cacheReadPricePerMillion:
          (json['cacheReadPricePerMillion'] as num?)?.toDouble() ?? 0.0,
    );
  }

  static List<LlmProvider> defaultTemplates() => const [
        LlmProvider(
          id: 'tpl_deepseek',
          name: 'DeepSeek',
          protocol: LlmProtocol.openai,
          baseUrl: 'https://api.deepseek.com/v1',
          model: 'deepseek-chat',
          inputPricePerMillion: 2.0,
          outputPricePerMillion: 8.0,
          cacheReadPricePerMillion: 0.5,
        ),
        LlmProvider(
          id: 'tpl_gemini',
          name: 'Gemini 原生',
          protocol: LlmProtocol.gemini,
          baseUrl: 'https://generativelanguage.googleapis.com',
          model: 'gemini-2.5-flash',
          inputPricePerMillion: 0.3,
          outputPricePerMillion: 2.5,
          cacheReadPricePerMillion: 0.075,
        ),
        LlmProvider(
          id: 'tpl_qwen',
          name: '通义千问',
          protocol: LlmProtocol.openai,
          baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
          model: 'qwen-plus',
          inputPricePerMillion: 0.8,
          outputPricePerMillion: 2.0,
          cacheReadPricePerMillion: 0.2,
        ),
      ];
}

class UsageLog {
  final int timestamp;
  final String providerId;
  final String model;
  final int promptTokens;
  final int completionTokens;
  final int cachedTokens;
  final double costCny;

  const UsageLog({
    required this.timestamp,
    required this.providerId,
    required this.model,
    required this.promptTokens,
    required this.completionTokens,
    this.cachedTokens = 0,
    required this.costCny,
  });

  int get totalTokens => promptTokens + completionTokens;

  Map<String, dynamic> toJson() => {
        'timestamp': timestamp,
        'providerId': providerId,
        'model': model,
        'promptTokens': promptTokens,
        'completionTokens': completionTokens,
        'cachedTokens': cachedTokens,
        'costCny': costCny,
      };

  factory UsageLog.fromJson(Map<String, dynamic> json) => UsageLog(
        timestamp: (json['timestamp'] as num?)?.toInt() ?? 0,
        providerId: (json['providerId'] ?? '').toString(),
        model: (json['model'] ?? '').toString(),
        promptTokens: (json['promptTokens'] as num?)?.toInt() ?? 0,
        completionTokens: (json['completionTokens'] as num?)?.toInt() ?? 0,
        cachedTokens: (json['cachedTokens'] as num?)?.toInt() ?? 0,
        costCny: (json['costCny'] as num?)?.toDouble() ?? 0.0,
      );
}

class WebDavConfig {
  final String serverUrl;
  final String username;
  final String password;
  final String remoteDir;
  final bool autoSync;
  final int intervalHours; // 1 / 6 / 12 / 24
  final int lastSyncAt;

  const WebDavConfig({
    this.serverUrl = 'https://dav.jianguoyun.com/dav/',
    this.username = '',
    this.password = '',
    this.remoteDir = 'xiaoxintiku',
    this.autoSync = false,
    this.intervalHours = 12,
    this.lastSyncAt = 0,
  });

  bool get isConfigured =>
      serverUrl.trim().isNotEmpty &&
      username.trim().isNotEmpty &&
      password.trim().isNotEmpty;

  WebDavConfig copyWith({
    String? serverUrl,
    String? username,
    String? password,
    String? remoteDir,
    bool? autoSync,
    int? intervalHours,
    int? lastSyncAt,
  }) =>
      WebDavConfig(
        serverUrl: serverUrl ?? this.serverUrl,
        username: username ?? this.username,
        password: password ?? this.password,
        remoteDir: remoteDir ?? this.remoteDir,
        autoSync: autoSync ?? this.autoSync,
        intervalHours: intervalHours ?? this.intervalHours,
        lastSyncAt: lastSyncAt ?? this.lastSyncAt,
      );

  Map<String, dynamic> toJson() => {
        'serverUrl': serverUrl,
        'username': username,
        'password': password,
        'remoteDir': remoteDir,
        'autoSync': autoSync,
        'intervalHours': intervalHours,
        'lastSyncAt': lastSyncAt,
      };

  factory WebDavConfig.fromJson(Map<String, dynamic>? json) {
    if (json == null) return const WebDavConfig();
    return WebDavConfig(
      serverUrl: (json['serverUrl'] ?? 'https://dav.jianguoyun.com/dav/').toString(),
      username: (json['username'] ?? '').toString(),
      password: (json['password'] ?? '').toString(),
      remoteDir: (json['remoteDir'] ?? 'xiaoxintiku').toString(),
      autoSync: json['autoSync'] == true,
      intervalHours: (json['intervalHours'] as num?)?.toInt() ?? 12,
      lastSyncAt: (json['lastSyncAt'] as num?)?.toInt() ?? 0,
    );
  }
}

class XxtManifest {
  final int formatVersion;
  final String appVersion;
  final int dbVersion;
  final int exportedAt;
  final String dataSha256;
  final String imageSha256;
  final int bankCount;
  final int questionCount;

  const XxtManifest({
    this.formatVersion = 2,
    this.appVersion = '3.1.0',
    this.dbVersion = 2,
    required this.exportedAt,
    required this.dataSha256,
    this.imageSha256 = '',
    required this.bankCount,
    required this.questionCount,
  });

  Map<String, dynamic> toJson() => {
        'formatVersion': formatVersion,
        'appVersion': appVersion,
        'dbVersion': dbVersion,
        'exportedAt': exportedAt,
        'dataSha256': dataSha256,
        'imageSha256': imageSha256,
        'bankCount': bankCount,
        'questionCount': questionCount,
      };

  String toPrettyJson() => const JsonEncoder.withIndent('  ').convert(toJson());

  factory XxtManifest.fromJson(Map<String, dynamic> json) => XxtManifest(
        formatVersion: (json['formatVersion'] as num?)?.toInt() ?? 2,
        appVersion: (json['appVersion'] ?? '2.1.0').toString(),
        dbVersion: (json['dbVersion'] as num?)?.toInt() ?? 2,
        exportedAt: (json['exportedAt'] as num?)?.toInt() ?? 0,
        dataSha256: (json['dataSha256'] ?? '').toString(),
        imageSha256: (json['imageSha256'] ?? '').toString(),
        bankCount: (json['bankCount'] as num?)?.toInt() ?? 0,
        questionCount: (json['questionCount'] as num?)?.toInt() ?? 0,
      );
}

class AppSettings {
  final String themeKey; // default|paper|sage|rose|obsidian|dark
  final String surfaceMode; // normal|frosted|liquid
  final int fontScale; // 85..125
  final int dailyGoal;
  final bool shuffleOptions;
  final String priorityOrder; // default|wrong|starred
  final OcrEngineType ocrEngine;
  final FsrsConfig fsrs;
  final String activeProviderId;
  final WebDavConfig webDav;

  const AppSettings({
    this.themeKey = 'default',
    this.surfaceMode = 'liquid',
    this.fontScale = 100,
    this.dailyGoal = 30,
    this.shuffleOptions = false,
    this.priorityOrder = 'default',
    this.ocrEngine = OcrEngineType.mlKit,
    this.fsrs = const FsrsConfig(),
    this.activeProviderId = 'tpl_deepseek',
    this.webDav = const WebDavConfig(),
  });

  AppSettings copyWith({
    String? themeKey,
    String? surfaceMode,
    int? fontScale,
    int? dailyGoal,
    bool? shuffleOptions,
    String? priorityOrder,
    OcrEngineType? ocrEngine,
    FsrsConfig? fsrs,
    String? activeProviderId,
    WebDavConfig? webDav,
  }) =>
      AppSettings(
        themeKey: themeKey ?? this.themeKey,
        surfaceMode: surfaceMode ?? this.surfaceMode,
        fontScale: fontScale ?? this.fontScale,
        dailyGoal: dailyGoal ?? this.dailyGoal,
        shuffleOptions: shuffleOptions ?? this.shuffleOptions,
        priorityOrder: priorityOrder ?? this.priorityOrder,
        ocrEngine: ocrEngine ?? this.ocrEngine,
        fsrs: fsrs ?? this.fsrs,
        activeProviderId: activeProviderId ?? this.activeProviderId,
        webDav: webDav ?? this.webDav,
      );

  Map<String, dynamic> toJson() => {
        'themeKey': themeKey,
        'surfaceMode': surfaceMode,
        'fontScale': fontScale,
        'dailyGoal': dailyGoal,
        'shuffleOptions': shuffleOptions,
        'priorityOrder': priorityOrder,
        'ocrEngine': ocrEngine.code,
        'fsrs': fsrs.toJson(),
        'activeProviderId': activeProviderId,
        'webDav': webDav.toJson(),
      };

  factory AppSettings.fromJson(Map<String, dynamic>? json) {
    if (json == null) return const AppSettings();
    return AppSettings(
      themeKey: (json['themeKey'] ?? 'default').toString(),
      surfaceMode: (json['surfaceMode'] ?? 'liquid').toString(),
      fontScale: ((json['fontScale'] as num?)?.toInt() ?? 100).clamp(85, 125),
      dailyGoal: ((json['dailyGoal'] as num?)?.toInt() ?? 30).clamp(5, 500),
      shuffleOptions: json['shuffleOptions'] == true,
      priorityOrder: (json['priorityOrder'] ?? 'default').toString(),
      ocrEngine: OcrEngineType.fromCode(json['ocrEngine'] as String?),
      fsrs: FsrsConfig.fromJson(
        json['fsrs'] is Map ? Map<String, dynamic>.from(json['fsrs'] as Map) : null,
      ),
      activeProviderId: (json['activeProviderId'] ?? 'tpl_deepseek').toString(),
      webDav: WebDavConfig.fromJson(
        json['webDav'] is Map
            ? Map<String, dynamic>.from(json['webDav'] as Map)
            : null,
      ),
    );
  }
}
