import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'screens/home_screen.dart';
import 'screens/settings_screen.dart';
import 'screens/stats_screen.dart';
import 'screens/wrong_screen.dart';
import 'state/app_state.dart';
import 'theme/app_theme.dart';
import 'utils/adaptive_layout.dart';
import 'widgets/floating_tab_bar.dart';

class XiaoxintikuApp extends StatelessWidget {
  final AppState state;
  const XiaoxintikuApp({super.key, required this.state});

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: state,
      builder: (context, _) {
        final p = state.palette;
        final scale = (state.settings.fontScale / 100.0).clamp(0.85, 1.3);
        return MaterialApp(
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
            return MediaQuery(
              data: mq.copyWith(textScaler: TextScaler.linear(mergedScale)),
              child: child ?? const SizedBox.shrink(),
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
