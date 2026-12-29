import 'package:flutter/material.dart';
import 'package:intl/intl.dart' hide TextDirection;
import '../services/fsrs_scheduler.dart';
import '../theme/app_theme.dart';

/// 增强版 FSRS 遗忘曲线：
/// - 横轴时间跨度随平均稳定性自动缩放（14/30/60/90/180天）
/// - 渐变填充 + 目标保留率虚线 + 推荐复习交点标记
/// - 点击/滑动查看任意天数精确留存率
class ForgettingCurveChart extends StatefulWidget {
  final double stability;
  final double desiredRetention;
  final AppPalette palette;
  final int? daysToExam;
  final int activeCount;

  const ForgettingCurveChart({
    super.key,
    required this.stability,
    required this.desiredRetention,
    required this.palette,
    this.daysToExam,
    this.activeCount = 0,
  });

  @override
  State<ForgettingCurveChart> createState() => _ForgettingCurveChartState();
}

class _ForgettingCurveChartState extends State<ForgettingCurveChart> {
  double? _selectedDay;

  @override
  Widget build(BuildContext context) {
    final s = widget.stability.clamp(0.1, 3650.0);
    final rTarget = widget.desiredRetention.clamp(0.70, 0.98);
    final horizon = FsrsScheduler.recommendedHorizonDays(s);
    final pts = FsrsScheduler.curvePoints(
      stability: s,
      maxDays: horizon,
      steps: 60,
    );
    final reviewDay = FsrsScheduler.daysUntilRetention(s, rTarget);
    final inspectDay = _selectedDay ?? reviewDay.clamp(0.0, horizon.toDouble());
    final inspectR = FsrsScheduler.retrievability(inspectDay, s);

    final p = widget.palette;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            _legendDot(p.bar, '预测留存曲线', p),
            const SizedBox(width: 12),
            _legendDot(p.success, '目标 ${(rTarget * 100).round()}%', p, dashed: true),
            const Spacer(),
            Text(
              _selectedDay != null
                  ? '第 ${inspectDay.toStringAsFixed(1)} 天：${(inspectR * 100).toStringAsFixed(1)}%'
                  : '点按图表查看详情',
              style: TextStyle(
                fontSize: 11,
                fontWeight: _selectedDay != null ? FontWeight.w700 : FontWeight.w500,
                color: _selectedDay != null ? p.bar : p.textMuted,
              ),
            ),
          ],
        ),
        const SizedBox(height: 8),
        SizedBox(
          height: 172,
          width: double.infinity,
          child: LayoutBuilder(
            builder: (ctx, constraints) {
              const padL = 34.0;
              const padR = 14.0;
              void pick(double dx) {
                final w = (constraints.maxWidth - padL - padR).clamp(1.0, 9999.0);
                final frac = ((dx - padL) / w).clamp(0.0, 1.0);
                setState(() => _selectedDay = frac * horizon);
              }

              return GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTapDown: (d) => pick(d.localPosition.dx),
                onHorizontalDragUpdate: (d) => pick(d.localPosition.dx),
                onDoubleTap: () => setState(() => _selectedDay = null),
                child: CustomPaint(
                  painter: _CurvePainter(
                    points: pts,
                    maxDays: horizon,
                    desiredRetention: rTarget,
                    reviewDay: reviewDay,
                    inspectDay: inspectDay,
                    stability: s,
                    palette: p,
                  ),
                ),
              );
            },
          ),
        ),
        const SizedBox(height: 10),
        Wrap(
          spacing: 8,
          runSpacing: 6,
          children: [
            _metricPill('稳定性', '${s.toStringAsFixed(1)} 天', p.bar, p),
            _metricPill(
              '建议间隔',
              '第 ${reviewDay.round().clamp(1, 3650)} 天',
              p.success,
              p,
            ),
            if (widget.activeCount > 0)
              _metricPill('追踪错题', '${widget.activeCount} 道', p.textSecondary, p),
            if (widget.daysToExam != null)
              _metricPill('距考试', '${widget.daysToExam} 天', p.warning, p),
          ],
        ),
      ],
    );
  }

  Widget _legendDot(Color c, String text, AppPalette p, {bool dashed = false}) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: 12,
          height: dashed ? 2 : 3,
          decoration: BoxDecoration(
            color: c,
            borderRadius: BorderRadius.circular(2),
          ),
        ),
        const SizedBox(width: 4),
        Text(text, style: TextStyle(fontSize: 10.5, color: p.textMuted)),
      ],
    );
  }

  Widget _metricPill(String label, String val, Color color, AppPalette p) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
      decoration: BoxDecoration(
        color: p.bg,
        borderRadius: BorderRadius.circular(8),
        border: Border.all(color: p.line, width: 0.7),
      ),
      child: RichText(
        text: TextSpan(
          style: TextStyle(fontSize: 11, color: p.textMuted),
          children: [
            TextSpan(text: '$label '),
            TextSpan(
              text: val,
              style: TextStyle(fontWeight: FontWeight.w700, color: color),
            ),
          ],
        ),
      ),
    );
  }
}

