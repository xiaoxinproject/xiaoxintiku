import 'dart:typed_data';
import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../models/models.dart';
import '../services/fsrs_scheduler.dart';
import '../services/llm_client.dart';
import '../services/local_storage.dart';
import '../services/webdav_service.dart';
import '../services/home_widget_service.dart';
import '../services/xxt_archive.dart';
import '../theme/app_theme.dart';


/// 后台题库生成任务状态（用于在退出等待页时展示右侧悬浮进度胶囊，并随时恢复）
class BgGenTask {
  bool active = false;
  bool done = false;
  bool cancelled = false;
  bool screenVisible = false;
  int progress = 0;
  int targetCeil = 12;
  String stage = 'preparing';
  String title = '正在准备学习资料';
  String detail = '即将开始解析';
  int chunkTotal = 1;
  int completedChunks = 0;
  int extractedCount = 0;
  String activeModel = '';
  List<GenSegmentStatus> segments = const [];
  int elapsedSec = 0;
  bool pillOnRight = true;
  double pillYFraction = 0.72;

  void reset() {
    active = false;
    done = false;
    cancelled = false;
    progress = 0;
    targetCeil = 12;
    stage = 'preparing';
    title = '正在准备学习资料';
    detail = '即将开始解析';
    chunkTotal = 1;
    completedChunks = 0;
    extractedCount = 0;
    activeModel = '';
    segments = const [];
    elapsedSec = 0;
  }
}

class AppState extends ChangeNotifier {
  final LocalStorageService storage = LocalStorageService();

  bool initialized = false;
  final BgGenTask bgGenTask = BgGenTask();

  void notifyBgGenChanged() => notifyListeners();

  void _syncHomeWidget() {
    HomeWidgetService.sync(
      todayCount: todayAnswered,
      dailyGoal: settings.dailyGoal,
      wrongCount: activeWrongItems.length,
      bankCount: banks.length,
    );
    _syncMicroReviewQueue();
  }

  void _syncMicroReviewQueue() {
    final items = <Map<String, dynamic>>[];
    final seen = <String>{};

    // 优先推送 FSRS 错题/到期单选题
    for (final w in activeWrongItems) {
      if (items.length >= 30) break;
      final bank = banks.where((b) => b.id == w.bankId).firstOrNull;
      if (bank == null) continue;
      final q = bank.questions.where((x) => x.id == w.questionId).firstOrNull;
      if (q == null ||
          q.type != QuestionType.singleChoice ||
          q.options.length < 2 ||
          q.answerIndices.isEmpty) {
        continue;
      }
      final key = '${bank.id}::${q.id}';
      if (!seen.add(key)) continue;
      items.add({
        'bankId': bank.id,
        'bankTitle': bank.title,
        'questionId': q.id,
        'stem': q.stem,
        'options': q.options.take(4).toList(),
        'correctIndex': q.answerIndices.first.clamp(0, q.options.length - 1),
      });
    }

    // 补齐其余题库中的单选题（最多 30 题）
    for (final bank in banks) {
      if (items.length >= 30) break;
      for (final q in bank.questions) {
        if (items.length >= 30) break;
        if (q.type != QuestionType.singleChoice ||
            q.options.length < 2 ||
            q.answerIndices.isEmpty) {
          continue;
        }
        final key = '${bank.id}::${q.id}';
        if (!seen.add(key)) continue;
        items.add({
          'bankId': bank.id,
          'bankTitle': bank.title,
          'questionId': q.id,
          'stem': q.stem,
          'options': q.options.take(4).toList(),
          'correctIndex': q.answerIndices.first.clamp(0, q.options.length - 1),
        });
      }
    }

    HomeWidgetService.syncMicroReview(items);
  }

  /// 启动时回放用户在桌面「微复习」小组件或通知栏卡片上的作答记录
  Future<void> _drainWidgetPendingAnswers() async {
    final pending = await HomeWidgetService.drainPendingAnswers();
    if (pending.isEmpty) return;
    for (final row in pending) {
      final bankId = row['bankId'] as String?;
      final qId = row['questionId'] as String?;
      final ok = row['isCorrect'] as bool?;
      if (bankId == null || bankId.isEmpty || qId == null || qId.isEmpty || ok == null) {
        continue;
      }
      await recordAnswer(bankId: bankId, questionId: qId, isCorrect: ok);
    }
  }

