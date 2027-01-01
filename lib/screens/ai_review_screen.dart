import 'dart:convert';
import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/llm_client.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/markdown_math_view.dart';
import '../widgets/mini_components.dart';

class _ReviewIssue {
  final int questionIndex; // 0-based
  final String issue;
  final String suggestion;
  final String? newStem;
  final List<String>? newOptions;
  final String? newExplanation;
  final List<int>? newAnswerIndices;
  bool selected = true;

  _ReviewIssue({
    required this.questionIndex,
    required this.issue,
    required this.suggestion,
    this.newStem,
    this.newOptions,
    this.newExplanation,
    this.newAnswerIndices,
  });

  bool get hasPatch =>
      (newStem != null && newStem!.trim().isNotEmpty) ||
      (newOptions != null && newOptions!.isNotEmpty) ||
      (newExplanation != null && newExplanation!.trim().isNotEmpty) ||
      (newAnswerIndices != null && newAnswerIndices!.isNotEmpty);
}

/// 独立的 AI 题库质量复核界面：全量分批质检、修改前后 Diff 预览与勾选应用
class AiReviewScreen extends StatefulWidget {
  final AppState state;
  final String bankId;
  const AiReviewScreen({super.key, required this.state, required this.bankId});

  @override
  State<AiReviewScreen> createState() => _AiReviewScreenState();
}

class _AiReviewScreenState extends State<AiReviewScreen> {
  static const int _batchSize = 20;

  bool _loading = false;
  bool _applying = false;
  int _batchDone = 0;
  int _batchTotal = 0;
  String _rawMarkdown = '';
  String _error = '';
  List<_ReviewIssue> _issues = [];

  QuestionBank? get _bank {
    for (final b in widget.state.banks) {
      if (b.id == widget.bankId) return b;
    }
    return null;
  }

  @override
  void initState() {
    super.initState();
    _runReview();
  }

