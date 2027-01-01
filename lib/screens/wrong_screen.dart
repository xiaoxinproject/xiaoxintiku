import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/cloze_parser.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../utils/adaptive_layout.dart';
import '../widgets/edge_fade.dart';
import '../widgets/mini_components.dart';
import 'quiz_screen.dart';

/// 1:1 复刻小程序 pages/wrong/wrong.wxml（通栏页头 + 搜索 + 排序 chips + 高频错题/重练/清空 + 到期横幅 + 可展开卡片）
class WrongScreen extends StatefulWidget {
  final AppState state;
  const WrongScreen({super.key, required this.state});

  @override
  State<WrongScreen> createState() => _WrongScreenState();
}

class _WrongScreenState extends State<WrongScreen> {
  String _kw = '';
  String _sortMode = 'due'; // due | recent | count | freq | leech
  final Set<String> _openKeys = {};

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final now = DateTime.now().millisecondsSinceEpoch;
    final dueItems = s.dueWrongItems;

    final list = s.wrongItems.values.where((w) {
      if (_sortMode == 'leech' && !w.isLeech) return false;
      if (_sortMode == 'freq' && w.wrongCount < 2) return false;
      if (_kw.trim().isNotEmpty) {
        final q = s.findQuestion(w.bankId, w.questionId);
        final title = s.findBankTitle(w.bankId) ?? '';
        final hay = '${q?.stem ?? ''} ${q?.correctAnswers.join(' ') ?? ''} $title'.toLowerCase();
        return hay.contains(_kw.trim().toLowerCase());
      }
      return true;
    }).toList();

    if (_sortMode == 'recent') {
      list.sort((a, b) => b.lastWrongAt.compareTo(a.lastWrongAt));
    } else if (_sortMode == 'count' || _sortMode == 'freq') {
      list.sort((a, b) => b.wrongCount.compareTo(a.wrongCount));
    } else {
      list.sort((a, b) => a.nextReviewAt.compareTo(b.nextReviewAt));
    }