  List<QuestionBank> banks = [];
  List<BankSet> bankSets = [];
  Map<String, WrongItem> wrongItems = {};
  List<PracticeRecord> records = [];
  List<LlmProvider> providers = LlmProvider.defaultTemplates();
  List<UsageLog> usageLogs = [];
  Map<String, int> dailyCounts = {};
  AppSettings settings = const AppSettings();
  int storageBytes = 0;

  AppPalette get palette => AppPalette.byKey(settings.themeKey);

  LlmProvider get activeProvider {
    if (providers.isEmpty) return LlmProvider.defaultTemplates().first;
    return providers.firstWhere(
      (p) => p.id == settings.activeProviderId,
      orElse: () => providers.first,
    );
  }

  String get todayKey => DateFormat('yyyy-MM-dd').format(DateTime.now());
  int get todayAnswered => dailyCounts[todayKey] ?? 0;

  List<WrongItem> get activeWrongItems =>
      wrongItems.values.where((w) => !w.mastered).toList();

  List<WrongItem> get dueWrongItems {
    final now = DateTime.now().millisecondsSinceEpoch;
    return wrongItems.values
        .where((w) => !w.mastered && w.nextReviewAt <= now)
        .toList();
  }

  List<WrongItem> get leechItems =>
      wrongItems.values.where((w) => w.isLeech && !w.mastered).toList();

  Future<void> init() async {
    banks = await storage.loadBanks();
    bankSets = await storage.loadBankSets();
    wrongItems = await storage.loadWrongItems();
    records = await storage.loadRecords();
    settings = await storage.loadSettings();
    providers = await storage.loadProviders();
    usageLogs = await storage.loadUsageLogs();
    dailyCounts = await storage.loadDailyCounts();
    storageBytes = await storage.computeStorageBytes();

    // 首次安装提供一份示例题库，便于立刻体验全部模式与挖空遮罩
    if (banks.isEmpty) {
      final now = DateTime.now().millisecondsSinceEpoch;
      banks = [
        QuestionBank(
          id: 'bank_demo_welcome',
          title: '小新题库 · 示例体验',
          description: '包含单选、多选、填空、简答及背诵挖空示例，可随时编辑或删除。',
          summaryMarkdown: '''
### 学习模式速览
| 模式 | 适用场景 | 特色 |
|---|---|---|
| 强化闯关 | 考前突击 | 答错自动延后 3 题重现 |
| 闪卡模式 | 碎片背诵 | 3D 翻面 + 挖空遮罩 |
| FSRS 复习 | 长期记忆 | 17 参数遗忘曲线调度 |

核心公式：记忆可提取性 \$R(t, S) = (1 + \\frac{19}{81} \\cdot \\frac{t}{S})^{-0.5}\$
''',
          createdAt: now,
          updatedAt: now,
          questions: [
            const Question(
              id: 'q_demo_1',
              type: QuestionType.singleChoice,
              stem: 'FSRS v4.5 默认目标记忆保留率（desiredRetention）是？',
              options: ['0.75', '0.85', '0.90', '0.99'],
              answerIndices: [2],
              explanation:
                  'FSRS 默认采用 {{c1::0.90::保留率}} 作为平衡复习频率与记忆效果的目标值。',
              chapter: '第一章 算法基础',
              tags: ['FSRS', '重点'],
            ),
            const Question(
              id: 'q_demo_2',
              type: QuestionType.multipleChoice,
              stem: '小新题库 Flutter 版支持以下哪些数据导入与同步方式？',
              options: ['Word (.docx)', 'PDF 与本地 OCR', 'WebDAV (.xxt v2)', '纯手工新建'],
              answerIndices: [0, 1, 2, 3],
              explanation: '四大入口全部支持，并兼容小程序与原安卓版 `.xxt` 容器。',
              chapter: '第一章 算法基础',
              tags: ['功能'],
            ),
            const Question(
              id: 'q_demo_3',
              type: QuestionType.fillInTheBlank,
              stem: '背诵挖空遮罩的语法格式是 {{c1::答案::提示}}，其中提示部分可以___。',
              correctAnswers: ['省略'],
              explanation: '最简形式为 `{{c1::答案}}`，点击遮罩即可翻开查看。',
              chapter: '第二章 背诵技巧',
              tags: ['挖空'],
            ),
            const Question(
              id: 'q_demo_4',
              type: QuestionType.shortAnswer,
              stem: '简述「强化闯关」模式的核心复习机制。',
              correctAnswers: ['答错自动在 3 题后重新入队，每题最多重排 3 次，直至答对。'],
              keywords: ['答错', '3 题后', '重新入队', '最多 3 次'],
              explanation: '将即时纠错融入刷题流，强化短期记忆提取。',
              chapter: '第二章 背诵技巧',
              tags: ['模式'],
            ),
          ],
        ),
      ];
      await storage.saveBanks(banks);
    }

    initialized = true;
    await _drainWidgetPendingAnswers();
    _syncHomeWidget();
    notifyListeners();
  }

