import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'dart:math' as math;
import 'screens/ai_generate_screen.dart';
import 'screens/home_screen.dart';
import 'screens/settings_screen.dart';
import 'screens/stats_screen.dart';
import 'screens/wrong_screen.dart';
import 'state/app_state.dart';
import 'theme/app_theme.dart';
import 'utils/adaptive_layout.dart';
import 'widgets/floating_tab_bar.dart';

final GlobalKey<NavigatorState> appNavigatorKey = GlobalKey<NavigatorState>();

class XiaoxintikuApp extends StatefulWidget {
  final AppState state;
  const XiaoxintikuApp({super.key, required this.state});

  @override
  State<XiaoxintikuApp> createState() => _XiaoxintikuAppState();
}

class _XiaoxintikuAppState extends State<XiaoxintikuApp>
    with WidgetsBindingObserver {
  AppState get state => widget.state;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState lifecycleState) {
    if (lifecycleState == AppLifecycleState.resumed) {
      // 应用切回前台后强制刷新，确保悬浮进度窗不会消失
      if (state.bgGenTask.active && !state.bgGenTask.screenVisible) {
        state.notifyBgGenChanged();
      }
      if (mounted) setState(() {});
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: state,
      builder: (context, _) {
        final p = state.palette;
        final scale = (state.settings.fontScale / 100.0).clamp(0.85, 1.3);
        return MaterialApp(
          navigatorKey: appNavigatorKey,
          title: '小新题库',
          debugShowCheckedModeBanner: false,
          theme: buildMaterialTheme(p, state.settings.fontScale),
          locale: const Locale('zh', 'CN'),
          supportedLocales: const [Locale('zh', 'CN'), Locale('en', 'US')],
          localizationsDelegates: const [
            GlobalMaterialLocalizations.delegate,
            GlobalWidgetsLocalizations.delegate,
            GlobalCupertinoLocalizations.delegate,
          ],
          // 全局字号缩放：确保「设置 → 字体大小」对全应用所有文本真实生效
          builder: (context, child) {
            final mq = MediaQuery.of(context);
            final adaptive = AdaptiveLayout.of(context);
            final mergedScale = (scale * adaptive.uiScale).clamp(0.85, 1.38);
            final task = state.bgGenTask;
            final showPill = task.active && !task.screenVisible;
            return MediaQuery(
              data: mq.copyWith(textScaler: TextScaler.linear(mergedScale)),
              child: Stack(
                children: [
                  child ?? const SizedBox.shrink(),
                  if (showPill)
                    _DraggableBgGenPill(
                      task: task,
                      palette: p,
                      surfaceMode: state.settings.surfaceMode,
                      onTap: () {
                        appNavigatorKey.currentState?.push(
                          MaterialPageRoute(
                            builder: (_) => AiGenerateScreen(
                              state: state,
                              resumeFromBg: true,
                            ),
                          ),
                        );
                      },
                    ),
                ],
              ),
            );
          },
          home: state.initialized
              ? MainShell(state: state)
              : Scaffold(
                  backgroundColor: p.bg,
                  body: const Center(child: CircularProgressIndicator()),
                ),
        );
      },
    );
  }
}

class MainShell extends StatefulWidget {
  final AppState state;
  const MainShell({super.key, required this.state});

  @override
  State<MainShell> createState() => _MainShellState();
}

class _MainShellState extends State<MainShell> {
  int _tab = 0;

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final surfaceMode = s.settings.surfaceMode;
    final isGlass = surfaceMode == 'frosted' || surfaceMode == 'liquid';
    final isLiquid = surfaceMode == 'liquid';
    final pages = [
      HomeScreen(state: s),
      WrongScreen(state: s),
      StatsScreen(state: s),
      SettingsScreen(state: s),
    ];

