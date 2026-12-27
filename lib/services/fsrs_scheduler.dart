import 'dart:math' as math;
import '../models/models.dart';

/// FSRS v4.5 本地间隔重复调度引擎（与微信小程序 2.1.1beta utils/fsrs.js 算法完全一致）
class FsrsScheduler {
  static const int dayMs = 24 * 60 * 60 * 1000;
  static const double decay = -0.5;
  static const double factor = 19.0 / 81.0; // 确保 R(S, S) == 0.9

  /// open-spaced-repetition FSRS-4.5 标准 17 参数
  static const List<double> defaultW = [
    0.4, 0.6, 2.4, 5.8,
    4.93, 0.94, 0.86, 0.01,
    1.49, 0.14, 0.94,
    2.18, 0.05, 0.34, 1.26,
    0.29, 2.61,
  ];

  static double _clamp(double v, double min, double max) =>
      v < min ? min : (v > max ? max : v);

  static double _round2(double v) => (v * 100).roundToDouble() / 100.0;

  /// 计算距今考试天数（无有效日期或已过期返回 null）
  static int? daysUntilExam(String? examDate, {int? nowMs}) {
    if (examDate == null || examDate.trim().isEmpty) return null;
    final m = RegExp(r'^(\d{4})-(\d{1,2})-(\d{1,2})$').firstMatch(examDate.trim());
    if (m == null) return null;
    final year = int.parse(m.group(1)!);
    final month = int.parse(m.group(2)!);
    final day = int.parse(m.group(3)!);
    final target = DateTime(year, month, day, 23, 59, 59).millisecondsSinceEpoch;
    final now = nowMs ?? DateTime.now().millisecondsSinceEpoch;
    final diff = ((target - now) / dayMs).ceil();
    return diff >= 0 ? diff : null;
  }

  /// 遗忘曲线：经过 elapsedDays 天后，稳定性为 stability 的可提取性 R ∈ (0, 1]
  static double retrievability(double elapsedDays, double stability) {
    final s = math.max(0.1, stability);
    final t = math.max(0.0, elapsedDays);
    return math.pow(1.0 + factor * t / s, decay).toDouble();
  }

  /// 根据目标保留率 r 与稳定性 s 计算下次复习间隔（天）
  static int nextIntervalDays(double stability, FsrsConfig config, {int? nowMs}) {
    final s = math.max(0.1, stability);
    final r = _clamp(config.desiredRetention, 0.70, 0.98);
    final raw = (s / factor) * (math.pow(r, 1.0 / decay).toDouble() - 1.0);
    int maxIv = math.max(1, config.maxInterval);

    final left = daysUntilExam(config.examDate, nowMs: nowMs);
    if (left != null) {
      if (left <= 1) {
        maxIv = 1;
      } else {
        maxIv = math.min(maxIv, math.max(1, (left * 0.75).floor()));
      }
    }

    return raw.round().clamp(1, maxIv);
  }

  /// 初始稳定性（grade: 1=Again, 2=Hard, 3=Good, 4=Easy）
  static double initStability(int grade) {
    final idx = (grade - 1).clamp(0, 3);
    return math.max(0.1, defaultW[idx]);
  }

  /// 初始难度（1..10）
  static double initDifficulty(int grade) {
    return _clamp(defaultW[4] - defaultW[5] * (grade - 3), 1.0, 10.0);
  }

  static double _meanReversion(double initD, double currentD) {
    return defaultW[7] * initD + (1.0 - defaultW[7]) * currentD;
  }

  static double nextDifficulty(double d, int grade) {
    final nextD = d - defaultW[6] * (grade - 3);
    return _clamp(_meanReversion(initDifficulty(3), nextD), 1.0, 10.0);
  }

  static double nextRecallStability(double d, double s, double r, int grade) {
    final hardPenalty = grade == 2 ? defaultW[15] : 1.0;
    final easyBonus = grade == 4 ? defaultW[16] : 1.0;
    final mult = 1.0 +
        math.exp(defaultW[8]) *
            (11.0 - d) *
            math.pow(s, -defaultW[9]).toDouble() *
            (math.exp((1.0 - r) * defaultW[10]) - 1.0) *
            hardPenalty *
            easyBonus;
    return math.max(0.1, s * mult);
  }

  static double nextForgetStability(double d, double s, double r) {
    final nextS = defaultW[11] *
        math.pow(d, -defaultW[12]).toDouble() *
        (math.pow(s + 1.0, defaultW[13]).toDouble() - 1.0) *
        math.exp((1.0 - r) * defaultW[14]);
    return math.max(0.1, math.min(s, nextS));
  }