class _CurvePainter extends CustomPainter {
  final List<CurvePoint> points;
  final int maxDays;
  final double desiredRetention;
  final double reviewDay;
  final double inspectDay;
  final double stability;
  final AppPalette palette;

  _CurvePainter({
    required this.points,
    required this.maxDays,
    required this.desiredRetention,
    required this.reviewDay,
    required this.inspectDay,
    required this.stability,
    required this.palette,
  });

  double _yFor(double r, double padT, double h) =>
      padT + h * (1.0 - r.clamp(0.0, 1.0));

  @override
  void paint(Canvas canvas, Size size) {
    const padL = 34.0;
    const padR = 14.0;
    const padT = 14.0;
    const padB = 24.0;
    final w = size.width - padL - padR;
    final h = size.height - padT - padB;

    final gridPaint = Paint()
      ..color = palette.line.withValues(alpha: 0.55)
      ..strokeWidth = 0.7;

    // 纵轴刻度 100%, 75%, 50%, 25%, 0%
    for (final v in [0.0, 0.25, 0.5, 0.75, 1.0]) {
      final y = _yFor(v, padT, h);
      canvas.drawLine(Offset(padL, y), Offset(size.width - padR, y), gridPaint);
      final tp = TextPainter(
        text: TextSpan(
          text: '${(v * 100).round()}%',
          style: TextStyle(fontSize: 10.0, color: palette.textMuted),
        ),
        textDirection: TextDirection.ltr,
      )..layout();
      tp.paint(canvas, Offset(padL - tp.width - 5, y - tp.height / 2));
    }

    // 目标保留率虚线
    final rY = _yFor(desiredRetention, padT, h);
    final dashPaint = Paint()
      ..color = palette.success.withValues(alpha: 0.9)
      ..strokeWidth = 1.2;
    for (double x = padL; x < size.width - padR; x += 8) {
      canvas.drawLine(
        Offset(x, rY),
        Offset((x + 4.5).clamp(padL, size.width - padR), rY),
        dashPaint,
      );
    }

    if (points.isEmpty) return;
    final path = Path();
    final fillPath = Path();
    for (int i = 0; i < points.length; i++) {
      final pt = points[i];
      final x = padL + (pt.day / maxDays) * w;
      final y = _yFor(pt.r, padT, h);
      if (i == 0) {
        path.moveTo(x, y);
        fillPath.moveTo(x, padT + h);
        fillPath.lineTo(x, y);
      } else {
        path.lineTo(x, y);
        fillPath.lineTo(x, y);
      }
    }
    fillPath.lineTo(padL + w, padT + h);
    fillPath.close();

    // 曲线下方渐变面积
    final fillPaint = Paint()
      ..shader = LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [
          palette.bar.withValues(alpha: palette.isDark ? 0.28 : 0.18),
          palette.bar.withValues(alpha: 0.01),
        ],
      ).createShader(Rect.fromLTWH(padL, padT, w, h));
    canvas.drawPath(fillPath, fillPaint);

    // 主曲线
    final linePaint = Paint()
      ..color = palette.bar
      ..strokeWidth = 2.4
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;
    canvas.drawPath(path, linePaint);

    // 建议复习交点
    if (reviewDay >= 0 && reviewDay <= maxDays) {
      final rx = padL + (reviewDay / maxDays) * w;
      canvas.drawLine(
        Offset(rx, rY),
        Offset(rx, padT + h),
        Paint()
          ..color = palette.success.withValues(alpha: 0.35)
          ..strokeWidth = 1.0,
      );
      canvas.drawCircle(Offset(rx, rY), 4.5, Paint()..color = palette.card);
      canvas.drawCircle(
        Offset(rx, rY),
        4.5,
        Paint()
          ..color = palette.success
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.0,
      );
    }

