import 'dart:convert';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/models.dart';

/// 错题根因分类
enum ErrorRootCause {
  conceptConfusion('concept', '概念混淆'),
  formulaError('formula', '公式记错'),
  careless('careless', '审题粗心'),
  calculation('calc', '计算失误');

  final String code;
  final String label;
  const ErrorRootCause(this.code, this.label);

  static ErrorRootCause fromCode(String? code) {
    return ErrorRootCause.values.firstWhere(
      (e) => e.code == code,
      orElse: () => ErrorRootCause.conceptConfusion,
    );
  }
}

class DiagnosisEntry {
  final String key; // bankId::questionId
  final String bankId;
  final String questionId;
  final String chapter;
  final ErrorRootCause cause;
  final int lapses;
  final bool manualOverride;

  const DiagnosisEntry({
    required this.key,
    required this.bankId,
    required this.questionId,
    required this.chapter,
    required this.cause,
    required this.lapses,
    this.manualOverride = false,
  });
}

class DiagnosisReport {
  final List<DiagnosisEntry> entries;
  final Map<ErrorRootCause, int> causeCounts;
  final Map<String, Map<ErrorRootCause, int>> chapterMatrix;
  final List<String> weakChapters;

  const DiagnosisReport({
    required this.entries,
    required this.causeCounts,
    required this.chapterMatrix,
    required this.weakChapters,
  });
}

/// 错题根因图谱与薄弱知识点诊断服务（支持自动启发式归因 + 用户手动修正）
class ErrorDiagnosisService {
  static const String _prefsKey = 'xxt_error_root_causes_v1';

  static Future<Map<String, ErrorRootCause>> loadOverrides() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_prefsKey);
    if (raw == null || raw.isEmpty) return {};
    try {
      final map = jsonDecode(raw) as Map<String, dynamic>;
      return map.map((k, v) => MapEntry(k, ErrorRootCause.fromCode(v?.toString())));
    } catch (_) {
      return {};
    }
  }

  static Future<void> saveOverride(String wrongKey, ErrorRootCause cause) async {
    final all = await loadOverrides();
    all[wrongKey] = cause;
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(
      _prefsKey,
      jsonEncode(all.map((k, v) => MapEntry(k, v.code))),
    );
  }

  /// 基于题干特征与错题次数推断默认根因
  static ErrorRootCause inferCause(Question? q, WrongItem wrong) {
    if (q == null) return ErrorRootCause.conceptConfusion;
    final text = '${q.stem} ${q.explanation}'.toLowerCase();
    final hasFormula = RegExp(r'[=+\-*/^√∫∑π]|\\frac|\\sqrt|公式|方程|定律').hasMatch(text);
    final hasNumberCalc = RegExp(r'\d+(\.\d+)?\s*(m|cm|mm|kg|n|pa|kpa|mpa|j|kj|w|kw|v|a|hz|%|℃|k)').hasMatch(text);
    if (hasNumberCalc && wrong.lapses >= 1) {
      return ErrorRootCause.calculation;
    }
    if (hasFormula) {
      return ErrorRootCause.formulaError;
    }
    if (q.stem.contains('不正确') ||
        q.stem.contains('错误') ||
        q.stem.contains('除了') ||
        q.stem.contains('不属于') ||
        q.stem.contains('并非') ||
        q.type == QuestionType.multipleChoice) {
      return ErrorRootCause.careless;
    }
    return ErrorRootCause.conceptConfusion;
  }

  static DiagnosisReport buildReport({
    required List<QuestionBank> banks,
    required Map<String, WrongItem> wrongItems,
    required Map<String, ErrorRootCause> overrides,
  }) {
    final bankById = {for (final b in banks) b.id: b};
    final entries = <DiagnosisEntry>[];
    final causeCounts = {for (final c in ErrorRootCause.values) c: 0};
    final chapterMatrix = <String, Map<ErrorRootCause, int>>{};
    final chapterTotal = <String, int>{};

    for (final w in wrongItems.values) {
      if (w.mastered) continue;
      final bank = bankById[w.bankId];
      Question? q;
      if (bank != null) {
        final match = bank.questions.where((x) => x.id == w.questionId);
        if (match.isNotEmpty) q = match.first;
      }
      final chapter = (q != null && q.chapter.trim().isNotEmpty)
          ? q.chapter.trim()
          : (bank?.title ?? '未分类');
      final key = '${w.bankId}::${w.questionId}';
      final manual = overrides.containsKey(key);
      final cause = manual ? overrides[key]! : inferCause(q, w);

      entries.add(DiagnosisEntry(
        key: key,
        bankId: w.bankId,
        questionId: w.questionId,
        chapter: chapter,
        cause: cause,
        lapses: w.fsrs.lapses,
        manualOverride: manual,
      ));
      causeCounts[cause] = (causeCounts[cause] ?? 0) + 1;
      chapterMatrix.putIfAbsent(
        chapter,
        () => {for (final c in ErrorRootCause.values) c: 0},
      );
      chapterMatrix[chapter]![cause] = (chapterMatrix[chapter]![cause] ?? 0) + 1;
      chapterTotal[chapter] = (chapterTotal[chapter] ?? 0) + 1;
    }

    final weakChapters = chapterTotal.keys.toList()
      ..sort((a, b) => (chapterTotal[b] ?? 0).compareTo(chapterTotal[a] ?? 0));

    return DiagnosisReport(
      entries: entries,
      causeCounts: causeCounts,
      chapterMatrix: chapterMatrix,
      weakChapters: weakChapters,
    );
  }
}
