import '../models/models.dart';

class StudyBudgetPlan {
  final int daysRemaining; // -1 表示未设置考试日期
  final int totalQuestions;
  final int practicedQuestions;
  final int dueFsrsCount;
  final int activeWrongCount;
  final int dailyBudgetTotal;
  final int budgetReview;
  final int budgetNew;
  final int budgetWrong;
  final int todayDone;
  final int backlogQuestions;
  final String statusHint;

  const StudyBudgetPlan({
    required this.daysRemaining,
    required this.totalQuestions,
    required this.practicedQuestions,
    required this.dueFsrsCount,
    required this.activeWrongCount,
    required this.dailyBudgetTotal,
    required this.budgetReview,
    required this.budgetNew,
    required this.budgetWrong,
    required this.todayDone,
    required this.backlogQuestions,
    required this.statusHint,
  });

  double get todayProgress =>
      dailyBudgetTotal <= 0 ? 1.0 : (todayDone / dailyBudgetTotal).clamp(0.0, 1.0);
}

/// 「考试倒计时」动态复习预算引擎
/// 将 examDate、dailyGoal、FSRS 到期题量、未掌握错题与新题余量平滑分配到每天。
class StudyBudgetService {
  static int computeDaysRemaining(String examDateStr, {DateTime? now}) {
    final raw = examDateStr.trim();
    if (raw.isEmpty) return -1;
    final parsed = DateTime.tryParse(raw);
    if (parsed == null) return -1;
    final base = now ?? DateTime.now();
    final today = DateTime(base.year, base.month, base.day);
    final target = DateTime(parsed.year, parsed.month, parsed.day);
    return target.difference(today).inDays;
  }

  static StudyBudgetPlan compute({
    required List<QuestionBank> banks,
    required Map<String, WrongItem> wrongItems,
    required List<PracticeRecord> records,
    required int todayAnswered,
    required AppSettings settings,
    DateTime? now,
  }) {
    final current = now ?? DateTime.now();
    final nowMs = current.millisecondsSinceEpoch;
    final totalQuestions =
        banks.fold<int>(0, (sum, b) => sum + b.questions.length);
    final practicedBankIds = records.map((r) => r.bankId).toSet();
    final practicedQuestions = banks
        .where((b) => practicedBankIds.contains(b.id))
        .fold<int>(0, (sum, b) => sum + b.questions.length);

    final activeWrongCount = wrongItems.values.where((w) => !w.mastered).length;
    final dueFsrsCount = wrongItems.values
        .where((w) => !w.mastered && w.nextReviewAt <= nowMs)
        .length;

    final daysLeft = computeDaysRemaining(settings.fsrs.examDate, now: current);
    final unseen = (totalQuestions - practicedQuestions).clamp(0, totalQuestions);
    final baseGoal = settings.dailyGoal.clamp(5, 500);

    int budgetReview;
    int budgetWrong;
    int budgetNew;
    int backlog = 0;
    String hint;

    if (daysLeft > 0) {
      final targetNewPerDay = (unseen / daysLeft).ceil();
      budgetReview = dueFsrsCount.clamp(0, (baseGoal * 0.5).ceil().clamp(5, 120));
      budgetWrong = (activeWrongCount - budgetReview).clamp(0, 15);
      budgetNew = targetNewPerDay.clamp(0, 120);
      final computedTotal = budgetReview + budgetWrong + budgetNew;
      final finalTotal = computedTotal < baseGoal ? baseGoal : computedTotal;
      if (computedTotal < baseGoal) {
        budgetNew += baseGoal - computedTotal;
      }
      if (finalTotal > baseGoal) {
        backlog = finalTotal - baseGoal;
        hint = '距考试还有 $daysLeft 天，已自动平滑上调今日任务以赶上进度';
      } else {
        hint = '距考试还有 $daysLeft 天，按当前节奏可稳步覆盖全部题库';
      }
      return StudyBudgetPlan(
        daysRemaining: daysLeft,
        totalQuestions: totalQuestions,
        practicedQuestions: practicedQuestions,
        dueFsrsCount: dueFsrsCount,
        activeWrongCount: activeWrongCount,
        dailyBudgetTotal: finalTotal,
        budgetReview: budgetReview,
        budgetNew: budgetNew,
        budgetWrong: budgetWrong,
        todayDone: todayAnswered,
        backlogQuestions: backlog,
        statusHint: hint,
      );
    }

    if (daysLeft == 0) {
      budgetReview = dueFsrsCount.clamp(0, baseGoal);
      budgetWrong = (activeWrongCount - budgetReview).clamp(0, 20);
      budgetNew = 0;
      final total = (budgetReview + budgetWrong).clamp(5, 200);
      return StudyBudgetPlan(
        daysRemaining: 0,
        totalQuestions: totalQuestions,
        practicedQuestions: practicedQuestions,
        dueFsrsCount: dueFsrsCount,
        activeWrongCount: activeWrongCount,
        dailyBudgetTotal: total,
        budgetReview: budgetReview,
        budgetNew: budgetNew,
        budgetWrong: budgetWrong,
        todayDone: todayAnswered,
        backlogQuestions: 0,
        statusHint: '今天是考试日，建议仅回顾高频错题与到期 FSRS 题目',
      );
    }

    // 未设置考试日期或已过期：按日常目标动态配比
    budgetReview = dueFsrsCount.clamp(0, (baseGoal * 0.4).ceil());
    budgetWrong = (activeWrongCount - budgetReview).clamp(0, (baseGoal * 0.2).ceil());
    budgetNew = (baseGoal - budgetReview - budgetWrong).clamp(0, baseGoal);
    return StudyBudgetPlan(
      daysRemaining: daysLeft,
      totalQuestions: totalQuestions,
      practicedQuestions: practicedQuestions,
      dueFsrsCount: dueFsrsCount,
      activeWrongCount: activeWrongCount,
      dailyBudgetTotal: baseGoal,
      budgetReview: budgetReview,
      budgetNew: budgetNew,
      budgetWrong: budgetWrong,
      todayDone: todayAnswered,
      backlogQuestions: 0,
      statusHint: '可在 FSRS 设置中填写考试日期，开启自动冲刺重分配',
    );
  }
}