    // 当前点击检查点
    final ix = padL + (inspectDay.clamp(0.0, maxDays.toDouble()) / maxDays) * w;
    final ir = FsrsScheduler.retrievability(inspectDay, stability);
    final iy = _yFor(ir, padT, h);
    canvas.drawLine(
      Offset(ix, padT),
      Offset(ix, padT + h),
      Paint()
        ..color = palette.bar.withValues(alpha: 0.30)
        ..strokeWidth = 1.0,
    );
    canvas.drawCircle(Offset(ix, iy), 5.0, Paint()..color = palette.bar);
    canvas.drawCircle(
      Offset(ix, iy),
      5.0,
      Paint()
        ..color = Colors.white
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.8,
    );

    // X 轴标签（5 个均匀刻度）
    for (int i = 0; i <= 4; i++) {
      final d = ((maxDays * i) / 4).round();
      final x = padL + (d / maxDays) * w;
      final tp = TextPainter(
        text: TextSpan(
          text: d == 0 ? '今日' : '${d}d',
          style: TextStyle(fontSize: 10.0, color: palette.textMuted),
        ),
        textDirection: TextDirection.ltr,
      )..layout();
      final tx = (x - tp.width / 2).clamp(padL, size.width - padR - tp.width);
      tp.paint(canvas, Offset(tx, size.height - padB + 6));
    }
  }

  @override
  bool shouldRepaint(covariant _CurvePainter old) =>
      old.desiredRetention != desiredRetention ||
      old.reviewDay != reviewDay ||
      old.inspectDay != inspectDay ||
      old.maxDays != maxDays ||
      old.palette != palette;
}

/// 详细版 12 周（84 天）日历热力图：
/// - 按周列 × 星期行对齐（周一至周日）
/// - 顶部显示月份标签，左侧显示星期标签
/// - 5 档色阶 + 少/多图例 + 点击单元格显示精确日期与数值
class StudyHeatmap extends StatefulWidget {
  final Map<String, num> data;
  final Color baseColor;
  final AppPalette palette;
  final int weeks;
  final String unit;
  final bool isCurrency;

  const StudyHeatmap({
    super.key,
    required this.data,
    required this.baseColor,
    required this.palette,
    this.weeks = 12,
    this.unit = '题',
    this.isCurrency = false,
  });

  @override
  State<StudyHeatmap> createState() => _StudyHeatmapState();
}

class _StudyHeatmapState extends State<StudyHeatmap> {
  String? _selectedKey;

  String _formatVal(double v) {
    if (widget.isCurrency) return '¥${v.toStringAsFixed(4)}';
    return v == v.roundToDouble() ? '${v.round()} ${widget.unit}' : '${v.toStringAsFixed(1)} ${widget.unit}';
  }

