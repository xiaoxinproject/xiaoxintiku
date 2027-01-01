import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/batch_parse.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import '../widgets/question_images.dart';
import 'editor_screen.dart';

/// 合并版制题页：支持「批量文本解析」与「手工逐题录入」双模式切换
class MakerScreen extends StatefulWidget {
  final AppState state;
  final int initialTab; // 0 = 批量文本, 1 = 手工录入
  const MakerScreen({super.key, required this.state, this.initialTab = 0});

  @override
  State<MakerScreen> createState() => _MakerScreenState();
}

class _MakerScreenState extends State<MakerScreen> {
  late int _tab;
  final _titleCtrl = TextEditingController(text: '新建题库');
  final _rawCtrl = TextEditingController();
  List<Question> _preview = [];

  // 手工单题录入字段
  QuestionType _qType = QuestionType.singleChoice;
  final _stemCtrl = TextEditingController();
  final _optsCtrl = TextEditingController();
  final _ansIdxCtrl = TextEditingController(text: '0');
  final _ansTextCtrl = TextEditingController();
  final _expCtrl = TextEditingController();
  final _chapterCtrl = TextEditingController();
  final List<Question> _manualDraft = [];
  List<String> _manualImages = [];

  @override
  void initState() {
    super.initState();
    _tab = widget.initialTab;
  }

