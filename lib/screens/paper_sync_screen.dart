import 'package:flutter/material.dart';
import '../theme/app_theme.dart';
import 'package:flutter/services.dart';
import '../models/models.dart';
import '../services/paper_sync_service.dart';
import '../state/app_state.dart';
import '../widgets/mini_components.dart';

/// 纸质试卷 / 笔记反向联动页面（生成题号映射码 + 批量勾选纸质卷错题回流错题本）
class PaperSyncScreen extends StatefulWidget {
  final AppState state;
  final QuestionBank bank;

  const PaperSyncScreen({
    super.key,
    required this.state,
    required this.bank,
  });

  @override
  State<PaperSyncScreen> createState() => _PaperSyncScreenState();
}

class _PaperSyncScreenState extends State<PaperSyncScreen> {
  final TextEditingController _wrongInputCtrl = TextEditingController();
  final Set<int> _selectedNumbers = {};
  bool _saving = false;

  AppState get state => widget.state;

  @override
  void dispose() {
    _wrongInputCtrl.dispose();
    super.dispose();
  }

  void _applyTextRange() {
    final parsed = PaperSyncService.parseWrongNumbers(
      _wrongInputCtrl.text,
      maxNumber: widget.bank.questions.length,
    );
    setState(() {
      _selectedNumbers
        ..clear()
        ..addAll(parsed);
    });
  }

  Future<void> _syncWrongToBook() async {
    if (_selectedNumbers.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先选择或输入纸质卷做错的题号')),
      );
      return;
    }
    setState(() => _saving = true);
    int synced = 0;
    for (final num1 in _selectedNumbers) {
      final idx = num1 - 1;
      if (idx < 0 || idx >= widget.bank.questions.length) continue;
      final q = widget.bank.questions[idx];
      await state.recordAnswer(
        bankId: widget.bank.id,
        questionId: q.id,
        isCorrect: false,
      );
      synced++;
    }
    if (!mounted) return;
    setState(() => _saving = false);
    ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
      SnackBar(content: Text('已将 $synced 道纸质卷错题同步进错题本并更新 FSRS 调度')),
    );
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    final mapCode = PaperSyncService.encodePaperMap(widget.bank);
    final total = widget.bank.questions.length;

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('纸质卷反向联动')),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: SafeArea(
        top: false,
        child: ListView(
        padding: const EdgeInsets.only(bottom: 48),
        children: [
          PageHead(
            palette: p,
            tag: '线下联动',
            title: '纸质卷错题回流',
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
                        Text(
                          widget.bank.title,
                          style: TextStyle(
                            fontSize: 15.5,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          '共 $total 题，线下做完纸质模拟卷后输入或勾选错题题号，一键回流 App 错题本。',
                          style: TextStyle(
                            fontSize: 12.5,
                            fontFeatures: const [FontFeature.tabularFigures()],
                            color: p.textMuted,
                          ),
                        ),
                        const SizedBox(height: 10),
                        OutlinedButton.icon(
                          onPressed: () async {
                            await Clipboard.setData(ClipboardData(text: mapCode));
                            if (!mounted) return;
                            ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                              const SnackBar(content: Text('已复制试卷题号映射码')),
                            );
                          },
                          icon: const Icon(Icons.qr_code_2_rounded, size: 18),
                          label: const Text('复制试卷题号映射码', maxLines: 1, overflow: TextOverflow.ellipsis),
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
                          '快速输入错题号（支持 2, 5, 11-13）',
                          style: TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary,
                          ),
                        ),
                        const SizedBox(height: 8),
                        Row(
                          children: [
                            Expanded(
                              child: TextField(
                                controller: _wrongInputCtrl,
                                decoration: InputDecoration(
                                  hintText: '例如：2, 5, 11-13',
                                  filled: true,
                                  fillColor: p.bg,
                                  border: OutlineInputBorder(
                                    borderRadius: BorderRadius.circular(14),
                                    borderSide: BorderSide.none,
                                  ),
                                ),
                              ),
                            ),
                            const SizedBox(width: 8),
                            FilledButton.tonal(
                              onPressed: _applyTextRange,
                              child: const Text('识别'),
                            ),
                          ],
                        ),
                        const SizedBox(height: 14),
                        Wrap(
                          spacing: 6,
                          runSpacing: 6,
                          children: List.generate(total.clamp(0, 120), (i) {
                            final num1 = i + 1;
                            final selected = _selectedNumbers.contains(num1);
                            return FilterChip(
                              label: Text('$num1'),
                              selected: selected,
                              onSelected: (v) {
                                setState(() {
                                  if (v) {
                                    _selectedNumbers.add(num1);
                                  } else {
                                    _selectedNumbers.remove(num1);
                                  }
                                });
                              },
                            );
                          }),
                        ),
                        const SizedBox(height: 14),
                        Semantics(
                          label: '将已选 ${_selectedNumbers.length} 道纸质卷错题同步进错题本',
                          child: FilledButton.icon(
                            onPressed: _saving ? null : _syncWrongToBook,
                            icon: const Icon(Icons.sync_rounded),
                            label: Text(
                              _saving
                                  ? '同步中…'
                                  : '同步 ${_selectedNumbers.length} 道错题进错题本',
                              style: const TextStyle(
                                fontFeatures: [FontFeature.tabularFigures()],
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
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
