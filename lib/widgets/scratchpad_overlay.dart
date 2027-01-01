import 'dart:ui';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../theme/app_theme.dart';
import 'mini_components.dart';

class _Stroke {
  final List<Offset> points;
  final Color color;
  final double width;
  final bool isEraser;

  _Stroke({
    required this.points,
    required this.color,
    required this.width,
    this.isEraser = false,
  });
}

/// 刷题半透明手写草稿板（单层 CustomPainter，零外部依赖，悬浮胶囊工具栏）
class ScratchpadOverlay extends StatefulWidget {
  final AppPalette palette;
  final String surfaceMode;
  final VoidCallback onClose;

  const ScratchpadOverlay({
    super.key,
    required this.palette,
    required this.surfaceMode,
    required this.onClose,
  });

  @override
  State<ScratchpadOverlay> createState() => _ScratchpadOverlayState();
}

class _ScratchpadOverlayState extends State<ScratchpadOverlay> {
  final List<_Stroke> _strokes = [];
  _Stroke? _active;
  late Color _penColor;
  bool _eraser = false;
  double _strokeWidth = 2.6;

  @override
  void initState() {
    super.initState();
    _penColor = widget.palette.bar;
  }

  void _undo() {
    if (_strokes.isEmpty) return;
    HapticFeedback.selectionClick();
    setState(() => _strokes.removeLast());
  }