  Future<void> _runReview() async {
    final bank = _bank;
    if (bank == null) return;
    final total = bank.questions.length;
    final batches = (total + _batchSize - 1) ~/ _batchSize;

    setState(() {
      _loading = true;
      _batchDone = 0;
      _batchTotal = batches;
      _error = '';
      _rawMarkdown = '';
      _issues = [];
    });

    final allIssues = <_ReviewIssue>[];
    final fallbackNotes = StringBuffer();

    try {
      for (int b = 0; b < batches; b++) {
        if (!mounted) return;
        final start = b * _batchSize;
        final end = (start + _batchSize > total) ? total : start + _batchSize;
        final slice = bank.questions.sublist(start, end);
        final payload = List.generate(slice.length, (i) {
          final q = slice[i];
          return {
            'index': start + i,
            'type': q.type.label,
            'stem': q.stem,
            'options': q.options,
            'answerIndices': q.answerIndices,
            'explanation': q.explanation,
          };
        });

        final res = await LlmClientService.chat(
          provider: widget.state.activeProvider,
          systemPrompt:
              '你是题库质检专家。请检查题目歧义、缺失解析、答案疑似错误、选项错误或错别字。'
              '请尽量仅输出 JSON 数组，每项格式为：'
              '{"questionIndex":0,"issue":"问题描述","suggestion":"修改建议","newStem":null,"newOptions":null,"newExplanation":"补充后的解析或null","newAnswerIndices":null}。'
              '注意 questionIndex 必须使用输入中每道题的 index 字段（0-based）。',
          userPrompt:
              '题库《${bank.title}》第 ${start + 1}–$end 题（共 $total 题）：\n${jsonEncode(payload)}',
          maxTokens: 2000,
        );
        await widget.state
            .logUsage(provider: widget.state.activeProvider, resp: res);
        if (!mounted) return;

        final parsed = _parseIssues(res.text, total);
        if (parsed.isNotEmpty) {
          allIssues.addAll(parsed);
        } else if (res.text.trim().isNotEmpty &&
            !res.text.trim().startsWith('[]')) {
          fallbackNotes.writeln('### 第 ${start + 1}–$end 题');
          fallbackNotes.writeln(res.text.trim());
          fallbackNotes.writeln();
        }
        setState(() {
          _batchDone = b + 1;
          _issues = List.from(allIssues);
        });
      }
      if (!mounted) return;
      setState(() {
        if (allIssues.isEmpty && fallbackNotes.isNotEmpty) {
          _rawMarkdown = fallbackNotes.toString().trim();
        }
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _error = LlmClientService.formatFriendlyError(e));
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  List<_ReviewIssue> _parseIssues(String raw, int maxLen) {
    try {
      var s = raw.trim();
      final start = s.indexOf('[');
      final end = s.lastIndexOf(']');
      if (start < 0 || end <= start) return [];
      s = s.substring(start, end + 1);
      final list = jsonDecode(s);
      if (list is! List) return [];
      final out = <_ReviewIssue>[];
      for (final item in list) {
        if (item is! Map) continue;
        final idx = (item['questionIndex'] as num?)?.toInt() ?? -1;
        if (idx < 0 || idx >= maxLen) continue;
        List<int>? ansIdx;
        if (item['newAnswerIndices'] is List) {
          ansIdx = (item['newAnswerIndices'] as List)
              .whereType<num>()
              .map((e) => e.toInt())
              .toList();
        }
        List<String>? opts;
        if (item['newOptions'] is List) {
          final rawOpts = (item['newOptions'] as List)
              .map((e) => e.toString().trim())
              .where((e) => e.isNotEmpty)
              .toList();
          if (rawOpts.isNotEmpty) opts = rawOpts;
        }
        out.add(_ReviewIssue(
          questionIndex: idx,
          issue: (item['issue'] ?? '').toString(),
          suggestion: (item['suggestion'] ?? '').toString(),
          newStem: item['newStem']?.toString(),
          newOptions: opts,
          newExplanation: item['newExplanation']?.toString(),
          newAnswerIndices: ansIdx,
        ));
      }
      return out;
    } catch (_) {
      return [];
    }
  }

  Future<void> _applySelected() async {
    final bank = _bank;
    if (bank == null) return;
    final picked = _issues.where((e) => e.selected && e.hasPatch).toList();
    if (picked.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先勾选包含可应用修改项的问题')),
      );
      return;
    }
    setState(() => _applying = true);
    try {
      int applied = 0;
      for (final it in picked) {
        if (it.questionIndex < 0 || it.questionIndex >= bank.questions.length) {
          continue;
        }
        final orig = bank.questions[it.questionIndex];
        final updated = orig.copyWith(
          stem: (it.newStem != null && it.newStem!.trim().isNotEmpty)
              ? it.newStem!.trim()
              : orig.stem,
          options: (it.newOptions != null && it.newOptions!.isNotEmpty)
              ? it.newOptions!
              : orig.options,
          explanation: (it.newExplanation != null &&
                  it.newExplanation!.trim().isNotEmpty)
              ? it.newExplanation!.trim()
              : orig.explanation,
          answerIndices:
              (it.newAnswerIndices != null && it.newAnswerIndices!.isNotEmpty)
                  ? it.newAnswerIndices!
                  : orig.answerIndices,
        );
        await widget.state.updateQuestion(widget.bankId, updated);
        applied++;
      }
      if (!mounted) return;
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        SnackBar(content: Text('已应用 $applied 项修改')),
      );
      setState(() {
        _issues.removeWhere((e) => e.selected && e.hasPatch);
      });
    } finally {
      if (mounted) setState(() => _applying = false);
    }
  }

  String _formatAns(List<int> indices) =>
      indices.map((i) => String.fromCharCode(65 + i)).join(', ');

  Widget _diffBlock(String label, String before, String after, AppPalette p) {
    return Container(
      margin: const EdgeInsets.only(top: 6),
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        color: p.bg,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: p.line),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            label,
            style: TextStyle(
              fontSize: 11,
              fontWeight: FontWeight.w700,
              color: p.textMuted,
            ),
          ),
          const SizedBox(height: 3),
          Text(
            '- ${before.isEmpty ? "（空）" : before}',
            style: TextStyle(fontSize: 11.5, color: p.danger),
          ),
          const SizedBox(height: 2),
          Text(
            '+ $after',
            style: const TextStyle(fontSize: 11.5, color: Color(0xFF059669)),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final bank = _bank;
    final selectedCount = _issues.where((e) => e.selected && e.hasPatch).length;

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        title: const Text('AI 复核题库质量'),
        actions: [
          IconButton(
            tooltip: '重新复核',
            icon: const Icon(Icons.refresh_rounded),
            onPressed: _loading ? null : _runReview,
          ),
        ],
      ),
      body: _loading
          ? Center(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const CircularProgressIndicator(),
                  const SizedBox(height: 12),
                  Text(
                    _batchTotal > 1
                        ? '正在全量分批复核（$_batchDone / $_batchTotal 批）…'
                        : '正在分析题目质量…',
                  ),
                ],
              ),
            )
          : EdgeFadeOverlay(
              bgColor: p.bg,
              child: Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 760),
                  child: ListView(
              padding: const EdgeInsets.fromLTRB(16, 12, 16, 100),
              children: [
                if (_error.isNotEmpty)
                  GlassCard(
                    palette: p,
                    surfaceMode: s.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(16),
                    child: Text(_error, style: TextStyle(color: p.danger)),
                  ),
                if (_rawMarkdown.isNotEmpty)
                  GlassCard(
                    palette: p,
                    surfaceMode: s.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(16),
                    child: MarkdownMathView(
                      text: _rawMarkdown,
                      palette: p,
                      fontSize: 13.5,
                    ),
                  ),
                if (_issues.isNotEmpty) ...[
                  Row(
                    children: [
                      Text(
                        '发现 ${_issues.length} 处待检查',
                        style: TextStyle(
                          fontSize: 14,
                          fontWeight: FontWeight.w700,
                          color: p.textPrimary,
                        ),
                      ),
                      const Spacer(),
                      TextButton(
                        onPressed: () {
                          final allOn = _issues.every((e) => e.selected);
                          setState(() {
                            for (final it in _issues) {
                              it.selected = !allOn;
                            }
                          });
                        },
                        child: Text(
                          _issues.every((e) => e.selected) ? '清空' : '全选',
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 6),
                  ..._issues.map((it) {
                    final q = (bank != null &&
                            it.questionIndex >= 0 &&
                            it.questionIndex < bank.questions.length)
                        ? bank.questions[it.questionIndex]
                        : null;
                    return GlassCard(
                      palette: p,
                      surfaceMode: s.settings.surfaceMode,
                      margin: const EdgeInsets.only(bottom: 10),
                      borderRadius: BorderRadius.circular(16),
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Checkbox(
                            value: it.selected,
                            activeColor: p.bar,
                            onChanged: (v) =>
                                setState(() => it.selected = v ?? false),
                          ),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  '第 ${it.questionIndex + 1} 题 · ${it.issue}',
                                  style: TextStyle(
                                    fontSize: 13.5,
                                    fontWeight: FontWeight.w700,
                                    color: p.textPrimary,
                                  ),
                                ),
                                if (q != null) ...[
                                  const SizedBox(height: 4),
                                  Text(
                                    q.stem,
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis,
                                    style: TextStyle(
                                      fontSize: 12,
                                      color: p.textMuted,
                                    ),
                                  ),
                                ],
                                const SizedBox(height: 6),
                                Text(
                                  '建议：${it.suggestion}',
                                  style: TextStyle(
                                    fontSize: 12.5,
                                    color: p.textSecondary,
                                  ),
                                ),
                                if (q != null &&
                                    it.newStem != null &&
                                    it.newStem!.trim().isNotEmpty)
                                  _diffBlock('题干变更', q.stem, it.newStem!.trim(), p),
                                if (q != null &&
                                    it.newOptions != null &&
                                    it.newOptions!.isNotEmpty)
                                  _diffBlock(
                                    '选项变更',
                                    q.options.join(' | '),
                                    it.newOptions!.join(' | '),
                                    p,
                                  ),
                                if (q != null &&
                                    it.newAnswerIndices != null &&
                                    it.newAnswerIndices!.isNotEmpty)
                                  _diffBlock(
                                    '答案变更',
                                    _formatAns(q.answerIndices),
                                    _formatAns(it.newAnswerIndices!),
                                    p,
                                  ),
                                if (q != null &&
                                    it.newExplanation != null &&
                                    it.newExplanation!.trim().isNotEmpty)
                                  _diffBlock(
                                    '解析变更',
                                    q.explanation.trim(),
                                    it.newExplanation!.trim(),
                                    p,
                                  ),
                                if (it.hasPatch) ...[
                                  const SizedBox(height: 6),
                                  PillBadge(
                                    text: '可一键应用修改',
                                    color: p.bar,
                                  ),
                                ],
                              ],
                            ),
                          ),
                        ],
                      ),
                    );
                  }),
                ],
                if (!_loading &&
                    _error.isEmpty &&
                    _rawMarkdown.isEmpty &&
                    _issues.isEmpty)
                  GlassCard(
                    palette: p,
                    surfaceMode: s.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(16),
                    child: const Text('暂未发现明显问题。'),
                  ),
              ],
            ),
                ),
              ),
            ),
      bottomNavigationBar: _issues.isEmpty
          ? null
          : SafeArea(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
                child: MiniBtn(
                  label: _applying ? '正在应用…' : '应用所选修改（$selectedCount）',
                  palette: p,
                  primary: true,
                  padding: const EdgeInsets.symmetric(vertical: 13),
                  onTap: _applying ? null : _applySelected,
                ),
              ),
            ),
    );
  }
}
