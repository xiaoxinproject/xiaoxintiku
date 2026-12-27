import 'package:flutter/material.dart';
import '../services/cloze_parser.dart';
import '../theme/app_theme.dart';
import 'markdown_math_view.dart';

/// 支持点击显隐的背诵挖空文本组件（可用于普通做题与闪卡正反面）
class ClozeText extends StatefulWidget {
  final String text;
  final AppPalette palette;
  final double fontSize;
  final bool revealAll;
  final bool bold;
  final String surfaceMode;

  const ClozeText({
    super.key,
    required this.text,
    required this.palette,
    this.fontSize = 16,
    this.revealAll = false,
    this.bold = false,
    this.surfaceMode = 'solid',
  });

  @override
  State<ClozeText> createState() => _ClozeTextState();
}

class _ClozeTextState extends State<ClozeText> {
  final Set<int> _revealed = {};

  @override
  void didUpdateWidget(covariant ClozeText oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.text != widget.text) {
      _revealed.clear();
    }
  }

  @override
  Widget build(BuildContext context) {
    if (!ClozeParser.hasCloze(widget.text)) {
      return Text(
        MarkdownMathView.formatInlineMath(widget.text),
        style: TextStyle(
          fontSize: widget.fontSize,
          fontWeight: widget.bold ? FontWeight.w700 : FontWeight.w400,
          color: widget.palette.textPrimary,
          height: 1.55,
        ),
      );
    }

    final segments = ClozeParser.parse(widget.text);
    int clozeOrdinal = 0;
    final spans = <InlineSpan>[];

    for (final seg in segments) {
      if (!seg.isCloze) {
        spans.add(TextSpan(text: MarkdownMathView.formatInlineMath(seg.text)));
      } else {
        final ord = clozeOrdinal++;
        final open = widget.revealAll || _revealed.contains(ord);
        spans.add(WidgetSpan(
          alignment: PlaceholderAlignment.middle,
          child: GestureDetector(
            onTap: () {
              setState(() {
                if (_revealed.contains(ord)) {
                  _revealed.remove(ord);
                } else {
                  _revealed.add(ord);
                }
              });
            },
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 180),
              margin: const EdgeInsets.symmetric(horizontal: 2, vertical: 1),
              padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 2),
              decoration: BoxDecoration(
                gradient: (widget.surfaceMode == 'liquid' ||
                        widget.surfaceMode == 'frosted')
                    ? LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: open
                            ? [
                                widget.palette.success.withValues(
                                    alpha: widget.surfaceMode == 'liquid'
                                        ? 0.24
                                        : 0.18),
                                widget.palette.card.withValues(
                                    alpha: widget.surfaceMode == 'liquid'
                                        ? 0.42
                                        : 0.65),
                              ]
                            : [
                                widget.palette.bar.withValues(
                                    alpha: widget.surfaceMode == 'liquid'
                                        ? 0.26
                                        : 0.18),
                                widget.palette.card.withValues(
                                    alpha: widget.surfaceMode == 'liquid'
                                        ? 0.40
                                        : 0.62),
                              ],
                      )
                    : null,
                color: (widget.surfaceMode == 'liquid' ||
                        widget.surfaceMode == 'frosted')
                    ? null
                    : (open
                        ? Color.alphaBlend(
                            widget.palette.success.withValues(alpha: 0.14),
                            widget.palette.card,
                          )
                        : Color.alphaBlend(
                            widget.palette.bar.withValues(alpha: 0.12),
                            widget.palette.card,
                          )),
                borderRadius: BorderRadius.circular(8),
                border: Border.all(
                  color: open
                      ? widget.palette.success.withValues(
                          alpha: widget.surfaceMode == 'liquid' ? 0.72 : 0.85)
                      : widget.palette.bar.withValues(
                          alpha: widget.surfaceMode == 'liquid' ? 0.65 : 0.80),
                  width: widget.surfaceMode == 'liquid' ? 1.15 : 1.0,
                ),
                boxShadow: widget.surfaceMode == 'liquid'
                    ? [
                        BoxShadow(
                          color: (open
                                  ? widget.palette.success
                                  : widget.palette.bar)
                              .withValues(alpha: 0.18),
                          blurRadius: 8,
                          offset: const Offset(0, 2),
                        ),
                      ]
                    : null,
              ),
              child: Text(
                open
                    ? MarkdownMathView.formatInlineMath(seg.text)
                    : (seg.hint != null && seg.hint!.isNotEmpty
                        ? '[${seg.hint}]'
                        : '  点击显隐  '),
                style: TextStyle(
                  fontSize: widget.fontSize - 1,
                  fontWeight: FontWeight.w700,
                  color: open ? widget.palette.success : widget.palette.bar,
                  height: 1.25,
                ),
              ),
            ),
          ),
        ));
      }
    }

    return RichText(
      text: TextSpan(
        style: TextStyle(
          fontSize: widget.fontSize,
          fontWeight: widget.bold ? FontWeight.w700 : FontWeight.w400,
          color: widget.palette.textPrimary,
          height: 1.6,
        ),
        children: spans,
      ),
    );
  }
}