  Color _levelColor(int level) {
    if (level <= 0) {
      return widget.palette.line.withValues(alpha: widget.palette.isDark ? 0.35 : 0.45);
    }
    const alphas = [0.0, 0.28, 0.50, 0.74, 1.0];
    return widget.baseColor.withValues(alpha: alphas[level.clamp(0, 4)]);
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.palette;
    final fmt = DateFormat('yyyy-MM-dd');
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    // 计算最后一周的周一
    final currentWeekMonday = today.subtract(Duration(days: today.weekday - 1));
    final startMonday = currentWeekMonday.subtract(Duration(days: (widget.weeks - 1) * 7));

    double maxVal = 0;
    int activeDays = 0;
    double totalSum = 0;
    int bestStreak = 0;
    int curStreak = 0;

    final totalDays = widget.weeks * 7;
    for (int i = 0; i < totalDays; i++) {
      final d = startMonday.add(Duration(days: i));
      if (d.isAfter(today)) break;
      final v = (widget.data[fmt.format(d)] ?? 0).toDouble();
      if (v > maxVal) maxVal = v;
      if (v > 0) {
        activeDays++;
        totalSum += v;
        curStreak++;
        if (curStreak > bestStreak) bestStreak = curStreak;
      } else {
        curStreak = 0;
      }
    }

    int levelFor(double v) {
      if (v <= 0 || maxVal <= 0) return 0;
      final ratio = v / maxVal;
      if (ratio <= 0.25) return 1;
      if (ratio <= 0.50) return 2;
      if (ratio <= 0.75) return 3;
      return 4;
    }

    const weekdayLabels = ['一', '', '三', '', '五', '', '日'];
    const cnWeekdays = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'];

    final selKey = _selectedKey ?? fmt.format(today);
    final selVal = (widget.data[selKey] ?? 0).toDouble();
    final selDate = DateTime.tryParse(selKey);
    final selLabel = selDate != null
        ? '${selDate.month}月${selDate.day}日（${cnWeekdays[selDate.weekday - 1]}）'
        : selKey;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        // 概览统计行
        Wrap(
          spacing: 12,
          runSpacing: 4,
          children: [
            _miniStat('活跃', '$activeDays 天', p),
            _miniStat('累计', widget.isCurrency ? '¥${totalSum.toStringAsFixed(4)}' : '${totalSum.round()} ${widget.unit}', p),
            _miniStat('最长连胜', '$bestStreak 天', p),
          ],
        ),
        const SizedBox(height: 10),

        // 星期 + 12周滚动网格
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          reverse: true,
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              // 左侧星期轴
              Padding(
                padding: const EdgeInsets.only(top: 18, right: 6),
                child: Column(
                  children: List.generate(7, (row) {
                    return SizedBox(
                      height: 19,
                      child: Center(
                        child: Text(
                          weekdayLabels[row],
                          style: TextStyle(fontSize: 10.0, color: p.textMuted),
                        ),
                      ),
                    );
                  }),
                ),
              ),
              // 各周列
              ...List.generate(widget.weeks, (wIdx) {
                final weekStart = startMonday.add(Duration(days: wIdx * 7));
                final showMonth = wIdx == 0 || weekStart.day <= 7;
                return Padding(
                  padding: const EdgeInsets.only(right: 3),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      SizedBox(
                        height: 16,
                        child: showMonth
                            ? Text(
                                '${weekStart.month}月',
                                style: TextStyle(fontSize: 10.0, color: p.textMuted),
                              )
                            : const SizedBox.shrink(),
                      ),
                      const SizedBox(height: 2),
                      ...List.generate(7, (row) {
                        final day = weekStart.add(Duration(days: row));
                        final isFuture = day.isAfter(today);
                        final key = fmt.format(day);
                        final val = (widget.data[key] ?? 0).toDouble();
                        final lvl = levelFor(val);
                        final isSelected = key == selKey;
                        final isToday = key == fmt.format(today);

                        return GestureDetector(
                          onTap: isFuture ? null : () => setState(() => _selectedKey = key),
                          child: Container(
                            width: 16,
                            height: 16,
                            margin: const EdgeInsets.only(bottom: 3),
                            decoration: BoxDecoration(
                              color: isFuture ? Colors.transparent : _levelColor(lvl),
                              borderRadius: BorderRadius.circular(4),
                              border: isSelected
                                  ? Border.all(color: p.textPrimary, width: 1.5)
                                  : isToday
                                      ? Border.all(color: p.bar.withValues(alpha: 0.7), width: 1.0)
                                      : null,
                            ),
                          ),
                        );
                      }),
                    ],
                  ),
                );
              }),
            ],
          ),
        ),
        const SizedBox(height: 8),

        // 选中日期详情 + 少/多色阶图例
        Row(
          children: [
            Expanded(
              child: Text(
                '$selLabel · ${selVal > 0 ? _formatVal(selVal) : '无记录'}',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 11.5,
                  fontWeight: FontWeight.w600,
                  color: selVal > 0 ? p.textPrimary : p.textMuted,
                ),
              ),
            ),
            const SizedBox(width: 8),
            Text('少 ', style: TextStyle(fontSize: 10, color: p.textMuted)),
            ...List.generate(5, (i) => Container(
                  width: 10,
                  height: 10,
                  margin: const EdgeInsets.only(right: 2),
                  decoration: BoxDecoration(
                    color: _levelColor(i),
                    borderRadius: BorderRadius.circular(2.5),
                  ),
                )),
            Text(' 多', style: TextStyle(fontSize: 10, color: p.textMuted)),
          ],
        ),
      ],
    );
  }

  Widget _miniStat(String label, String val, AppPalette p) {
    return RichText(
      text: TextSpan(
        style: TextStyle(fontSize: 11.5, color: p.textMuted),
        children: [
          TextSpan(text: '$label '),
          TextSpan(
            text: val,
            style: TextStyle(fontWeight: FontWeight.w700, color: p.textPrimary),
          ),
        ],
      ),
    );
  }
}