  void _clear() {
    if (_strokes.isEmpty) return;
    HapticFeedback.lightImpact();
    setState(() => _strokes.clear());
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.palette;
    final colors = [
      p.bar,
      const Color(0xFFEF4444),
      p.isDark ? const Color(0xFFF3F4F6) : const Color(0xFF1F2937),
    ];

    final isLiquid = widget.surfaceMode == 'liquid';
    final isFrosted = widget.surfaceMode == 'frosted';
    final sigma = isLiquid ? 32.0 : (isFrosted ? 22.0 : 0.0);

    final toolbar = Container(
      height: 52,
      padding: const EdgeInsets.symmetric(horizontal: 10),
      decoration: BoxDecoration(
        color: isLiquid
            ? (p.isDark
                ? Colors.white.withValues(alpha: 0.14)
                : Colors.white.withValues(alpha: 0.56))
            : isFrosted
                ? p.card.withValues(alpha: p.isDark ? 0.62 : 0.72)
                : p.card,
        borderRadius: BorderRadius.circular(999),
        border: Border.all(
          color: p.isDark
              ? Colors.white.withValues(alpha: isLiquid ? 0.28 : 0.18)
              : Colors.white.withValues(alpha: 0.90),
          width: isLiquid ? 1.2 : 0.9,
        ),
        boxShadow: [
          BoxShadow(
            color: Colors.black.withValues(alpha: p.isDark ? 0.32 : 0.10),
            blurRadius: 18,
            offset: const Offset(0, 6),
          ),
        ],
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          ...colors.map((c) {
            final selected = !_eraser && _penColor == c;
            return GestureDetector(
              onTap: () {
                HapticFeedback.selectionClick();
                setState(() {
                  _eraser = false;
                  _penColor = c;
                });
              },
              child: Container(
                width: 28,
                height: 28,
                margin: const EdgeInsets.symmetric(horizontal: 3),
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  border: Border.all(
                    color: selected ? p.bar : Colors.transparent,
                    width: 2,
                  ),
                ),
                alignment: Alignment.center,
                child: Container(
                  width: 18,
                  height: 18,
                  decoration: BoxDecoration(
                    color: c,
                    shape: BoxShape.circle,
                  ),
                ),
              ),
            );
          }),
          const SizedBox(width: 4),
          Container(width: 1, height: 22, color: p.line.withValues(alpha: 0.5)),
          const SizedBox(width: 4),
          _toolBtn(
            icon: _strokeWidth > 3.2
                ? Icons.radio_button_checked_rounded
                : Icons.fiber_manual_record_rounded,
            tooltip: '粗细',
            active: false,
            p: p,
            onTap: () {
              HapticFeedback.selectionClick();
              setState(() => _strokeWidth = _strokeWidth > 3.2 ? 2.4 : 4.6);
            },
          ),
          _toolBtn(
            icon: Icons.auto_fix_normal_rounded,
            tooltip: '橡皮擦',
            active: _eraser,
            p: p,
            onTap: () {
              HapticFeedback.selectionClick();
              setState(() => _eraser = !_eraser);
            },
          ),
          _toolBtn(
            icon: Icons.undo_rounded,
            tooltip: '撤销',
            active: false,
            p: p,
            onTap: _strokes.isEmpty ? null : _undo,
          ),
          _toolBtn(
            icon: Icons.delete_outline_rounded,
            tooltip: '清空',
            active: false,
            p: p,
            onTap: _strokes.isEmpty ? null : _clear,
          ),
          const SizedBox(width: 4),
          GestureDetector(
            onTap: widget.onClose,
            child: Container(
              height: 36,
              padding: const EdgeInsets.symmetric(horizontal: 14),
              decoration: BoxDecoration(
                color: p.bar,
                borderRadius: BorderRadius.circular(999),
              ),
              alignment: Alignment.center,
              child: Text(
                '完成',
                style: TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w700,
                  color: onBarColor(p),
                ),
              ),
            ),
          ),
        ],
      ),
    );

    return Positioned.fill(
      child: Stack(
        children: [
          // 轻微半透明底膜，保留下方题干清晰可读
          Positioned.fill(
            child: ColoredBox(
              color: p.isDark
                  ? Colors.black.withValues(alpha: 0.16)
                  : Colors.white.withValues(alpha: 0.14),
            ),
          ),
          // 自由手写画布
          Positioned.fill(
            child: GestureDetector(
              behavior: HitTestBehavior.opaque,
              onPanStart: (d) {
                setState(() {
                  _active = _Stroke(
                    points: [d.localPosition],
                    color: _penColor,
                    width: _eraser ? 22.0 : _strokeWidth,
                    isEraser: _eraser,
                  );
                  _strokes.add(_active!);
                });
              },
              onPanUpdate: (d) {
                if (_active == null) return;
                setState(() => _active!.points.add(d.localPosition));
              },
              onPanEnd: (_) => _active = null,
              onPanCancel: () => _active = null,
              child: CustomPaint(
                painter: _ScratchpadPainter(_strokes),
                size: Size.infinite,
              ),
            ),
          ),
          // 底部悬浮胶囊工具栏
          Positioned(
            left: 12,
            right: 12,
            bottom: 20,
            child: Center(
              child: SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                child: sigma > 0
                    ? ClipRRect(
                        borderRadius: BorderRadius.circular(999),
                        child: BackdropFilter(
                          filter: ImageFilter.blur(sigmaX: sigma, sigmaY: sigma),
                          child: toolbar,
                        ),
                      )
                    : toolbar,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _toolBtn({
    required IconData icon,
    required String tooltip,
    required bool active,
    required AppPalette p,
    required VoidCallback? onTap,
  }) {
    return Semantics(
      label: tooltip,
      child: IconButton(
        tooltip: tooltip,
        visualDensity: VisualDensity.compact,
        iconSize: 20,
        color: onTap == null
            ? p.textMuted.withValues(alpha: 0.4)
            : (active ? p.bar : p.textSecondary),
        style: active
            ? IconButton.styleFrom(
                backgroundColor: p.bar.withValues(alpha: 0.14),
              )
            : null,
        icon: Icon(icon),
        onPressed: onTap,
      ),
    );
  }
}

class _ScratchpadPainter extends CustomPainter {
  final List<_Stroke> strokes;
  _ScratchpadPainter(this.strokes);

  @override
  void paint(Canvas canvas, Size size) {
    final layerBounds = Offset.zero & size;
    canvas.saveLayer(layerBounds, Paint());
    for (final s in strokes) {
      final paint = Paint()
        ..color = s.isEraser ? Colors.transparent : s.color
        ..blendMode = s.isEraser ? BlendMode.clear : BlendMode.srcOver
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round
        ..strokeWidth = s.width
        ..style = PaintingStyle.stroke;
      if (s.points.length == 1) {
        canvas.drawCircle(s.points.first, s.width / 2, paint..style = PaintingStyle.fill);
        continue;
      }
      final path = Path()..moveTo(s.points.first.dx, s.points.first.dy);
      for (int i = 1; i < s.points.length; i++) {
        path.lineTo(s.points[i].dx, s.points[i].dy);
      }
      canvas.drawPath(path, paint);
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _ScratchpadPainter oldDelegate) => true;
}
