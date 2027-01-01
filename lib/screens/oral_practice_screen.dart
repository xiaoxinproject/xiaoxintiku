import 'package:flutter/material.dart';
import '../theme/app_theme.dart';
import '../models/models.dart';
import '../services/oral_grader_service.dart';
import '../state/app_state.dart';
import '../widgets/mini_components.dart';

/// 口述/语音背诵与踩点即时批改页面（使用系统输入法语音听写免打字）
class OralPracticeScreen extends StatefulWidget {
  final AppState state;
  final QuestionBank bank;

  const OralPracticeScreen({
    super.key,
    required this.state,
    required this.bank,
  });

  @override
  State<OralPracticeScreen> createState() => _OralPracticeScreenState();
}

class _OralPracticeScreenState extends State<OralPracticeScreen> {
  final TextEditingController _ctrl = TextEditingController();
  late List<Question> _questions;
  int _idx = 0;
  OralGradeResult? _result;

  AppState get state => widget.state;

  @override
  void initState() {
    super.initState();
    final nonChoice =
        widget.bank.questions.where((q) => q.options.isEmpty).toList();
    _questions = nonChoice.isNotEmpty ? nonChoice : widget.bank.questions;
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  Future<void> _gradeCurrent() async {
    final q = _questions[_idx];
    final res = OralGraderService.grade(q, _ctrl.text);
    setState(() => _result = res);
    await state.recordAnswer(
      bankId: widget.bank.id,
      questionId: q.id,
      isCorrect: res.passed,
    );
  }

  void _move(int delta) {
    final next = (_idx + delta).clamp(0, _questions.length - 1);
    if (next == _idx) return;
    setState(() {
      _idx = next;
      _ctrl.clear();
      _result = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    if (_questions.isEmpty) {
      return Scaffold(
        backgroundColor: p.bg,
        appBar: AppBar(title: const Text('口述背诵批改')),
        body: const Center(child: Text('当前题库暂无可背诵题目')),
      );
    }
    final q = _questions[_idx];
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: Text('口述背诵 · ${_idx + 1}/${_questions.length}')),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: SafeArea(
        top: false,
        child: ListView(
        padding: const EdgeInsets.only(bottom: 40),
        children: [
          PageHead(
            palette: p,
            tag: '语音背诵',
            title: '口述踩点批改',
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
            child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 720),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  GlassCard(
                    palette: p,
                    surfaceMode: state.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(20),
                    padding: const EdgeInsets.all(16),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        PillBadge(text: q.type.label, color: p.bar),
                        const SizedBox(height: 10),
                        Text(
                          q.stem,
                          style: TextStyle(
                            fontSize: 16,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary,
                            height: 1.45,
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 14),
                  GlassCard(
                    palette: p,
                    surfaceMode: state.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(20),
                    padding: const EdgeInsets.all(16),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Text(
                          '使用键盘上的麦克风图标语音口述，或直接输入要点：',
                          style: TextStyle(fontSize: 12.5, color: p.textMuted),
                        ),
                        const SizedBox(height: 10),
                        TextField(
                          controller: _ctrl,
                          minLines: 4,
                          maxLines: 8,
                          decoration: InputDecoration(
                            hintText: '请口述或输入你的答案要点…',
                            filled: true,
                            fillColor: p.bg,
                            border: OutlineInputBorder(
                              borderRadius: BorderRadius.circular(14),
                              borderSide: BorderSide.none,
                            ),
                          ),
                        ),
                        const SizedBox(height: 12),
                        FilledButton.icon(
                          onPressed: _gradeCurrent,
                          icon: const Icon(Icons.fact_check_rounded),
                          label: const Text('踩点即时批改'),
                        ),
                      ],
                    ),
                  ),
                  if (_result != null) ...[
                    const SizedBox(height: 14),
                    GlassCard(
                      palette: p,
                      surfaceMode: state.settings.surfaceMode,
                      borderRadius: BorderRadius.circular(20),
                      padding: const EdgeInsets.all(16),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              Semantics(
                                label: '采分点匹配度 ${_result!.scorePercent}%，${_result!.passed ? '已通过' : '待巩固'}',
                                child: Text(
                                  '采分点匹配度：${_result!.scorePercent}%',
                                  style: TextStyle(
                                    fontSize: 16,
                                    fontWeight: FontWeight.w800,
                                    fontFeatures: const [FontFeature.tabularFigures()],
                                    color: _result!.passed ? p.success : p.danger,
                                  ),
                                ),
                              ),
                              const Spacer(),
                              PillBadge(
                                text: _result!.passed ? '通过' : '待巩固',
                                color: _result!.passed ? p.success : p.danger,
                              ),
                            ],
                          ),
                          if (_result!.hitKeywords.isNotEmpty) ...[
                            const SizedBox(height: 10),
                            Text('已踩中：',
                                style: TextStyle(
                                    fontSize: 12.5,
                                    fontWeight: FontWeight.w700,
                                    color: p.success)),
                            const SizedBox(height: 6),
                            Wrap(
                              spacing: 6,
                              runSpacing: 6,
                              children: _result!.hitKeywords
                                  .map((k) => PillBadge(text: k, color: p.success))
                                  .toList(),
                            ),
                          ],
                          if (_result!.missedKeywords.isNotEmpty) ...[
                            const SizedBox(height: 10),
                            Text('遗漏要点：',
                                style: TextStyle(
                                    fontSize: 12.5,
                                    fontWeight: FontWeight.w700,
                                    color: p.danger)),
                            const SizedBox(height: 6),
                            Wrap(
                              spacing: 6,
                              runSpacing: 6,
                              children: _result!.missedKeywords
                                  .map((k) => PillBadge(text: k, color: p.danger))
                                  .toList(),
                            ),
                          ],
                          if (q.correctAnswers.isNotEmpty) ...[
                            const SizedBox(height: 12),
                            Text(
                              '参考答案：${q.correctAnswers.join('；')}',
                              style: TextStyle(
                                fontSize: 13,
                                color: p.textPrimary,
                                height: 1.45,
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ],
                  const SizedBox(height: 16),
                  Row(
                    children: [
                      Expanded(
                        child: OutlinedButton(
                          onPressed: _idx > 0 ? () => _move(-1) : null,
                          child: const Text('上一题', maxLines: 1, overflow: TextOverflow.ellipsis),
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: FilledButton(
                          onPressed:
                              _idx < _questions.length - 1 ? () => _move(1) : null,
                          child: const Text('下一题'),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
          ),
        ],
      ),
      ),
      ),
    );
  }
}