    // 使用 Material 包裹，避免底部悬浮栏 Text 在缺少 DefaultTextStyle 祖先时出现两条黄色下划线
    return Material(
      type: MaterialType.transparency,
      child: DefaultTextStyle.merge(
        style: TextStyle(
          color: p.textPrimary,
          decoration: TextDecoration.none,
        ),
        child: Container(
          decoration: BoxDecoration(
            gradient: isGlass
                ? LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [
                      p.bg,
                      Color.lerp(
                        p.bg,
                        p.bar,
                        p.isDark
                            ? (isLiquid ? 0.22 : 0.14)
                            : (isLiquid ? 0.14 : 0.08),
                      )!,
                      Color.lerp(
                        p.bg,
                        p.dot2,
                        p.isDark
                            ? (isLiquid ? 0.16 : 0.10)
                            : (isLiquid ? 0.11 : 0.06),
                      )!,
                    ],
                  )
                : null,
            color: isGlass ? null : p.bg,
          ),
          child: Stack(
            children: [
              // 磨砂 / 液态玻璃环境光斑层，提供真实折射层次
              if (isGlass) ...[
                Positioned(
                  top: -90,
                  right: -70,
                  child: IgnorePointer(
                    child: Container(
                      width: 280,
                      height: 280,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        gradient: RadialGradient(
                          colors: [
                            p.dot1.withValues(
                              alpha: isLiquid
                                  ? (p.isDark ? 0.28 : 0.22)
                                  : (p.isDark ? 0.18 : 0.13),
                            ),
                            Colors.transparent,
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
                Positioned(
                  bottom: 60,
                  left: -90,
                  child: IgnorePointer(
                    child: Container(
                      width: 300,
                      height: 300,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        gradient: RadialGradient(
                          colors: [
                            p.dot2.withValues(
                              alpha: isLiquid
                                  ? (p.isDark ? 0.24 : 0.20)
                                  : (p.isDark ? 0.14 : 0.11),
                            ),
                            Colors.transparent,
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
              ],
              IndexedStack(index: _tab, children: pages),
              Positioned(
                left: 0,
                right: 0,
                bottom: 0,
                child: Center(
                  child: ConstrainedBox(
                    constraints: BoxConstraints(maxWidth: AdaptiveLayout.of(context).isLargeScreen ? 580 : 520),
                    child: FloatingCapsuleTabBar(
                      currentIndex: _tab,
                      onTap: (i) => setState(() => _tab = i),
                      palette: p,
                      surfaceMode: surfaceMode,
                      badgeCount: s.dueWrongItems.length,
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

/// 可上下拖动、可左右跨边吸附的小悬浮进度胶囊（带水滴脱离拉丝与吸附回弹动画）
class _DraggableBgGenPill extends StatefulWidget {
  final BgGenTask task;
  final AppPalette palette;
  final String surfaceMode;
  final VoidCallback onTap;

  const _DraggableBgGenPill({
    required this.task,
    required this.palette,
    required this.surfaceMode,
    required this.onTap,
  });

  @override
  State<_DraggableBgGenPill> createState() => _DraggableBgGenPillState();
}

class _DraggableBgGenPillState extends State<_DraggableBgGenPill>
    with SingleTickerProviderStateMixin {
  static const double _pillW = 92.0;
  static const double _pillH = 44.0;
  static const double _tetherMaxDist = 36.0;

  bool _dragging = false;
  double? _dragX;
  double? _dragY;
  double _totalDrag = 0;

  late final AnimationController _snapCtrl;
  Animation<double>? _xAnim;
  Animation<double>? _yAnim;
  double _currentX = 0;
  double _currentY = 0;
  double _impactBounce = 0; // >0 表示刚接触边缘时的水滴回弹形变

  @override
  void initState() {
    super.initState();
    _snapCtrl = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 420),
    )..addListener(() {
        setState(() {
          if (_xAnim != null) _currentX = _xAnim!.value;
          if (_yAnim != null) _currentY = _yAnim!.value;
          // 后半段触发接触液面的轻柔压缩回弹
          final t = _snapCtrl.value;
          if (t > 0.55) {
            final u = (t - 0.55) / 0.45;
            _impactBounce = math.sin(u * math.pi) * (1.0 - u * 0.4);
          } else {
            _impactBounce = 0;
          }
        });
      });
  }

  @override
  void dispose() {
    _snapCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final mq = MediaQuery.of(context);
    final screenW = mq.size.width;
    final screenH = mq.size.height;
    final minY = mq.padding.top + 64.0;
    final maxY = math.max(minY + 40.0, screenH - mq.padding.bottom - 108.0 - _pillH);

    final dockedX = widget.task.pillOnRight ? (screenW - _pillW) : 0.0;
    final dockedY = (minY + (maxY - minY) * widget.task.pillYFraction).clamp(minY, maxY);

    final x = _dragging
        ? (_dragX ?? dockedX).clamp(0.0, screenW - _pillW)
        : (_snapCtrl.isAnimating ? _currentX : dockedX);
    final y = _dragging
        ? (_dragY ?? dockedY).clamp(minY, maxY)
        : (_snapCtrl.isAnimating ? _currentY : dockedY);

    // 计算当前距离最近边缘的脱离距离，用于水滴拉丝与圆角过渡
    final distFromLeft = x;
    final distFromRight = (screenW - _pillW) - x;
    final nearLeft = distFromLeft <= distFromRight;
    final edgeDist = math.min(distFromLeft, distFromRight);
    final detachedRatio = (edgeDist / _tetherMaxDist).clamp(0.0, 1.0);
    final showTether = _dragging && edgeDist > 1.0 && edgeDist < _tetherMaxDist;

    // 接触与脱离的液滴形变（scaleX / scaleY）
    double scaleX = 1.0;
    double scaleY = 1.0;
    if (_dragging && edgeDist < _tetherMaxDist) {
      final pull = math.sin(detachedRatio * math.pi);
      scaleX = 1.0 + 0.14 * pull;
      scaleY = 1.0 - 0.09 * pull;
    } else if (_impactBounce > 0) {
      scaleX = 1.0 - 0.10 * _impactBounce;
      scaleY = 1.0 + 0.10 * _impactBounce;
    }

    // 贴边一侧平滑过渡为直角，脱离后变为完整水滴胶囊圆角
    final outerCorner = Radius.circular(detachedRatio * (_pillH / 2));
    final innerCorner = const Radius.circular(999);
    final borderRadius = nearLeft
        ? BorderRadius.horizontal(left: outerCorner, right: innerCorner)
        : BorderRadius.horizontal(left: innerCorner, right: outerCorner);

    final p = widget.palette;
    final color = widget.task.done ? p.success : p.bar;
    final pct = widget.task.progress.clamp(0, 100);
    final bgColor = p.card.withValues(
      alpha: widget.surfaceMode == 'liquid'
          ? 0.86
          : (widget.surfaceMode == 'frosted' ? 0.92 : 0.98),
    );

    return Stack(
      children: [
        // 水滴脱离液面时的拉丝颈部动画层
        if (showTether)
          Positioned.fill(
            child: IgnorePointer(
              child: CustomPaint(
                painter: _DropletTetherPainter(
                  fromLeft: nearLeft,
                  edgeDist: edgeDist,
                  maxDist: _tetherMaxDist,
                  pillY: y,
                  pillH: _pillH,
                  screenW: screenW,
                  fillColor: bgColor,
                  borderColor: color.withValues(alpha: 0.65),
                ),
              ),
            ),
          ),
        Positioned(
          left: x,
          top: y,
          child: GestureDetector(
            behavior: HitTestBehavior.opaque,
            onPanStart: (_) {
              _snapCtrl.stop();
              _dragX = x;
              _dragY = y;
              _totalDrag = 0;
              setState(() => _dragging = true);
            },
            onPanUpdate: (details) {
              _totalDrag += details.delta.distance;
              setState(() {
                _dragX = ((_dragX ?? x) + details.delta.dx)
                    .clamp(0.0, screenW - _pillW);
                _dragY = ((_dragY ?? y) + details.delta.dy).clamp(minY, maxY);
              });
            },
            onPanEnd: (_) {
              final finalX = _dragX ?? x;
              final finalY = _dragY ?? y;
              final goRight = (finalX + _pillW / 2) >= screenW / 2;
              final targetX = goRight ? (screenW - _pillW) : 0.0;
              final targetY = finalY.clamp(minY, maxY);

              widget.task.pillOnRight = goRight;
              widget.task.pillYFraction =
                  ((targetY - minY) / math.max(1.0, maxY - minY)).clamp(0.0, 1.0);

              final wasTap = _totalDrag < 8.0;
              _currentX = finalX;
              _currentY = targetY;
              _xAnim = Tween<double>(begin: finalX, end: targetX).animate(
                CurvedAnimation(parent: _snapCtrl, curve: Curves.easeOutBack),
              );
              _yAnim = AlwaysStoppedAnimation<double>(targetY);
              setState(() => _dragging = false);
              _snapCtrl.forward(from: 0);

              if (wasTap) {
                widget.onTap();
              }
            },
            onTap: widget.onTap,
            child: Transform.scale(
              alignment: nearLeft ? Alignment.centerLeft : Alignment.centerRight,
              scaleX: scaleX,
              scaleY: scaleY,
              child: Material(
                type: MaterialType.transparency,
                child: Container(
                  width: _pillW,
                  height: _pillH,
                  padding: EdgeInsets.fromLTRB(
                    nearLeft ? 10 : 12,
                    6,
                    nearLeft ? 12 : 10,
                    6,
                  ),
                  decoration: BoxDecoration(
                    color: bgColor,
                    borderRadius: borderRadius,
                    border: Border.all(
                      color: color.withValues(alpha: 0.72),
                      width: 1.5,
                    ),
                    boxShadow: [
                      BoxShadow(
                        color: color.withValues(alpha: 0.24),
                        blurRadius: 14,
                        offset: Offset(nearLeft ? 2 : -2, 4),
                      ),
                      BoxShadow(
                        color: Colors.black
                            .withValues(alpha: p.isDark ? 0.35 : 0.08),
                        blurRadius: 10,
                        offset: const Offset(0, 3),
                      ),
                    ],
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      SizedBox(
                        width: 26,
                        height: 26,
                        child: CustomPaint(
                          painter: _MiniRingPainter(
                            progress: pct / 100.0,
                            color: color,
                            trackColor: color.withValues(alpha: 0.16),
                          ),
                          child: Center(
                            child: widget.task.done
                                ? Icon(Icons.check_rounded,
                                    size: 13, color: color)
                                : Container(
                                    width: 5.5,
                                    height: 5.5,
                                    decoration: BoxDecoration(
                                      color: color,
                                      shape: BoxShape.circle,
                                    ),
                                  ),
                          ),
                        ),
                      ),
                      const SizedBox(width: 6),
                      Text(
                        '$pct%',
                        style: TextStyle(
                          fontSize: 13,
                          fontWeight: FontWeight.w800,
                          color: p.textPrimary,
                          decoration: TextDecoration.none,
                          fontFeatures: const [FontFeature.tabularFigures()],
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}

/// 液滴脱离屏幕边缘时的贝塞尔拉丝颈部绘制
class _DropletTetherPainter extends CustomPainter {
  final bool fromLeft;
  final double edgeDist;
  final double maxDist;
  final double pillY;
  final double pillH;
  final double screenW;
  final Color fillColor;
  final Color borderColor;

  const _DropletTetherPainter({
    required this.fromLeft,
    required this.edgeDist,
    required this.maxDist,
    required this.pillY,
    required this.pillH,
    required this.screenW,
    required this.fillColor,
    required this.borderColor,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final t = (1.0 - edgeDist / maxDist).clamp(0.0, 1.0);
    if (t <= 0.02) return;

    final wallX = fromLeft ? 0.0 : screenW;
    final attachX = fromLeft ? edgeDist : screenW - edgeDist;
    final cy = pillY + pillH / 2;
    final halfBase = (pillH * 0.42) * t;
    final pinchY = (pillH * 0.14) * t;
    final midX = (wallX + attachX) / 2;

    final path = Path()
      ..moveTo(wallX, cy - halfBase)
      ..quadraticBezierTo(midX, cy - pinchY, attachX + (fromLeft ? 8 : -8), cy - pillH * 0.34)
      ..lineTo(attachX + (fromLeft ? 8 : -8), cy + pillH * 0.34)
      ..quadraticBezierTo(midX, cy + pinchY, wallX, cy + halfBase)
      ..close();

    canvas.drawPath(
      path,
      Paint()
        ..color = fillColor.withValues(alpha: 0.85 * t)
        ..style = PaintingStyle.fill,
    );
    canvas.drawPath(
      path,
      Paint()
        ..color = borderColor.withValues(alpha: 0.55 * t)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.2,
    );
  }

  @override
  bool shouldRepaint(covariant _DropletTetherPainter old) =>
      old.edgeDist != edgeDist ||
      old.pillY != pillY ||
      old.fromLeft != fromLeft;
}

class _MiniRingPainter extends CustomPainter {
  final double progress;
  final Color color;
  final Color trackColor;
  const _MiniRingPainter({
    required this.progress,
    required this.color,
    required this.trackColor,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final radius = size.width / 2 - 2.5;
    final rect = Rect.fromCircle(center: center, radius: radius);
    canvas.drawCircle(
      center,
      radius,
      Paint()
        ..color = trackColor
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3.2,
    );
    final sweep = math.max(0.06, progress.clamp(0.0, 1.0)) * 2 * math.pi;
    canvas.drawArc(
      rect,
      -math.pi / 2,
      sweep,
      false,
      Paint()
        ..color = color
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3.2
        ..strokeCap = StrokeCap.round,
    );
  }

  @override
  bool shouldRepaint(covariant _MiniRingPainter old) =>
      old.progress != progress || old.color != color;
}