  @override
  void dispose() {
    _titleCtrl.dispose();
    _rawCtrl.dispose();
    _stemCtrl.dispose();
    _optsCtrl.dispose();
    _ansIdxCtrl.dispose();
    _ansTextCtrl.dispose();
    _expCtrl.dispose();
    _chapterCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.state.palette;
    final questions = _tab == 0 ? _preview : _manualDraft;

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('手工与批量录题')),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: ListView(
        padding: const EdgeInsets.only(bottom: 36),
        children: [
          PageHead(
            palette: p,
            tag: '制题',
            title: _tab == 0 ? '批量文本解析' : '手工逐题录入',
            bottom: Container(
              padding: const EdgeInsets.all(3),
              decoration: BoxDecoration(
                color: p.bg,
                borderRadius: BorderRadius.circular(12),
                border: Border.all(color: p.line),
              ),
              child: Row(
                children: [
                  _segBtn(0, '批量文本', p),
                  _segBtn(1, '手工录题', p),
                ],
              ),
            ),
          ),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 760),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    TextField(
                      controller: _titleCtrl,
                      decoration: InputDecoration(
                        labelText: '题库标题',
                        filled: true,
                        fillColor: p.card,
                        border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                      ),
                    ),
                    const SizedBox(height: 12),
                    if (_tab == 0) _buildBatchPane(p) else _buildManualPane(p),
                    const SizedBox(height: 14),
                    MiniBtn(
                      label: '保存入库 (${questions.length} 题)',
                      palette: p,
                      primary: true,
                      onTap: questions.isEmpty ? null : () => _saveBank(questions),
                    ),
                    if (_tab == 1) ...[
                      const SizedBox(height: 10),
                      MiniBtn(
                        label: '直接创建空白题库并进入编辑器',
                        palette: p,
                        onTap: _createBlankAndEdit,
                      ),
                    ],
                    if (questions.isNotEmpty) ...[
                      const SizedBox(height: 14),
                      ...List.generate(questions.length, (i) {
                        final q = questions[i];
                        return GlassCard(
                          palette: p,
                          surfaceMode: widget.state.settings.surfaceMode,
                          margin: const EdgeInsets.only(bottom: 8),
                          padding: const EdgeInsets.all(12),
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    PillBadge(text: '${i + 1}. ${q.type.label}', color: p.bar),
                                    const SizedBox(height: 4),
                                    Text(
                                      q.stem,
                                      style: TextStyle(
                                        fontWeight: FontWeight.w600,
                                        color: p.textPrimary,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                              if (_tab == 1)
                                IconButton(
                                  icon: Icon(Icons.close_rounded, size: 18, color: p.textMuted),
                                  onPressed: () => setState(() => _manualDraft.removeAt(i)),
                                ),
                            ],
                          ),
                        );
                      }),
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

  Widget _segBtn(int idx, String label, AppPalette p) {
    final active = _tab == idx;
    return Expanded(
      child: GestureDetector(
        onTap: () => setState(() => _tab = idx),
        child: Container(
          padding: const EdgeInsets.symmetric(vertical: 8),
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: active ? p.card : Colors.transparent,
            borderRadius: BorderRadius.circular(9),
            boxShadow: active
                ? [
                    BoxShadow(
                      color: Colors.black.withValues(alpha: 0.06),
                      blurRadius: 6,
                      offset: const Offset(0, 2),
                    ),
                  ]
                : null,
          ),
          child: Text(
            label,
            style: TextStyle(
              fontSize: 13,
              fontWeight: active ? FontWeight.w700 : FontWeight.w500,
              color: active ? p.textPrimary : p.textMuted,
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildBatchPane(AppPalette p) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        TextField(
          controller: _rawCtrl,
          maxLines: 10,
          style: TextStyle(fontSize: 13, color: p.textPrimary),
          decoration: InputDecoration(
            hintText: '1. 题干内容\nA. 选项一\nB. 选项二\nC. 选项三\nD. 选项四\n答案：C\n解析：解析内容',
            filled: true,
            fillColor: p.card,
            border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
          ),
        ),
        const SizedBox(height: 10),
        MiniBtn(
          label: '预览解析',
          palette: p,
          onTap: () => setState(() => _preview = BatchParseService.parse(_rawCtrl.text)),
        ),
      ],
    );
  }

  Widget _buildManualPane(AppPalette p) {
    final isChoice =
        _qType == QuestionType.singleChoice || _qType == QuestionType.multipleChoice;
    return GlassCard(
      palette: p,
      surfaceMode: widget.state.settings.surfaceMode,
      borderRadius: BorderRadius.circular(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          DropdownButtonFormField<QuestionType>(
            value: _qType,
            decoration: const InputDecoration(labelText: '题型'),
            items: QuestionType.values
                .map((e) => DropdownMenuItem(value: e, child: Text(e.label)))
                .toList(),
            onChanged: (v) {
              if (v != null) setState(() => _qType = v);
            },
          ),
          TextField(
            controller: _stemCtrl,
            maxLines: 3,
            decoration: const InputDecoration(labelText: '题干'),
          ),
          if (isChoice) ...[
            TextField(
              controller: _optsCtrl,
              maxLines: 4,
              decoration: const InputDecoration(labelText: '选项（每行一个）'),
            ),
            TextField(
              controller: _ansIdxCtrl,
              decoration: const InputDecoration(labelText: '正确选项下标（从 0 开始，逗号分隔）'),
            ),
          ] else
            TextField(
              controller: _ansTextCtrl,
              decoration: const InputDecoration(labelText: '参考答案（多项用 / 分隔）'),
            ),
          TextField(
            controller: _expCtrl,
            maxLines: 2,
            decoration: const InputDecoration(labelText: '解析'),
          ),
          TextField(
            controller: _chapterCtrl,
            decoration: const InputDecoration(labelText: '章节'),
          ),
          const SizedBox(height: 12),
          QuestionImageEditorBar(
            images: _manualImages,
            palette: p,
            onChanged: (next) => setState(() => _manualImages = next),
          ),
          MiniBtn(
            label: '＋ 加入待保存列表',
            palette: p,
            onTap: _addManualQuestion,
          ),
        ],
      ),
    );
  }

  void _addManualQuestion() {
    final stem = _stemCtrl.text.trim();
    if (stem.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先填写题干')),
      );
      return;
    }
    final isChoice =
        _qType == QuestionType.singleChoice || _qType == QuestionType.multipleChoice;
    final opts = _optsCtrl.text
        .split('\n')
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .toList();
    final idxs = _ansIdxCtrl.text
        .split(',')
        .map((e) => int.tryParse(e.trim()))
        .whereType<int>()
        .where((i) => i >= 0 && (opts.isEmpty || i < opts.length))
        .toList();
    final ansList = _ansTextCtrl.text
        .split('/')
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .toList();

    setState(() {
      _manualDraft.add(Question(
        id: 'q_${DateTime.now().microsecondsSinceEpoch}',
        type: _qType,
        stem: stem,
        options: isChoice ? opts : const [],
        answerIndices: isChoice ? (idxs.isEmpty ? [0] : idxs) : const [],
        correctAnswers: isChoice ? const [] : ansList,
        explanation: _expCtrl.text.trim(),
        chapter: _chapterCtrl.text.trim(),
        images: List<String>.from(_manualImages),
      ));
      _stemCtrl.clear();
      _optsCtrl.clear();
      _ansIdxCtrl.text = '0';
      _ansTextCtrl.clear();
      _expCtrl.clear();
      _manualImages = [];
    });
  }

  Future<void> _saveBank(List<Question> qs) async {
    final now = DateTime.now().millisecondsSinceEpoch;
    final title = _titleCtrl.text.trim().isEmpty ? '新建题库' : _titleCtrl.text.trim();
    await widget.state.addOrUpdateBank(QuestionBank(
      id: 'bank_maker_$now',
      title: title,
      createdAt: now,
      updatedAt: now,
      questions: List<Question>.from(qs),
    ));
    if (mounted) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        SnackBar(content: Text('已入库 ${qs.length} 道题')),
      );
      Navigator.pop(context);
    }
  }

  Future<void> _createBlankAndEdit() async {
    final now = DateTime.now().millisecondsSinceEpoch;
    final title = _titleCtrl.text.trim().isEmpty ? '新建题库' : _titleCtrl.text.trim();
    final b = QuestionBank(
      id: 'bank_$now',
      title: title,
      createdAt: now,
      updatedAt: now,
    );
    await widget.state.addOrUpdateBank(b);
    if (mounted) {
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(builder: (_) => EditorScreen(state: widget.state, bankId: b.id)),
      );
    }
  }
}
