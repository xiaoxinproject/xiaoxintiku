import 'dart:convert';
import 'package:shared_preferences/shared_preferences.dart';

class HesitationRecord {
  final String key; // bankId::questionId
  final int elapsedMs;
  final int changeCount;
  final bool isCorrect;
  final bool lowConfidence;
  final int recordedAt;

  const HesitationRecord({
    required this.key,
    required this.elapsedMs,
    required this.changeCount,
    required this.isCorrect,
    required this.lowConfidence,
    required this.recordedAt,
  });

  Map<String, dynamic> toJson() => {
        'elapsedMs': elapsedMs,
        'changeCount': changeCount,
        'isCorrect': isCorrect,
        'lowConfidence': lowConfidence,
        'recordedAt': recordedAt,
      };

  factory HesitationRecord.fromJson(String key, Map<String, dynamic> json) {
    return HesitationRecord(
      key: key,
      elapsedMs: (json['elapsedMs'] as num?)?.toInt() ?? 0,
      changeCount: (json['changeCount'] as num?)?.toInt() ?? 0,
      isCorrect: json['isCorrect'] == true,
      lowConfidence: json['lowConfidence'] == true,
      recordedAt: (json['recordedAt'] as num?)?.toInt() ?? 0,
    );
  }
}

/// 做题犹豫度埋点服务：
/// 记录首次作答耗时与改选次数，自动识别「选对了但犹豫很久/反复改选」的低信心题目。
class HesitationService {
  static const String _prefsKey = 'xxt_hesitation_stats_v1';
  static const int slowThresholdMs = 25000;
  static const int multiChangeThreshold = 2;

  static bool isLowConfidence({
    required bool isCorrect,
    required int elapsedMs,
    required int changeCount,
  }) {
    if (!isCorrect) return false;
    return elapsedMs >= slowThresholdMs || changeCount >= multiChangeThreshold;
  }

  static Future<Map<String, HesitationRecord>> loadAll() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_prefsKey);
    if (raw == null || raw.isEmpty) return {};
    try {
      final decoded = jsonDecode(raw) as Map<String, dynamic>;
      final out = <String, HesitationRecord>{};
      decoded.forEach((k, v) {
        if (v is Map<String, dynamic>) {
          out[k] = HesitationRecord.fromJson(k, v);
        }
      });
      return out;
    } catch (_) {
      return {};
    }
  }

  static Future<HesitationRecord> record({
    required String bankId,
    required String questionId,
    required int elapsedMs,
    required int changeCount,
    required bool isCorrect,
  }) async {
    final key = '$bankId::$questionId';
    final rec = HesitationRecord(
      key: key,
      elapsedMs: elapsedMs,
      changeCount: changeCount,
      isCorrect: isCorrect,
      lowConfidence: isLowConfidence(
        isCorrect: isCorrect,
        elapsedMs: elapsedMs,
        changeCount: changeCount,
      ),
      recordedAt: DateTime.now().millisecondsSinceEpoch,
    );
    final all = await loadAll();
    all[key] = rec;
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(
      _prefsKey,
      jsonEncode(all.map((k, v) => MapEntry(k, v.toJson()))),
    );
    return rec;
  }
}
