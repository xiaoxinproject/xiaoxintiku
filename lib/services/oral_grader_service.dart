import '../models/models.dart';

class OralGradeResult {
  final int scorePercent; // 0..100
  final List<String> hitKeywords;
  final List<String> missedKeywords;
  final bool passed; // >= 60%

  const OralGradeResult({
    required this.scorePercent,
    required this.hitKeywords,
    required this.missedKeywords,
    required this.passed,
  });
}

/// 纯本地口述/简答踩点评分引擎（兼容语音输入法听写与手动输入）
class OralGraderService {
  static String _normalize(String s) {
    return s
        .toLowerCase()
        .replaceAll(RegExp(r'[\s，。、；：！？,.;:!?（）()【】\[\]“”"'']'), '');
  }

  /// 提取标准答案的采分点（优先使用 keywords，其次按标点切分 correctAnswers）
  static List<String> extractScoringPoints(Question q) {
    final explicit = q.keywords
        .map((k) => k.trim())
        .where((k) => k.isNotEmpty)
        .toSet()
        .toList();
    if (explicit.isNotEmpty) return explicit;

    final raw = q.correctAnswers.join('；');
    final parts = raw
        .split(RegExp(r'[，。；、\n,.;]+'))
        .map((s) => s.trim())
        .where((s) => s.length >= 2)
        .toSet()
        .toList();
    if (parts.isNotEmpty) return parts.take(8).toList();
    if (raw.trim().isNotEmpty) return [raw.trim()];
    return const [];
  }

  static OralGradeResult grade(Question q, String userAnswer) {
    final points = extractScoringPoints(q);
    final normUser = _normalize(userAnswer);
    if (normUser.isEmpty) {
      return OralGradeResult(
        scorePercent: 0,
        hitKeywords: const [],
        missedKeywords: points,
        passed: false,
      );
    }
    if (points.isEmpty) {
      return const OralGradeResult(
        scorePercent: 0,
        hitKeywords: [],
        missedKeywords: [],
        passed: false,
      );
    }

    final hit = <String>[];
    final missed = <String>[];
    for (final pt in points) {
      final normPt = _normalize(pt);
      if (normPt.isEmpty) continue;
      if (normUser.contains(normPt) || _bigramOverlap(normUser, normPt) >= 0.65) {
        hit.add(pt);
      } else {
        missed.add(pt);
      }
    }
    final total = hit.length + missed.length;
    final pct = total == 0 ? 0 : ((hit.length / total) * 100).round();
    return OralGradeResult(
      scorePercent: pct,
      hitKeywords: hit,
      missedKeywords: missed,
      passed: pct >= 60,
    );
  }

  /// 二元组相似度，容忍语音听写的轻微同音/漏字差异
  static double _bigramOverlap(String user, String target) {
    if (target.length < 2) return user.contains(target) ? 1.0 : 0.0;
    final targetGrams = <String>{};
    for (var i = 0; i < target.length - 1; i++) {
      targetGrams.add(target.substring(i, i + 2));
    }
    if (targetGrams.isEmpty) return 0.0;
    var hits = 0;
    for (final g in targetGrams) {
      if (user.contains(g)) hits++;
    }
    return hits / targetGrams.length;
  }
}
