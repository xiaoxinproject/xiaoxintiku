import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

class ScratchStroke {
  final Color color;
  final List<Offset> points;
  ScratchStroke({required this.color, required this.points});
}

/// 做题页半透明手写草稿板（红/黑/蓝画笔、撤销、清空、按题独立记忆笔画）
class ScratchpadOverlay extends StatefulWidget {
  final List<ScratchStroke> strokes;
  final VoidCallback onChanged;
  final VoidCallback onClose;
  final AppPalette palette;

  const ScratchpadOverlay({
    super.key,
    required this.strokes,
    required this.onChanged,
    required this.onClose,
    required this.palette,
  });

  @override
  State<ScratchpadOverlay> createState() => _ScratchpadOverlayState();
}

class _ScratchpadOverlayState extends State<ScratchpadOverlay> {
  static const List<Color> _pens = [
    Color(0xFFE11D48), // 红
    Color(0xFF0F172A), // 黑
    Color(0xFF2563EB), // 蓝
  ];
  Color _activeColor = const Color(0xFFE11D48);
  ScratchStroke? _current;

  @override
  Widget build(BuildContext context) {
    return Stack(
      children: [
        Positioned.fill(
          child: Container(
            color: widget.palette.isDark
                ? Colors.black.withValues(alpha: 0.25)
                : Colors.white.withValues(alpha: 0.18),
            child: GestureDetector(
              behavior: HitTestBehavior.opaque,
              onPanStart: (d) {
                setState(() {
                  _current = ScratchStroke(
                    color: _activeColor,
                    points: [d.localPosition],
                  );
                  widget.strokes.add(_current!);
                });
              },
              onPanUpdate: (d) {
                setState(() {
                  _current?.points.add(d.localPosition);
                });
              },
              onPanEnd: (_) {
                _current = null;
                widget.onChanged();
              },
              child: CustomPaint(
                painter: _ScratchPainter(widget.strokes),
                size: Size.infinite,
              ),
            ),
          ),
        ),
        Positioned(
          top: 12,
          right: 12,
          child: Material(
            elevation: 6,
            borderRadius: BorderRadius.circular(999),
            color: widget.palette.card.withValues(alpha: 0.94),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  ..._pens.map((c) {
                    final active = c == _activeColor;
                    return GestureDetector(
                      onTap: () => setState(() => _activeColor = c),
                      child: Container(
                        width: 22,
                        height: 22,
                        margin: const EdgeInsets.symmetric(horizontal: 4),
                        decoration: BoxDecoration(
                          color: c,
                          shape: BoxShape.circle,
                          border: Border.all(
                            color: active ? widget.palette.bar : Colors.white,
                            width: active ? 2.5 : 1.5,
                          ),
                        ),
                      ),
                    );
                  }),
                  const SizedBox(width: 4),
                  IconButton(
                    icon: const Icon(Icons.undo_rounded, size: 20),
                    tooltip: '撤销',
                    visualDensity: VisualDensity.compact,
                    onPressed: widget.strokes.isEmpty
                        ? null
                        : () {
                            setState(() => widget.strokes.removeLast());
                            widget.onChanged();
                          },
                  ),
                  IconButton(
                    icon: const Icon(Icons.delete_outline_rounded, size: 20),
                    tooltip: '清空',
                    visualDensity: VisualDensity.compact,
                    onPressed: widget.strokes.isEmpty
                        ? null
                        : () {
                            setState(() => widget.strokes.clear());
                            widget.onChanged();
                          },
                  ),
                  IconButton(
                    icon: const Icon(Icons.close_rounded, size: 20),
                    tooltip: '关闭草稿板',
                    visualDensity: VisualDensity.compact,
                    onPressed: widget.onClose,
                  ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _ScratchPainter extends CustomPainter {
  final List<ScratchStroke> strokes;
  _ScratchPainter(this.strokes);

  @override
  void paint(Canvas canvas, Size size) {
    for (final s in strokes) {
      if (s.points.length < 2) continue;
      final paint = Paint()
        ..color = s.color
        ..strokeWidth = 3.0
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round
        ..style = PaintingStyle.stroke;
      final path = Path()..moveTo(s.points.first.dx, s.points.first.dy);
      for (int i = 1; i < s.points.length; i++) {
        path.lineTo(s.points[i].dx, s.points[i].dy);
      }
      canvas.drawPath(path, paint);
    }
  }

  @override
  bool shouldRepaint(covariant _ScratchPainter oldDelegate) => true;
}