    return Scaffold(
      backgroundColor: Colors.transparent,
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: ListView(
        padding: EdgeInsets.only(
          top: MediaQuery.of(context).padding.top,
          bottom: 110,
        ),
        children: [
          PageHead(
            palette: p,
            tag: '错题本',
            title: _sortMode == 'leech' ? '顽固错题' : (_sortMode == 'freq' ? '高频错题' : '错题复习'),
            subtitle: _kw.trim().isNotEmpty
                ? '筛出 ${list.length} 道（共 ${s.wrongItems.length} 道）'
                : '共 ${s.wrongItems.length} 道错题',
          ),
          AdaptiveCenter(
            padding: EdgeInsets.symmetric(
              horizontal: AdaptiveLayout.of(context).horizontalPadding,
              vertical: 16,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                TextField(
                  onChanged: (v) => setState(() => _kw = v),
                  style: TextStyle(fontSize: 13.5, color: p.textPrimary),
                  decoration: InputDecoration(
                    hintText: '搜索题干、答案或题库',
                    prefixIcon: Icon(Icons.search_rounded, color: p.textMuted),
                    filled: true,
                    fillColor: p.card,
                    contentPadding: const EdgeInsets.symmetric(vertical: 10),
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(14),
                      borderSide: BorderSide(color: p.line),
                    ),
                  ),
                ),
                const SizedBox(height: 10),
                EdgeFadeScrollMask(
                  axis: Axis.horizontal,
                  child: SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(
                      children: [
                        _sortChip('due', '按到期', p),
                        _sortChip('recent', '最近做错', p),
                        _sortChip('count', '错次最多', p),
                        _sortChip('freq', '高频错题 (${s.wrongItems.values.where((w) => w.wrongCount >= 2).length})', p),
                        _sortChip('leech', '顽固题 (${s.leechItems.length})', p),
                      ],
                    ),
                  ),
                ),
                if (list.isNotEmpty) ...[
                  const SizedBox(height: 10),
                  Row(
                    children: [
                      Expanded(
                        child: MiniBtn(
                          label: _kw.isNotEmpty ? '重练筛选 (${list.length})' : '开始重练',
                          palette: p,
                          primary: true,
                          onTap: () => _startPractice(list, now),
                        ),
                      ),
                      const SizedBox(width: 8),
                      MiniBtn(
                        label: '清空',
                        palette: p,
                        danger: true,
                        onTap: () async {
                          final ok = await showAppModal(
                            context: context,
                            palette: p,
                            badgeText: '确认清空',
                            title: '清空错题本？',
                            content: '将清空所有错题与 FSRS 复习进度。',
                            confirmText: '清空',
                            danger: true,
                          );
                          if (ok == true) {
                            await s.clearWrongItems();
                          }
                        },
                      ),
                    ],
                  ),
                ],
                if (dueItems.isNotEmpty) ...[
                  const SizedBox(height: 12),
                  GestureDetector(
                    onTap: () => _startPractice(dueItems, now),
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                      decoration: BoxDecoration(
                        color: const Color(0xFFD99A2B).withValues(alpha: 0.14),
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(
                          color: const Color(0xFFD99A2B).withValues(alpha: 0.35),
                        ),
                      ),
                      child: Row(
                        children: [
                          Text('${dueItems.length}',
                              style: const TextStyle(
                                  fontSize: 18,
                                  fontWeight: FontWeight.w800,
                                  color: Color(0xFFB97600))),
                          const SizedBox(width: 6),
                          Text('道题今天该复习了',
                              style: TextStyle(
                                  fontSize: 13.5,
                                  fontWeight: FontWeight.w600,
                                  color: p.textPrimary)),
                          const Spacer(),
                          const Text('开始复习 ›',
                              style: TextStyle(
                                  fontSize: 12.5,
                                  fontWeight: FontWeight.w700,
                                  color: Color(0xFFB97600))),
                        ],
                      ),
                    ),
                  ),
                ],
                const SizedBox(height: 12),
                if (list.isEmpty)
                  GlassCard(
                    palette: p,
                    surfaceMode: s.settings.surfaceMode,
                    padding: const EdgeInsets.all(28),
                    child: Column(
                      children: [
                        Icon(Icons.check_circle_outline_rounded,
                            size: 36, color: p.success),
                        const SizedBox(height: 6),
                        Text('错题本为空',
                            style: TextStyle(
                                fontSize: 15,
                                fontWeight: FontWeight.w700,
                                color: p.textPrimary)),
                      ],
                    ),
                  )
                else
                  ...list.map((w) {
                    final q = s.findQuestion(w.bankId, w.questionId);
                    final title = s.findBankTitle(w.bankId) ?? '已删题库';
                    final open = _openKeys.contains(w.key);
                    return GlassCard(
                      palette: p,
                      surfaceMode: s.settings.surfaceMode,
                      margin: const EdgeInsets.only(bottom: 10),
                      borderRadius: BorderRadius.circular(15),
                      onTap: () => setState(() {
                        if (open) {
                          _openKeys.remove(w.key);
                        } else {
                          _openKeys.add(w.key);
                        }
                      }),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              if (q != null) PillBadge(text: q.type.label, color: p.bar),
                              const SizedBox(width: 6),
                              if (w.wrongCount > 1)
                                PillBadge(text: '错 ${w.wrongCount} 次', color: p.warning),
                              const Spacer(),
                              if (w.isLeech)
                                PillBadge(text: '顽固题', color: p.danger),
                            ],
                          ),
                          const SizedBox(height: 8),
                          Text(
                            q != null ? ClozeParser.stripCloze(q.stem) : '题目已删除',
                            style: TextStyle(
                                fontSize: 14,
                                fontWeight: FontWeight.w600,
                                color: p.textPrimary),
                          ),
                          const SizedBox(height: 6),
                          Row(
                            children: [
                              Expanded(
                                child: Text(title,
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: TextStyle(fontSize: 11.5, color: p.textMuted)),
                              ),
                              Text(open ? '收起' : '展开详情',
                                  style: TextStyle(
                                      fontSize: 11.5,
                                      fontWeight: FontWeight.w600,
                                      color: p.bar)),
                            ],
                          ),
                          if (open && q != null) ...[
                            const Divider(height: 18),
                            Text(
                              '正确答案：${q.answerIndices.isNotEmpty ? q.answerIndices.map((i) => String.fromCharCode(65 + i)).join(', ') : q.correctAnswers.join(' / ')}',
                              style: TextStyle(
                                  fontSize: 13,
                                  fontWeight: FontWeight.w700,
                                  color: p.success),
                            ),
                            if (q.explanation.isNotEmpty) ...[
                              const SizedBox(height: 6),
                              Text(
                                '解析：${ClozeParser.stripCloze(q.explanation)}',
                                style: TextStyle(
                                    fontSize: 12.5, color: p.textSecondary),
                              ),
                            ],
                          ],
                        ],
                      ),
                    );
                  }),
              ],
            ),
          ),
        ],
      ),
      ),
    );
  }

  Widget _sortChip(String key, String label, AppPalette p) {
    final active = _sortMode == key;
    return GestureDetector(
      onTap: () => setState(() => _sortMode = key),
      child: Container(
        margin: const EdgeInsets.only(right: 8),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        decoration: BoxDecoration(
          color: active ? p.bar : p.card,
          borderRadius: BorderRadius.circular(999),
          border: Border.all(color: active ? p.bar : p.line),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 12,
            fontWeight: FontWeight.w600,
            color: active ? onBarColor(p) : p.textSecondary,
          ),
        ),
      ),
    );
  }

  Future<void> _startPractice(List<WrongItem> items, int now) async {
    final qs = <Question>[];
    for (final w in items) {
      final q = widget.state.findQuestion(w.bankId, w.questionId);
      if (q != null) qs.add(q);
    }
    if (qs.isEmpty) return;

    final p = widget.state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    final modes = <({StudyMode mode, String desc, IconData icon})>[
      (mode: StudyMode.sequence, desc: '按顺序逐题练习', icon: Icons.format_list_numbered_rounded),
      (mode: StudyMode.random, desc: '打乱顺序强化记忆', icon: Icons.shuffle_rounded),
      (mode: StudyMode.memorize, desc: '直接看题与解析', icon: Icons.visibility_outlined),
      (mode: StudyMode.wrong, desc: '错题专项重练', icon: Icons.replay_rounded),
      (mode: StudyMode.flashcard, desc: '翻转卡片背重点', icon: Icons.style_outlined),
      (mode: StudyMode.exam, desc: '模拟交卷评测', icon: Icons.assignment_outlined),
    ];

    final chosen = await showAppCustomDialog<StudyMode>(
      context: context,
      palette: p,
      maxWidth: 400,
      builder: (ctx) => Padding(
        padding: const EdgeInsets.fromLTRB(20, 20, 20, 16),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Text(
                  '选择重练模式',
                  style: TextStyle(
                    fontSize: 18,
                    fontWeight: FontWeight.w800,
                    color: p.textPrimary,
                  ),
                ),
                const Spacer(),
                Text(
                  '共 ${qs.length} 题',
                  style: TextStyle(fontSize: 12.5, color: p.textMuted),
                ),
              ],
            ),
            const SizedBox(height: 14),
            GridView.count(
              crossAxisCount: 2,
              shrinkWrap: true,
              physics: const NeverScrollableScrollPhysics(),
              mainAxisSpacing: 10,
              crossAxisSpacing: 10,
              childAspectRatio: 1.9,
              children: modes.map((m) {
                return GestureDetector(
                  onTap: () => Navigator.pop(ctx, m.mode),
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                    decoration: BoxDecoration(
                      color: softTint,
                      borderRadius: BorderRadius.circular(14),
                      border: Border.all(color: p.line.withValues(alpha: 0.6)),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Row(
                          children: [
                            Icon(m.icon, size: 16, color: p.bar),
                            const SizedBox(width: 6),
                            Expanded(
                              child: Text(
                                m.mode.label,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(
                                  fontSize: 13.5,
                                  fontWeight: FontWeight.w700,
                                  color: p.textPrimary,
                                ),
                              ),
                            ),
                          ],
                        ),
                        const SizedBox(height: 3),
                        Text(
                          m.desc,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(fontSize: 11, color: p.textMuted),
                        ),
                      ],
                    ),
                  ),
                );
              }).toList(),
            ),
            const SizedBox(height: 12),
            MiniBtn(
              label: '取消',
              palette: p,
              onTap: () => Navigator.pop(ctx),
            ),
          ],
        ),
      ),
    );
    if (chosen == null || !mounted) return;

    final launchQs = chosen == StudyMode.random
        ? (List<Question>.from(qs)..shuffle())
        : qs;

    Navigator.push(
      context,
      MaterialPageRoute(
        builder: (_) => QuizScreen(
          state: widget.state,
          bank: QuestionBank(
            id: 'virtual_wrong',
            title: '错题重练',
            createdAt: now,
            updatedAt: now,
            questions: launchQs,
          ),
          questions: launchQs,
          mode: chosen,
        ),
      ),
    );
  }
}