/// 持久化挖空遮罩位置编辑器（支持新增遮罩、移除已有遮罩、直接改原文）
Future<String?> showClozeEditorSheet({
  required BuildContext context,
  required AppPalette palette,
  required String initialText,
  required String title,
}) async {
  return showModalBottomSheet<String>(
    context: context,
    isScrollControlled: true,
    backgroundColor: palette.card,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
    ),
    builder: (ctx) => _ClozeEditorBody(
      palette: palette,
      initialText: initialText,
      title: title,
    ),
  );
}

class _ClozeEditorBody extends StatefulWidget {
  final AppPalette palette;
  final String initialText;
  final String title;
  const _ClozeEditorBody({
    required this.palette,
    required this.initialText,
    required this.title,
  });

  @override
  State<_ClozeEditorBody> createState() => _ClozeEditorBodyState();
}

class _ClozeEditorBodyState extends State<_ClozeEditorBody> {
  late TextEditingController _textCtrl;
  final TextEditingController _phraseCtrl = TextEditingController();
  final TextEditingController _hintCtrl = TextEditingController();

  @override
  void initState() {
    super.initState();
    _textCtrl = TextEditingController(text: widget.initialText);
  }

  @override
  void dispose() {
    _textCtrl.dispose();
    _phraseCtrl.dispose();
    _hintCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.palette;
    final clozes = ClozeParser.listClozes(_textCtrl.text);

    return Padding(
      padding: EdgeInsets.fromLTRB(
        18,
        16,
        18,
        MediaQuery.of(context).viewInsets.bottom + 18,
      ),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Text(
                  '编辑挖空位置 · ${widget.title}',
                  style: TextStyle(
                    fontSize: 16,
                    fontWeight: FontWeight.w700,
                    color: p.textPrimary,
                  ),
                ),
                const Spacer(),
                IconButton(
                  icon: Icon(Icons.close_rounded, color: p.textMuted),
                  onPressed: () => Navigator.pop(context),
                ),
              ],
            ),
            const SizedBox(height: 8),
            TextField(
              controller: _textCtrl,
              maxLines: 4,
              onChanged: (_) => setState(() {}),
              style: TextStyle(color: p.textPrimary, fontSize: 14),
              decoration: InputDecoration(
                labelText: '正文（含 {{c1::答案::提示}}）',
                border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
              ),
            ),
            const SizedBox(height: 12),
            Row(
              children: [
                Expanded(
                  flex: 2,
                  child: TextField(
                    controller: _phraseCtrl,
                    style: TextStyle(color: p.textPrimary, fontSize: 13),
                    decoration: InputDecoration(
                      labelText: '输入要新增挖空的短语',
                      isDense: true,
                      border: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(12),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: TextField(
                    controller: _hintCtrl,
                    style: TextStyle(color: p.textPrimary, fontSize: 13),
                    decoration: InputDecoration(
                      labelText: '提示(可选)',
                      isDense: true,
                      border: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(12),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                FilledButton(
                  onPressed: () {
                    final next = ClozeParser.wrapPhrase(
                      _textCtrl.text,
                      _phraseCtrl.text,
                      hint: _hintCtrl.text,
                    );
                    if (next != _textCtrl.text) {
                      setState(() {
                        _textCtrl.text = next;
                        _phraseCtrl.clear();
                        _hintCtrl.clear();
                      });
                    }
                  },
                  child: const Text('包裹'),
                ),
              ],
            ),
            if (clozes.isNotEmpty) ...[
              const SizedBox(height: 12),
              Text(
                '当前挖空（点击 × 还原为明文）',
                style: TextStyle(fontSize: 12, color: p.textMuted),
              ),
              const SizedBox(height: 6),
              Wrap(
                spacing: 6,
                runSpacing: 6,
                children: List.generate(clozes.length, (idx) {
                  final c = clozes[idx];
                  return InputChip(
                    label: Text(
                      c.hint != null && c.hint!.isNotEmpty
                          ? '${c.text} (${c.hint})'
                          : c.text,
                      style: const TextStyle(fontSize: 12),
                    ),
                    onDeleted: () {
                      setState(() {
                        _textCtrl.text = ClozeParser.removeClozeAt(_textCtrl.text, idx);
                      });
                    },
                  );
                }),
              ),
            ],
            const SizedBox(height: 16),
            SizedBox(
              width: double.infinity,
              child: FilledButton.icon(
                icon: const Icon(Icons.save_rounded, size: 18),
                label: const Text('保存挖空修改'),
                onPressed: () => Navigator.pop(context, _textCtrl.text),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
