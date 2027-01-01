import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/cloze_parser.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import '../widgets/question_images.dart';

/// 对应小程序 pages/editor/editor
class EditorScreen extends StatefulWidget {
  final AppState state;
  final String bankId;
  const EditorScreen({super.key, required this.state, required this.bankId});

  @override
  State<EditorScreen> createState() => _EditorScreenState();
}

class _EditorScreenState extends State<EditorScreen> {
  QuestionBank? get _bank {
    for (final b in widget.state.banks) {
      if (b.id == widget.bankId) return b;
    }
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final bank = _bank;
    final p = widget.state.palette;
    if (bank == null) {
      return Scaffold(appBar: AppBar(), body: const Center(child: Text('题库不存在')));
    }

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        title: const Text('编辑题目'),
        actions: [
          IconButton(
            icon: const Icon(Icons.add_rounded),
            tooltip: '新增题目',
            onPressed: () => _openQuestionForm(null),
          ),
        ],
      ),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: Column(
        children: [
          PageHead(
            palette: p,
            tag: '编辑器',
            title: bank.title,
            subtitle: '共 ${bank.questions.length} 道题',
          ),
          Expanded(
            child: ListView.separated(
              padding: const EdgeInsets.all(16),
              itemCount: bank.questions.length,
              separatorBuilder: (_, __) => const SizedBox(height: 8),
              itemBuilder: (ctx, idx) {
                final q = bank.questions[idx];
                return GlassCard(
                  palette: p,
                  surfaceMode: widget.state.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(14),
                  onTap: () => _openQuestionForm(q),
                  child: Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(mainAxisSize: MainAxisSize.min, children: [PillBadge(text: '${idx + 1}. ${q.type.label}', color: p.bar), if (q.images.isNotEmpty) ...[const SizedBox(width: 6), PillBadge(text: '图 ${q.images.length}', color: p.success)]]),
                            const SizedBox(height: 6),
                            Text(
                              ClozeParser.stripCloze(q.stem),
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(fontWeight: FontWeight.w600, color: p.textPrimary),
                            ),
                          ],
                        ),
                      ),
                      IconButton(
                        icon: Icon(Icons.delete_outline_rounded, color: p.danger),
                        onPressed: () async {
                          await widget.state.deleteQuestion(bank.id, q.id);
                          setState(() {});
                        },
                      ),
                    ],
                  ),
                );
              },
            ),
          ),
        ],
      ),
      ),
    );
  }

  Future<void> _openQuestionForm(Question? existing) async {
    final p = widget.state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    QuestionType type = existing?.type ?? QuestionType.singleChoice;
    final stemCtrl = TextEditingController(text: existing?.stem ?? '');
    final optsCtrl =
        TextEditingController(text: existing?.options.join('\n') ?? '');
    final ansIdxCtrl =
        TextEditingController(text: existing?.answerIndices.join(',') ?? '0');
    final ansTextCtrl =
        TextEditingController(text: existing?.correctAnswers.join(' / ') ?? '');
    final expCtrl = TextEditingController(text: existing?.explanation ?? '');
    final chapterCtrl = TextEditingController(text: existing?.chapter ?? '');
    List<String> images = List<String>.from(existing?.images ?? const []);

    Widget fieldBox(
      String label,
      TextEditingController ctrl, {
      String? hint,
      int minLines = 1,
      int maxLines = 1,
    }) {
      return Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              label,
              style: TextStyle(
                fontSize: 12.5,
                fontWeight: FontWeight.w700,
                color: p.textSecondary,
              ),
            ),
            const SizedBox(height: 6),
            Container(
              decoration: BoxDecoration(
                color: softTint,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: p.line.withValues(alpha: 0.6)),
              ),
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 2),
              child: TextField(
                controller: ctrl,
                minLines: minLines,
                maxLines: maxLines,
                style: TextStyle(fontSize: 13.5, color: p.textPrimary),
                decoration: InputDecoration(
                  hintText: hint,
                  hintStyle: TextStyle(fontSize: 13, color: p.textMuted),
                  border: InputBorder.none,
                ),
              ),
            ),
          ],
        ),
      );
    }

    final saved = await showAppCustomDialog<Question>(
      context: context,
      palette: p,
      maxWidth: 440,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setLocal) => Padding(
          padding: const EdgeInsets.fromLTRB(20, 20, 20, 16),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Text(
                    existing == null ? '新增题目' : '编辑题目',
                    style: TextStyle(
                      fontSize: 18,
                      fontWeight: FontWeight.w800,
                      color: p.textPrimary,
                    ),
                  ),
                  const Spacer(),
                  GestureDetector(
                    onTap: () => Navigator.pop(ctx),
                    child: Container(
                      width: 30,
                      height: 30,
                      decoration: BoxDecoration(
                        color: softTint,
                        shape: BoxShape.circle,
                      ),
                      alignment: Alignment.center,
                      child: Icon(Icons.close_rounded,
                          size: 16, color: p.textSecondary),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 14),
              Flexible(
                child: SingleChildScrollView(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Text(
                        '题型',
                        style: TextStyle(
                          fontSize: 12.5,
                          fontWeight: FontWeight.w700,
                          color: p.textSecondary,
                        ),
                      ),
                      const SizedBox(height: 6),
                      Wrap(
                        spacing: 8,
                        runSpacing: 8,
                        children: QuestionType.values.map((e) {
                          final active = type == e;
                          return GestureDetector(
                            onTap: () => setLocal(() => type = e),
                            child: Container(
                              padding: const EdgeInsets.symmetric(
                                  horizontal: 12, vertical: 6),
                              decoration: BoxDecoration(
                                color: active ? p.bar : softTint,
                                borderRadius: BorderRadius.circular(999),
                              ),
                              child: Text(
                                e.label,
                                style: TextStyle(
                                  fontSize: 12.5,
                                  fontWeight: FontWeight.w700,
                                  color: active
                                      ? onBarColor(p)
                                      : p.textSecondary,
                                ),
                              ),
                            ),
                          );
                        }).toList(),
                      ),
                      const SizedBox(height: 12),
                      fieldBox(
                        '题干',
                        stemCtrl,
                        hint: '支持 {{c1::答案::提示}} 挖空语法',
                        minLines: 2,
                        maxLines: 4,
                      ),
                      if (type == QuestionType.singleChoice ||
                          type == QuestionType.multipleChoice) ...[
                        fieldBox(
                          '选项（每行一个）',
                          optsCtrl,
                          hint: '选项 A\n选项 B\n选项 C\n选项 D',
                          minLines: 3,
                          maxLines: 5,
                        ),
                        fieldBox(
                          '正确选项下标（从 0 开始，逗号分隔）',
                          ansIdxCtrl,
                          hint: '例如：0 或 0,2',
                        ),
                      ] else
                        fieldBox(
                          '参考答案（多项用 / 分隔）',
                          ansTextCtrl,
                          hint: '输入参考答案',
                          minLines: 1,
                          maxLines: 3,
                        ),
                      fieldBox(
                        '解析',
                        expCtrl,
                        hint: '可选',
                        minLines: 2,
                        maxLines: 4,
                      ),
                      fieldBox(
                        '章节',
                        chapterCtrl,
                        hint: '例如：第一章',
                      ),
                      QuestionImageEditorBar(
                        images: images,
                        palette: p,
                        onChanged: (next) => setLocal(() => images = next),
                      ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(
                    child: GestureDetector(
                      onTap: () => Navigator.pop(ctx),
                      child: Container(
                        height: 43,
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: softTint,
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Text(
                          '取消',
                          style: TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary,
                          ),
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: GestureDetector(
                      onTap: () {
                        final stem = stemCtrl.text.trim();
                        if (stem.isEmpty) {
                          ScaffoldMessenger.of(ctx)..clearSnackBars()..showSnackBar(
                            const SnackBar(content: Text('请先填写题干')),
                          );
                          return;
                        }
                        final opts = optsCtrl.text
                            .split('\n')
                            .map((e) => e.trim())
                            .where((e) => e.isNotEmpty)
                            .toList();
                        final idxs = ansIdxCtrl.text
                            .split(',')
                            .map((e) => int.tryParse(e.trim()))
                            .whereType<int>()
                            .toList();
                        final ansList = ansTextCtrl.text
                            .split('/')
                            .map((e) => e.trim())
                            .where((e) => e.isNotEmpty)
                            .toList();
                        Navigator.pop(
                          ctx,
                          Question(
                            id: existing?.id ??
                                'q_${DateTime.now().millisecondsSinceEpoch}',
                            type: type,
                            stem: stem,
                            options: (type == QuestionType.singleChoice ||
                                    type == QuestionType.multipleChoice)
                                ? opts
                                : const [],
                            answerIndices: (type == QuestionType.singleChoice ||
                                    type == QuestionType.multipleChoice)
                                ? idxs
                                : const [],
                            correctAnswers: ansList,
                            explanation: expCtrl.text.trim(),
                            chapter: chapterCtrl.text.trim(),
                            images: images,
                            flags: existing?.flags ?? const FourStateFlags(),
                          ),
                        );
                      },
                      child: Container(
                        height: 43,
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: p.bar,
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Text(
                          '保存',
                          style: TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w700,
                            color: onBarColor(p),
                          ),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );

    stemCtrl.dispose();
    optsCtrl.dispose();
    ansIdxCtrl.dispose();
    ansTextCtrl.dispose();
    expCtrl.dispose();
    chapterCtrl.dispose();

    if (saved != null) {
      await widget.state.updateQuestion(widget.bankId, saved);
      if (mounted) setState(() {});
    }
  }
}