  /// 调度一次复习，返回更新后的 WrongItem（含 FSRS 状态、下次复习时间与 Leech 标志）
  static WrongItem review(
    WrongItem item,
    int grade, // 1=Again, 2=Hard, 3=Good, 4=Easy
    FsrsConfig config, {
    int? nowMs,
  }) {
    final now = nowMs ?? DateTime.now().millisecondsSinceEpoch;
    final g = grade.clamp(1, 4);
    final prev = item.fsrs;

    double newS;
    double newD;
    int newReps = prev.reps + 1;
    int newLapses = prev.lapses;
    String newState;
    int newStreak = item.correctStreak;
    int newWrongCount = item.wrongCount;

    if (prev.lastReview <= 0 || prev.state == 'new') {
      newS = initStability(g);
      newD = initDifficulty(g);
      if (g == 1) {
        newLapses += 1;
        newStreak = 0;
        newWrongCount += 1;
        newState = 'relearning';
      } else {
        newStreak += 1;
        newState = 'review';
      }
    } else {
      final elapsed = math.max(0.0, (now - prev.lastReview) / dayMs);
      final r = retrievability(elapsed, prev.s);
      newD = nextDifficulty(prev.d, g);
      if (g == 1) {
        newS = nextForgetStability(prev.d, prev.s, r);
        newLapses += 1;
        newStreak = 0;
        newWrongCount += 1;
        newState = 'relearning';
      } else {
        newS = nextRecallStability(prev.d, prev.s, r, g);
        newStreak += 1;
        newState = 'review';
      }
    }

    final ivDays = g == 1 ? 1 : nextIntervalDays(newS, config, nowMs: now);
    final nextDue = now + ivDays * dayMs;
    final isLeech = newLapses >= math.max(2, config.leechThreshold);

    return item.copyWith(
      wrongCount: newWrongCount,
      correctStreak: newStreak,
      lapses: newLapses,
      mastered: g >= 3 && newStreak >= 3,
      lastWrongAt: g == 1 ? now : item.lastWrongAt,
      nextReviewAt: nextDue,
      intervalDays: ivDays,
      isLeech: isLeech,
      fsrs: FsrsState(
        s: _round2(newS),
        d: _round2(newD),
        reps: newReps,
        lapses: newLapses,
        lastReview: now,
        state: newState,
      ),
    );
  }

  /// 生成新错题初始记录
  static WrongItem createNew(
    String bankId,
    String questionId,
    FsrsConfig config, {
    int? nowMs,
  }) {
    final now = nowMs ?? DateTime.now().millisecondsSinceEpoch;
    final base = WrongItem(
      bankId: bankId,
      questionId: questionId,
      wrongCount: 0,
      correctStreak: 0,
      lapses: 0,
      lastWrongAt: now,
      nextReviewAt: now,
      intervalDays: 1,
      fsrs: const FsrsState(s: 0.4, d: 4.93, state: 'new'),
    );
    return review(base, 1, config, nowMs: now);
  }

  /// 生成遗忘曲线采样点（供学情页绘制 CustomPainter 折线图）
  static List<CurvePoint> curvePoints({
    required double stability,
    int maxDays = 30,
    int steps = 30,
  }) {
    final pts = <CurvePoint>[];
    for (int i = 0; i <= steps; i++) {
      final day = (maxDays * i) / steps;
      pts.add(CurvePoint(day: day, r: retrievability(day, stability)));
    }
    return pts;
  }

  /// 计算从刚复习完下降到目标保留率 targetR 所需的天数（与公式 R(t,S) 精确互逆）
  static double daysUntilRetention(double stability, double targetRetention) {
    final s = math.max(0.1, stability);
    final r = _clamp(targetRetention, 0.30, 0.99);
    return (s / factor) * (math.pow(r, 1.0 / decay).toDouble() - 1.0);
  }

  /// 根据稳定性自动选择最清晰的遗忘曲线横轴时间跨度（天）
  static int recommendedHorizonDays(double stability) {
    final s = math.max(0.1, stability);
    final halfLife = daysUntilRetention(s, 0.50);
    if (halfLife <= 12) return 14;
    if (halfLife <= 28) return 30;
    if (halfLife <= 55) return 60;
    if (halfLife <= 85) return 90;
    return 180;
  }

  /// 计算活跃错题（未掌握）的平均稳定性，避免已掌握题拉偏曲线
  static double activeAverageStability(List<WrongItem> items) {
    if (items.isEmpty) return 2.4;
    double sum = 0;
    for (final it in items) {
      sum += math.max(0.1, it.fsrs.s);
    }
    return sum / items.length;
  }

  /// 估算一组错题的平均记忆保留率
  static double averageRetention(List<WrongItem> items, {int? nowMs}) {
    if (items.isEmpty) return 1.0;
    final now = nowMs ?? DateTime.now().millisecondsSinceEpoch;
    double sum = 0;
    for (final it in items) {
      final elapsed = it.fsrs.lastReview > 0
          ? math.max(0.0, (now - it.fsrs.lastReview) / dayMs)
          : 0.0;
      sum += retrievability(elapsed, it.fsrs.s);
    }
    return sum / items.length;
  }
}

class CurvePoint {
  final double day;
  final double r;
  const CurvePoint({required this.day, required this.r});
}
