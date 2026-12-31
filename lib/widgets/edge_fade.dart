import 'package:flutter/material.dart';

/// 动态边缘渐隐遮罩：
/// 仅在内容实际超出可视区域时，在对应可滚动方向的边缘平滑渐隐（透明 → 不透明 → 透明）。
class EdgeFadeScrollMask extends StatefulWidget {
  final Widget child;
  final Axis axis;
  final double fadeFraction;

  const EdgeFadeScrollMask({
    super.key,
    required this.child,
    this.axis = Axis.horizontal,
    this.fadeFraction = 0.08,
  });

  @override
  State<EdgeFadeScrollMask> createState() => _EdgeFadeScrollMaskState();
}

class _EdgeFadeScrollMaskState extends State<EdgeFadeScrollMask> {
  bool _fadeStart = false;
  bool _fadeEnd = true;

  void _updateFromMetrics(ScrollMetrics m) {
    final nextStart = m.pixels > 1.5;
    final nextEnd = m.maxScrollExtent > 1.5 && m.pixels < m.maxScrollExtent - 1.5;
    if (nextStart != _fadeStart || nextEnd != _fadeEnd) {
      if (mounted) {
        setState(() {
          _fadeStart = nextStart;
          _fadeEnd = nextEnd;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final isHoriz = widget.axis == Axis.horizontal;
    final f = widget.fadeFraction.clamp(0.02, 0.2);

    return NotificationListener<ScrollNotification>(
      onNotification: (n) {
        if (n.metrics.axis == widget.axis) {
          _updateFromMetrics(n.metrics);
        }
        return false;
      },
      child: NotificationListener<ScrollMetricsNotification>(
        onNotification: (n) {
          if (n.metrics.axis == widget.axis) {
            _updateFromMetrics(n.metrics);
          }
          return false;
        },
        child: ShaderMask(
          blendMode: BlendMode.dstIn,
          shaderCallback: (bounds) {
            if (!_fadeStart && !_fadeEnd) {
              return const LinearGradient(
                colors: [Colors.white, Colors.white],
              ).createShader(bounds);
            }
            return LinearGradient(
              begin: isHoriz ? Alignment.centerLeft : Alignment.topCenter,
              end: isHoriz ? Alignment.centerRight : Alignment.bottomCenter,
              colors: [
                _fadeStart ? Colors.transparent : Colors.white,
                Colors.white,
                Colors.white,
                _fadeEnd ? Colors.transparent : Colors.white,
              ],
              stops: [0.0, f, 1.0 - f, 1.0],
            ).createShader(bounds);
          },
          child: widget.child,
        ),
      ),
    );
  }
}