  Future<void> updateSettings(AppSettings next) async {
    settings = next;
    await storage.saveSettings(settings);
    _syncHomeWidget();
    notifyListeners();
  }

  Future<void> addOrUpdateBank(QuestionBank bank) async {
    final idx = banks.indexWhere((b) => b.id == bank.id);
    if (idx >= 0) {
      banks[idx] = bank;
    } else {
      banks.insert(0, bank);
    }
    await storage.saveBanks(banks);
    storageBytes = await storage.computeStorageBytes();
    _syncHomeWidget();
    notifyListeners();
  }

  Future<void> deleteBank(String bankId) async {
    banks.removeWhere((b) => b.id == bankId);
    wrongItems.removeWhere((_, w) => w.bankId == bankId);
    await storage.saveBanks(banks);
    await storage.saveWrongItems(wrongItems);
    storageBytes = await storage.computeStorageBytes();
    _syncHomeWidget();
    notifyListeners();
  }

  Future<String?> addBankSetReturningId(String name) async {
    final trimmed = name.trim();
    if (trimmed.isEmpty) return null;
    final id = 'set_${DateTime.now().millisecondsSinceEpoch}';
    bankSets.add(BankSet(
      id: id,
      name: trimmed,
      createdAt: DateTime.now().millisecondsSinceEpoch,
    ));
    await storage.saveBankSets(bankSets);
    notifyListeners();
    return id;
  }

  Future<void> addBankSet(String name) async {
    await addBankSetReturningId(name);
  }

  Future<void> moveBanksToSet(Iterable<String> bankIds, String setId) async {
    final idSet = bankIds.toSet();
    if (idSet.isEmpty) return;
    bool changed = false;
    for (int i = 0; i < banks.length; i++) {
      if (idSet.contains(banks[i].id) && banks[i].setId != setId) {
        banks[i] = banks[i].copyWith(setId: setId);
        changed = true;
      }
    }
    if (!changed) return;
    await storage.saveBanks(banks);
    notifyListeners();
  }

  /// 按当前可见列表的新顺序重排 banks（保留被筛选隐藏的题库在原相对位置）
  Future<void> reorderFilteredBanks(List<String> orderedVisibleIds) async {
    if (orderedVisibleIds.length < 2) return;
    final visibleSet = orderedVisibleIds.toSet();
    final byId = {for (final b in banks) b.id: b};
    final reorderedQueue = orderedVisibleIds
        .map((id) => byId[id])
        .whereType<QuestionBank>()
        .toList();
    int cursor = 0;
    final nextBanks = <QuestionBank>[];
    for (final b in banks) {
      if (visibleSet.contains(b.id)) {
        if (cursor < reorderedQueue.length) {
          nextBanks.add(reorderedQueue[cursor++]);
        }
      } else {
        nextBanks.add(b);
      }
    }
    banks = nextBanks;
    // 立即同步通知 UI 刷新，避免 ReorderableListView 松手后等待落盘造成回弹闪烁
    notifyListeners();
    await storage.saveBanks(banks);
  }

  Future<void> updateBankSet(String setId, String newName) async {
    final trimmed = newName.trim();
    if (trimmed.isEmpty) return;
    final idx = bankSets.indexWhere((s) => s.id == setId);
    if (idx < 0) return;
    final old = bankSets[idx];
    bankSets[idx] = BankSet(
      id: old.id,
      name: trimmed,
      createdAt: old.createdAt,
    );
    await storage.saveBankSets(bankSets);
    notifyListeners();
  }

