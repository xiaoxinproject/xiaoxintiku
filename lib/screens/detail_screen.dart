import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/bluetooth_share.dart';
import '../services/pdf_exporter.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/markdown_math_view.dart';
import '../widgets/edge_fade.dart';
import '../widgets/mini_components.dart';
import 'ai_review_screen.dart';
import 'bt_share_screen.dart';
import 'lan_pk_screen.dart';
import 'lan_transfer_screen.dart';
import 'oral_practice_screen.dart';
import 'paper_sync_screen.dart';
import 'editor_screen.dart';
import 'quiz_screen.dart';

/// 1:1 复刻小程序 pages/detail/detail.wxml（含 8376.jpg 开始练习弹窗、2列模式网格、★只练收藏栏与历史统计）
class DetailScreen extends StatefulWidget {
  final AppState state;
  final String bankId;
  const DetailScreen({super.key, required this.state, required this.bankId});

  @override
  State<DetailScreen> createState() => _DetailScreenState();
}

class _DetailScreenState extends State<DetailScreen> {
  String _filterType = '';
  String _filterChapter = '';
  String _filterTag = '';

  QuestionBank? get _bank {
    for (final b in widget.state.banks) {
      if (b.id == widget.bankId) return b;
    }
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final bank = _bank;
    if (bank == null) {
      return Scaffold(
        appBar: AppBar(title: const Text('题库详情')),
        body: const Center(child: Text('题库已被删除')),
      );
    }

    final singleCnt =
        bank.questions.where((q) => q.type == QuestionType.singleChoice).length;
    final multiCnt = bank.questions
        .where((q) => q.type == QuestionType.multipleChoice)
        .length;
    final fillCnt = bank.questions
        .where((q) => q.type == QuestionType.fillInTheBlank)
        .length;
    final shortCnt =
        bank.questions.where((q) => q.type == QuestionType.shortAnswer).length;

    final filtered = bank.questions.where((q) {
      if (_filterType.isNotEmpty && q.type.code != _filterType) return false;
      if (_filterChapter.isNotEmpty && q.chapter != _filterChapter) return false;
      if (_filterTag.isNotEmpty && !q.tags.contains(_filterTag)) return false;
      return true;
    }).toList();

    final wrongPool = bank.questions
        .where((q) => s.wrongItems['${bank.id}::${q.id}'] != null)
        .toList();
    final duePool = bank.questions.where((q) {
      final w = s.wrongItems['${bank.id}::${q.id}'];
      return w != null &&
          !w.mastered &&
          w.nextReviewAt <= DateTime.now().millisecondsSinceEpoch;
    }).toList();

    final bankRecords = s.records.where((r) => r.bankId == bank.id).toList();
    final practiceCount = bankRecords.length;
    final bestScore = bankRecords.fold<double>(
        0, (prev, r) => r.scorePercent > prev ? r.scorePercent : prev);

    final isWide = MediaQuery.of(context).size.width >= 760;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.06), p.card);

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        title: const Text('题库详情'),
        actions: [
          IconButton(
            icon: const Icon(Icons.edit_note_rounded),
            tooltip: '编辑题目',
            onPressed: () async {
              await Navigator.push(
                context,
                MaterialPageRoute(
                  builder: (_) => EditorScreen(state: s, bankId: bank.id),
                ),
              );
              if (mounted) setState(() {});
            },
          ),
          IconButton(
            tooltip: '更多操作',
            icon: const Icon(Icons.more_vert_rounded),
            onPressed: () async {
              final val = await showAppChoiceSheet<String>(
                context: context,
                palette: p,
                title: bank.title,
                subtitle: '题库操作',
                items: const [
                  AppChoiceItem(
                    value: 'share_bt',
                    icon: Icons.bluetooth_rounded,
                    label: '蓝牙传输（应用内）',
                  ),
                  AppChoiceItem(
                    value: 'lan_transfer',
                    icon: Icons.wifi_tethering_rounded,
                    label: 'Wi-Fi 热点快传（局域网）',
                  ),
                  AppChoiceItem(
                    value: 'share_xxt_file',
                    icon: Icons.share_outlined,
                    label: '系统分享文件 (.xxt)',
                  ),
                  AppChoiceItem(
                    value: 'pdf_blank',
                    icon: Icons.picture_as_pdf_outlined,
                    label: '导出原题 PDF',
                  ),
                  AppChoiceItem(
                    value: 'pdf_answer',
                    icon: Icons.description_outlined,
                    label: '导出含解析 PDF',
                  ),
                  AppChoiceItem(
                    value: 'oral_practice',
                    icon: Icons.mic_none_rounded,
                    label: '口述背诵踩点批改',
                  ),
                  AppChoiceItem(
                    value: 'paper_sync',
                    icon: Icons.qr_code_2_rounded,
                    label: '纸质卷反向联动',
                  ),
                  AppChoiceItem(
                    value: 'lan_pk',
                    icon: Icons.sports_esports_outlined,
                    label: '局域网实时 PK',
                  ),
                  AppChoiceItem(
                    value: 'ai_review',
                    icon: Icons.auto_awesome_outlined,
                    label: 'AI 复核题库质量',
                  ),
                  AppChoiceItem(
                    value: 'delete',
                    icon: Icons.delete_outline_rounded,
                    label: '删除此题库',
                    danger: true,
                  ),
                ],
              );
              if (val != null && mounted) {
                await _handleMenu(val, bank);
              }
            },
          ),
        ],
      ),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: ListView(
        padding: const EdgeInsets.only(bottom: 40),
        children: [
          // 小程序通栏页头 + 5格题型统计
          PageHead(
            palette: p,
            tag: '题库',
            title: bank.title,
            subtitle: bank.description.isNotEmpty ? bank.description : null,
            showEditIcon: true,
            onTitleTap: () => _renameBank(bank),
            bottom: Row(
              mainAxisAlignment: MainAxisAlignment.spaceAround,
              children: [
                _statCol('${bank.questions.length}', '题目', p),
                _statCol('$singleCnt', '单选', p),
                _statCol('$multiCnt', '多选', p),
                _statCol('$fillCnt', '填空', p),
                _statCol('$shortCnt', '简答', p),
              ],
            ),
          ),

          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 880),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    GlassCard(
                      palette: p,
                      surfaceMode: s.settings.surfaceMode,
                      borderRadius: BorderRadius.circular(20),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          // 题型 / 章节 / 标签筛选
                          EdgeFadeScrollMask(
                            axis: Axis.horizontal,
                            child: SingleChildScrollView(
                            scrollDirection: Axis.horizontal,
                            child: Row(
                              children: [
                                _chip(
                                    '全部',
                                    _filterType.isEmpty,
                                    () => setState(() => _filterType = ''),
                                    p),
                                if (singleCnt > 0)
                                  _chip(
                                      '单选 $singleCnt',
                                      _filterType ==
                                          QuestionType.singleChoice.code,
                                      () => setState(() => _filterType =
                                          QuestionType.singleChoice.code),
                                      p),
                                if (multiCnt > 0)
                                  _chip(
                                      '多选 $multiCnt',
                                      _filterType ==
                                          QuestionType.multipleChoice.code,
                                      () => setState(() => _filterType =
                                          QuestionType.multipleChoice.code),
                                      p),
                                if (fillCnt > 0)
                                  _chip(
                                      '填空 $fillCnt',
                                      _filterType ==
                                          QuestionType.fillInTheBlank.code,
                                      () => setState(() => _filterType =
                                          QuestionType.fillInTheBlank.code),
                                      p),
                                if (shortCnt > 0)
                                  _chip(
                                      '简答 $shortCnt',
                                      _filterType ==
                                          QuestionType.shortAnswer.code,
                                      () => setState(() => _filterType =
                                          QuestionType.shortAnswer.code),
                                      p),
                              ],
                            ),
                          )
                          ),
                          if (bank.chapters.isNotEmpty) ...[
                            const SizedBox(height: 8),
                            EdgeFadeScrollMask(
                              axis: Axis.horizontal,
                              child: SingleChildScrollView(
                              scrollDirection: Axis.horizontal,
                              child: Row(
                                children: [
                                  _chip(
                                      '全部章节',
                                      _filterChapter.isEmpty,
                                      () => setState(() => _filterChapter = ''),
                                      p),
                                  ...bank.chapters.map((c) => _chip(
                                      c,
                                      _filterChapter == c,
                                      () => setState(() => _filterChapter = c),
                                      p)),
                                ],
                              ),
                            )
                            ),
                          ],
                          if (bank.tags.isNotEmpty) ...[
                            const SizedBox(height: 8),
                            EdgeFadeScrollMask(
                              axis: Axis.horizontal,
                              child: SingleChildScrollView(
                              scrollDirection: Axis.horizontal,
                              child: Row(
                                children: [
                                  _chip(
                                      '全部标签',
                                      _filterTag.isEmpty,
                                      () => setState(() => _filterTag = ''),
                                      p),
                                  ...bank.tags.map((t) => _chip(
                                      '#$t',
                                      _filterTag == t,
                                      () => setState(() => _filterTag = t),
                                      p)),
                                ],
                              ),
                            )
                            ),
                          ],
                          const SizedBox(height: 14),

                          // 8376.jpg 同款模式卡片网格（手机 2 列，平板横屏 4 列）
                          GridView.count(
                            crossAxisCount: isWide ? 4 : 2,
                            shrinkWrap: true,
                            physics: const NeverScrollableScrollPhysics(),
                            mainAxisSpacing: 10,
                            crossAxisSpacing: 10,
                            mainAxisExtent: 112,
                            children: [
                              _modeTile(
                                StudyMode.sequence,
                                '顺序练习',
                                '按题库顺序',
                                Icons.format_list_numbered_rounded,
                                p.bar,
                                softTint,
                                bank,
                                filtered,
                              ),
                              _modeTile(
                                StudyMode.random,
                                '随机练习',
                                '打乱顺序',
                                Icons.shuffle_rounded,
                                const Color(0xFF6366F1),
                                softTint,
                                bank,
                                filtered,
                              ),
                              _modeTile(
                                StudyMode.memorize,
                                '背题模式',
                                '直接看答案',
                                Icons.menu_book_rounded,
                                const Color(0xFFCA8A04),
                                softTint,
                                bank,
                                filtered,
                              ),
                              _modeTile(
                                StudyMode.wrong,
                                '错题重练',
                                '${wrongPool.length} 道待练',
                                Icons.error_outline_rounded,
                                p.danger,
                                softTint,
                                bank,
                                wrongPool,
                              ),
                              _modeTile(
                                StudyMode.flashcard,
                                '闪卡背诵',
                                '翻面记忆卡',
                                Icons.exit_to_app_rounded,
                                const Color(0xFFD97706),
                                softTint,
                                bank,
                                filtered,
                              ),
                              _modeTile(
                                StudyMode.exam,
                                '模拟考试',
                                '限时统一判分',
                                Icons.timer_outlined,
                                const Color(0xFF475569),
                                softTint,
                                bank,
                                filtered,
                              ),
                              _modeTile(
                                StudyMode.drill,
                                '强化闯关',
                                '错题滞后重排',
                                Icons.bolt_rounded,
                                const Color(0xFFE11D48),
                                softTint,
                                bank,
                                filtered,
                              ),
                              _modeTile(
                                StudyMode.due,
                                '今日复习',
                                '${duePool.length} 道到期',
                                Icons.event_repeat_rounded,
                                const Color(0xFF14B8A6),
                                softTint,
                                bank,
                                duePool,
                              ),
                            ],
                          ),

                          // 8376.jpg 底部历史练习统计行
                          const SizedBox(height: 14),
                          Center(
                            child: Text(
                              '已练习 $practiceCount 次 · 历史最高正确率 ${bestScore.toStringAsFixed(0)}%',
                              style: TextStyle(
                                fontSize: 12.5,
                                color: p.textMuted,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 12),

                    // 优先选题
                    GlassCard(
                      palette: p,
                      surfaceMode: s.settings.surfaceMode,
                      borderRadius: BorderRadius.circular(16),
                      padding: const EdgeInsets.symmetric(
                          horizontal: 14, vertical: 6),
                      child: Column(
                        children: [
                          ListTile(
                            contentPadding: EdgeInsets.zero,
                            title: const Text('选题优先级',
                                style: TextStyle(fontSize: 14)),
                            trailing: DropdownButton<String>(
                              value: s.settings.priorityOrder,
                              underline: const SizedBox.shrink(),
                              items: const [
                                DropdownMenuItem(
                                    value: 'default', child: Text('默认')),
                                DropdownMenuItem(
                                    value: 'wrong', child: Text('错题优先')),
                                DropdownMenuItem(
                                    value: 'starred', child: Text('收藏优先')),
                              ],
                              onChanged: (v) async {
                                if (v == null) return;
                                await s.updateSettings(
                                    s.settings.copyWith(priorityOrder: v));
                                setState(() {});
                              },
                            ),
                          ),
                        ],
                      ),
                    ),

                    if (bank.summaryMarkdown.trim().isNotEmpty) ...[
                      const SizedBox(height: 14),
                      GlassCard(
                        palette: p,
                        surfaceMode: s.settings.surfaceMode,
                        borderRadius: BorderRadius.circular(16),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text('知识摘要',
                                style: TextStyle(
                                    fontSize: 15,
                                    fontWeight: FontWeight.w700,
                                    color: p.textPrimary)),
                            const SizedBox(height: 8),
                            MarkdownMathView(
                                text: bank.summaryMarkdown,
                                palette: p,
                                fontSize: 13.5),
                          ],
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
      ),
    );
  }

  Widget _statCol(String val, String label, AppPalette p) => Column(
        children: [
          Text(val,
              style: TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.w700,
                  color: p.textPrimary)),
          const SizedBox(height: 2),
          Text(label, style: TextStyle(fontSize: 11, color: p.textMuted)),
        ],
      );

  Widget _chip(String label, bool active, VoidCallback onTap, AppPalette p) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        margin: const EdgeInsets.only(right: 6),
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
        decoration: BoxDecoration(
          color: active ? p.bar : p.bg,
          borderRadius: BorderRadius.circular(999),
          border: Border.all(color: active ? p.bar : p.line),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 11.5,
            fontWeight: FontWeight.w600,
            color: active ? onBarColor(p) : p.textSecondary,
          ),
        ),
      ),
    );
  }

  Widget _modeTile(
    StudyMode mode,
    String title,
    String desc,
    IconData icon,
    Color color,
    Color softBg,
    QuestionBank bank,
    List<Question> pool,
  ) {
    final p = widget.state.palette;
    final disabled = pool.isEmpty;
    return GestureDetector(
      onTap: disabled
          ? null
          : () => _showStartPracticeModal(
                title: title,
                mode: mode,
                bank: bank,
                pool: pool,
              ),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
        decoration: BoxDecoration(
          color: disabled ? softBg.withValues(alpha: 0.45) : softBg,
          borderRadius: BorderRadius.circular(18),
          border: Border.all(color: p.bar.withValues(alpha: 0.08)),
        ),
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Container(
              width: 38,
              height: 38,
              decoration: BoxDecoration(
                color: (disabled ? p.textMuted : color).withValues(alpha: 0.14),
                borderRadius: BorderRadius.circular(12),
              ),
              alignment: Alignment.center,
              child: Icon(icon, size: 20, color: disabled ? p.textMuted : color),
            ),
            const SizedBox(height: 8),
            Text(
              title,
              style: TextStyle(
                fontSize: 14,
                fontWeight: FontWeight.w700,
                color: disabled ? p.textMuted : p.textPrimary,
              ),
            ),
            const SizedBox(height: 2),
            Text(
              desc,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(fontSize: 11.5, color: p.textMuted),
            ),
          ],
        ),
      ),
    );
  }

  /// 8376.jpg 同款居中「开始练习」弹窗
  Future<void> _showStartPracticeModal({
    required String title,
    required StudyMode mode,
    required QuestionBank bank,
    required List<Question> pool,
  }) async {
    final p = widget.state.palette;
    final favPool = pool.where((q) => q.flags.favorite).toList();
    final pillTint = Color.alphaBlend(p.bar.withValues(alpha: 0.10), p.card);

    final chosen = await showAppCustomDialog<List<Question>>(
      context: context,
      palette: p,
      maxWidth: 420,
      builder: (ctx) {
        bool onlyStarred = false;
        return StatefulBuilder(
          builder: (ctx, setLocal) {
            final currentPool = onlyStarred ? favPool : pool;
            return Padding(
              padding: const EdgeInsets.all(22),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      Expanded(
                        child: Text(
                          title,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 19,
                            fontWeight: FontWeight.w800,
                            color: p.textPrimary,
                          ),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Flexible(
                        child: FittedBox(
                          fit: BoxFit.scaleDown,
                          alignment: Alignment.centerRight,
                          child: Text(
                            '当前匹配 ${currentPool.length} 题',
                            maxLines: 1,
                            softWrap: false,
                            style: TextStyle(
                              fontSize: 13,
                              color: p.textMuted,
                              fontFeatures: const [FontFeature.tabularFigures()],
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 18),
                  Text(
                    '题目范围',
                    style: TextStyle(
                      fontSize: 13.5,
                      fontWeight: FontWeight.w600,
                      color: p.textSecondary,
                    ),
                  ),
                  const SizedBox(height: 10),
                  Wrap(
                    spacing: 10,
                    runSpacing: 8,
                    children: [
                      GestureDetector(
                        onTap: () => setLocal(() => onlyStarred = false),
                        child: Container(
                          padding: const EdgeInsets.symmetric(
                              horizontal: 14, vertical: 7),
                          decoration: BoxDecoration(
                            color: !onlyStarred ? p.card : pillTint,
                            borderRadius: BorderRadius.circular(999),
                            border: Border.all(
                              color: !onlyStarred
                                  ? p.bar
                                  : Colors.transparent,
                              width: 1.3,
                            ),
                          ),
                          child: Text(
                            '全部题目',
                            style: TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w600,
                              color: !onlyStarred ? p.bar : p.textSecondary,
                            ),
                          ),
                        ),
                      ),
                      GestureDetector(
                        onTap: favPool.isEmpty
                            ? null
                            : () => setLocal(() => onlyStarred = true),
                        child: Container(
                          padding: const EdgeInsets.symmetric(
                              horizontal: 14, vertical: 7),
                          decoration: BoxDecoration(
                            color: onlyStarred ? p.card : pillTint,
                            borderRadius: BorderRadius.circular(999),
                            border: Border.all(
                              color: onlyStarred ? p.bar : Colors.transparent,
                              width: 1.3,
                            ),
                          ),
                          child: Text(
                            '★ 只做收藏（${favPool.length}）',
                            style: TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w600,
                              color: favPool.isEmpty
                                  ? p.textMuted
                                  : (onlyStarred ? p.bar : p.textSecondary),
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 24),
                  Row(
                    children: [
                      Expanded(
                        flex: 2,
                        child: GestureDetector(
                          onTap: () => Navigator.pop(ctx),
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                                vertical: 13, horizontal: 12),
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: pillTint,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: FittedBox(
                              fit: BoxFit.scaleDown,
                              child: Text(
                                '取消',
                                maxLines: 1,
                                softWrap: false,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(
                                  fontSize: 15,
                                  fontWeight: FontWeight.w700,
                                  color: p.textPrimary,
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        flex: 3,
                        child: GestureDetector(
                          onTap: currentPool.isEmpty
                              ? null
                              : () => Navigator.pop(ctx, currentPool),
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                                vertical: 13, horizontal: 14),
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: currentPool.isEmpty
                                  ? p.bar.withValues(alpha: 0.4)
                                  : p.bar,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: FittedBox(
                              fit: BoxFit.scaleDown,
                              child: Text(
                                '开始练习（${currentPool.length} 题）',
                                maxLines: 1,
                                softWrap: false,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(
                                  fontSize: 15,
                                  fontWeight: FontWeight.w700,
                                  color: onBarColor(p),
                                  fontFeatures: const [FontFeature.tabularFigures()],
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            );
          },
        );
      },
    );

    if (chosen != null && chosen.isNotEmpty) {
      await _startQuiz(bank, chosen, mode);
    }
  }

  Future<void> _startQuiz(
    QuestionBank bank,
    List<Question> pool,
    StudyMode mode,
  ) async {
    await Navigator.push(
      context,
      MaterialPageRoute(
        builder: (_) => QuizScreen(
          state: widget.state,
          bank: bank,
          questions: pool,
          mode: mode,
        ),
      ),
    );
    if (mounted) setState(() {});
  }

  Future<void> _renameBank(QuestionBank bank) async {
    final name = await showAppInputDialog(
      context: context,
      palette: widget.state.palette,
      title: '重命名题库',
      initialValue: bank.title,
      hintText: '输入题库名称',
      confirmText: '保存',
    );
    if (name != null && name.trim().isNotEmpty) {
      await widget.state.addOrUpdateBank(bank.copyWith(title: name.trim()));
      if (mounted) setState(() {});
    }
  }

  Future<void> _handleMenu(String val, QuestionBank bank) async {
    if (val == 'share_bt') {
      await Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => BtShareScreen(
            state: widget.state,
            initialBankIds: [bank.id],
          ),
        ),
      );
    } else if (val == 'lan_transfer') {
      await Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => LanTransferScreen(
            state: widget.state,
            preselectedBankIds: [bank.id],
          ),
        ),
      );
    } else if (val == 'share_xxt_file') {
      try {
        await BluetoothShareService.shareBankAsXxt(bank);
      } catch (e) {
        if (mounted) {
          ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
            SnackBar(content: Text('分享文件失败：${formatUserError(e)}')),
          );
        }
      }
    } else if (val == 'pdf_blank' || val == 'pdf_answer') {
      await PdfExporterService.exportWithProgress(
        context: context,
        palette: widget.state.palette,
        title: val == 'pdf_answer' ? '导出含解析 PDF' : '导出原题 PDF',
        filename: '${bank.title}.pdf',
        builder: (report) => PdfExporterService.buildQuestionPaperPdf(
          bank,
          includeAnswers: val == 'pdf_answer',
          onProgress: report,
        ),
      );
    } else if (val == 'oral_practice') {
      await Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => OralPracticeScreen(state: widget.state, bank: bank),
        ),
      );
    } else if (val == 'paper_sync') {
      await Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => PaperSyncScreen(state: widget.state, bank: bank),
        ),
      );
    } else if (val == 'lan_pk') {
      await Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => LanPkScreen(state: widget.state, bank: bank),
        ),
      );
    } else if (val == 'ai_review') {
      await Navigator.push(
        context,
        MaterialPageRoute(
          builder: (_) => AiReviewScreen(state: widget.state, bankId: bank.id),
        ),
      );
      if (mounted) setState(() {});
    } else if (val == 'delete') {
      final ok = await showAppModal(
        context: context,
        palette: widget.state.palette,
        badgeText: '危险操作',
        title: '确认删除题库？',
        content: '将删除《${bank.title}》及其关联错题记录。',
        confirmText: '删除',
        danger: true,
      );
      if (ok == true) {
        await widget.state.deleteBank(bank.id);
        if (mounted) Navigator.pop(context);
      }
    }
  }
}