  Future<void> deleteBankSet(String setId) async {
    bankSets.removeWhere((s) => s.id == setId);
    bool banksChanged = false;
    for (int i = 0; i < banks.length; i++) {
      if (banks[i].setId == setId) {
        banks[i] = banks[i].copyWith(setId: '');
        banksChanged = true;
      }
    }
    await storage.saveBankSets(bankSets);
    if (banksChanged) {
      await storage.saveBanks(banks);
    }
    notifyListeners();
  }

  Future<void> updateQuestion(String bankId, Question updated) async {
    final idx = banks.indexWhere((b) => b.id == bankId);
    if (idx < 0) return;
    final b = banks[idx];
    final qs = [...b.questions];
    final qIdx = qs.indexWhere((q) => q.id == updated.id);
    if (qIdx >= 0) {
      qs[qIdx] = updated;
    } else {
      qs.add(updated);
    }
    banks[idx] = b.copyWith(
      questions: qs,
      updatedAt: DateTime.now().millisecondsSinceEpoch,
    );
    await storage.saveBanks(banks);
    notifyListeners();
  }

  Future<void> deleteQuestion(String bankId, String questionId) async {
    final idx = banks.indexWhere((b) => b.id == bankId);
    if (idx < 0) return;
    final b = banks[idx];
    final qs = b.questions.where((q) => q.id != questionId).toList();
    banks[idx] = b.copyWith(
      questions: qs,
      updatedAt: DateTime.now().millisecondsSinceEpoch,
    );
    wrongItems.remove('$bankId::$questionId');
    await storage.saveBanks(banks);
    await storage.saveWrongItems(wrongItems);
    _syncHomeWidget();
    notifyListeners();
  }

  /// 切换题目四态标记（已掌握 / 收藏 / 重点 / 斩题）
  Future<void> toggleQuestionFlag(
    String bankId,
    String questionId, {
    bool? mastered,
    bool? favorite,
    bool? important,
    bool? slashed,
  }) async {
    final bIdx = banks.indexWhere((b) => b.id == bankId);
    if (bIdx < 0) return;
    final b = banks[bIdx];
    final qIdx = b.questions.indexWhere((q) => q.id == questionId);
    if (qIdx < 0) return;
    final q = b.questions[qIdx];
    final nextFlags = q.flags.copyWith(
      mastered: mastered,
      favorite: favorite,
      important: important,
      slashed: slashed,
    );
    await updateQuestion(bankId, q.copyWith(flags: nextFlags));
  }

  /// 记录一次作答并同步 FSRS 调度与每日打卡
  Future<void> recordAnswer({
    required String bankId,
    required String questionId,
    required bool isCorrect,
    int? overrideGrade, // 1=Again, 2=Hard, 3=Good, 4=Easy
  }) async {
    final key = '$bankId::$questionId';
    dailyCounts[todayKey] = (dailyCounts[todayKey] ?? 0) + 1;
    await storage.saveDailyCounts(dailyCounts);

    final grade = overrideGrade ?? (isCorrect ? 3 : 1);
    final existing = wrongItems[key];
    if (existing != null) {
      wrongItems[key] = FsrsScheduler.review(existing, grade, settings.fsrs);
      await storage.saveWrongItems(wrongItems);
    } else if (!isCorrect || overrideGrade != null) {
      final created = FsrsScheduler.createNew(bankId, questionId, settings.fsrs);
      wrongItems[key] = overrideGrade != null && overrideGrade > 1
          ? FsrsScheduler.review(created, overrideGrade, settings.fsrs)
          : created;
      await storage.saveWrongItems(wrongItems);
    }
    notifyListeners();
  }

  Future<void> toggleWrongMastered(String key) async {
    final it = wrongItems[key];
    if (it == null) return;
    wrongItems[key] = it.copyWith(mastered: !it.mastered);
    await storage.saveWrongItems(wrongItems);
    _syncHomeWidget();
    notifyListeners();
  }

  Future<void> clearWrongItems() async {
    wrongItems.clear();
    await storage.saveWrongItems(wrongItems);
    storageBytes = await storage.computeStorageBytes();
    _syncHomeWidget();
    notifyListeners();
  }

  Future<void> addPracticeRecord(PracticeRecord rec) async {
    records.insert(0, rec);
    await storage.saveRecords(records);
    _syncHomeWidget();
    notifyListeners();
  }

  Future<void> mergeBanksByIds(List<String> ids, String newTitle) async {
    final selected = banks.where((b) => ids.contains(b.id)).toList();
    if (selected.length < 2) return;
    final seen = <String>{};
    final mergedQ = <Question>[];
    for (final b in selected) {
      for (final q in b.questions) {
        final norm = q.stem.trim();
        if (seen.add(norm)) mergedQ.add(q);
      }
    }
    final now = DateTime.now().millisecondsSinceEpoch;
    final merged = QuestionBank(
      id: 'bank_merge_$now',
      title: newTitle.trim().isEmpty ? '合并题库 (${selected.length})' : newTitle.trim(),
      description: '由 ${selected.map((e) => e.title).join('、')} 合并去重生成。',
      createdAt: now,
      updatedAt: now,
      questions: mergedQ,
    );
    await addOrUpdateBank(merged);
  }

  Future<void> saveProviders(List<LlmProvider> next, {String? activeId}) async {
    providers = next;
    await storage.saveProviders(providers);
    if (activeId != null) {
      settings = settings.copyWith(activeProviderId: activeId);
      await storage.saveSettings(settings);
    }
    notifyListeners();
  }

  Future<void> logUsage({
    required LlmProvider provider,
    required LlmResponse resp,
  }) async {
    final cost = LlmClientService.calcCostCny(
      provider: provider,
      promptTokens: resp.promptTokens,
      completionTokens: resp.completionTokens,
      cachedTokens: resp.cachedTokens,
    );
    usageLogs.add(UsageLog(
      timestamp: DateTime.now().millisecondsSinceEpoch,
      providerId: provider.id,
      model: provider.model,
      promptTokens: resp.promptTokens,
      completionTokens: resp.completionTokens,
      cachedTokens: resp.cachedTokens,
      costCny: cost,
    ));
    await storage.saveUsageLogs(usageLogs);
    notifyListeners();
  }

  /// 增量合并导入 `.xxt` / 旧版备份
  Future<XxtImportResult> importArchiveBytes(List<int> bytes) async {
    final res = XxtArchiveService.importBytes(bytes is Uint8List ? bytes : Uint8List.fromList(bytes));
    banks = XxtArchiveService.mergeBanks(banks, res.banks);
    if (res.bankSets.isNotEmpty) {
      final seenSetIds = bankSets.map((s) => s.id).toSet();
      for (final s in res.bankSets) {
        if (seenSetIds.add(s.id)) bankSets.add(s);
      }
      await storage.saveBankSets(bankSets);
    }
    if (res.wrongItems.isNotEmpty) {
      res.wrongItems.forEach((k, v) {
        wrongItems.putIfAbsent(k, () => v);
      });
      await storage.saveWrongItems(wrongItems);
    }
    if (res.records.isNotEmpty) {
      final seenRec = records.map((r) => r.id).toSet();
      for (final r in res.records) {
        if (seenRec.add(r.id)) records.add(r);
      }
      records.sort((a, b) => b.finishedAt.compareTo(a.finishedAt));
      await storage.saveRecords(records);
    }
    await storage.saveBanks(banks);
    storageBytes = await storage.computeStorageBytes();
    _syncHomeWidget();
    notifyListeners();
    return res;
  }

  Future<void> uploadWebDavBackup() async {
    final bytes = XxtArchiveService.exportBackupV2(
      banks: banks,
      bankSets: bankSets,
      wrongItems: wrongItems,
      records: records,
    );
    await WebDavService.uploadBackup(settings.webDav, bytes);
    settings = settings.copyWith(
      webDav: settings.webDav.copyWith(
        lastSyncAt: DateTime.now().millisecondsSinceEpoch,
      ),
    );
    await storage.saveSettings(settings);
    _syncHomeWidget();
    notifyListeners();
  }

  Future<XxtImportResult> restoreWebDavBackup() async {
    final res = await WebDavService.downloadBackup(settings.webDav);
    final bytes = XxtArchiveService.exportBackupV2(
      banks: res.banks,
      bankSets: res.bankSets,
      wrongItems: res.wrongItems,
      records: res.records,
    );
    await importArchiveBytes(bytes);
    return res;
  }

  Question? findQuestion(String bankId, String questionId) {
    for (final b in banks) {
      if (b.id != bankId) continue;
      for (final q in b.questions) {
        if (q.id == questionId) return q;
      }
    }
    return null;
  }

  String? findBankTitle(String bankId) {
    for (final b in banks) {
      if (b.id == bankId) return b.title;
    }
    return null;
  }
}
