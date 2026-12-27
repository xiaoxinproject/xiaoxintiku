import 'dart:ui';
import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

class FloatingTabItem {
  final IconData icon;
  final IconData activeIcon;
  final String label;
  const FloatingTabItem({
    required this.icon,
    required this.activeIcon,
    required this.label,
  });
}

/// 复刻小程序 2.1.1beta 悬浮胶囊底栏 + 液态玻璃模糊 + 弹簧气泡指示器
class FloatingCapsuleTabBar extends StatelessWidget {
  final int currentIndex;
  final ValueChanged<int> onTap;
  final AppPalette palette;
  final String surfaceMode;
  final int badgeCount;

  static const List<FloatingTabItem> tabs = [
    FloatingTabItem(
      icon: Icons.menu_book_outlined,
      activeIcon: Icons.menu_book_rounded,
      label: '题库',
    ),
    FloatingTabItem(
      icon: Icons.error_outline_rounded,
      activeIcon: Icons.error_rounded,
      label: '错题',
    ),
    FloatingTabItem(
      icon: Icons.analytics_outlined,
      activeIcon: Icons.analytics_rounded,
      label: '学情',
    ),
    FloatingTabItem(
      icon: Icons.settings_outlined,
      activeIcon: Icons.settings_rounded,
      label: '设置',
    ),
  ];

  const FloatingCapsuleTabBar({
    super.key,
    required this.currentIndex,
    required this.onTap,
    required this.palette,
    required this.surfaceMode,
    this.badgeCount = 0,
  });

  @override
  Widget build(BuildContext context) {
    final isLiquid = surfaceMode == 'liquid';
    final isFrosted = surfaceMode == 'frosted';
    final bgColor = isLiquid
        ? palette.card.withValues(alpha: palette.isDark ? 0.65 : 0.72)
        : isFrosted
            ? palette.card.withValues(alpha: palette.isDark ? 0.82 : 0.88)
            : palette.card;

    final border = isLiquid
        ? (palette.isDark
            ? Colors.white.withValues(alpha: 0.18)
            : Colors.white.withValues(alpha: 0.90))
        : palette.line;

    final barContent = Container(
      height: 64,
      margin: const EdgeInsets.fromLTRB(18, 0, 18, 14),
      padding: const EdgeInsets.all(6),
      decoration: BoxDecoration(
        color: bgColor,
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: border, width: isLiquid ? 1.2 : 0.8),
        boxShadow: [
          BoxShadow(
            color: Colors.black.withValues(alpha: palette.isDark ? 0.35 : 0.10),
            blurRadius: 24,
            offset: const Offset(0, 10),
          ),
        ],
      ),
      child: LayoutBuilder(
        builder: (context, constraints) {
          final slotW = constraints.maxWidth / tabs.length;
          return Stack(
            children: [
              // 弹簧滑动气泡指示器
              AnimatedPositioned(
                duration: const Duration(milliseconds: 340),
                curve: Curves.elasticOut,
                left: slotW * currentIndex,
                top: 0,
                bottom: 0,
                width: slotW,
                child: Container(
                  margin: const EdgeInsets.symmetric(horizontal: 2),
                  decoration: BoxDecoration(
                    color: palette.bar.withValues(alpha: palette.isDark ? 0.22 : 0.12),
                    borderRadius: BorderRadius.circular(999),
                  ),
                ),
              ),
              Row(
                children: List.generate(tabs.length, (i) {
                  final item = tabs[i];
                  final selected = i == currentIndex;
                  final fg = selected ? palette.bar : palette.textMuted;
                  return Expanded(
                    child: InkWell(
                      borderRadius: BorderRadius.circular(999),
                      onTap: () => onTap(i),
                      child: Stack(
                        alignment: Alignment.center,
                        children: [
                          Column(
                            mainAxisAlignment: MainAxisAlignment.center,
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(
                                selected ? item.activeIcon : item.icon,
                                size: 22,
                                color: fg,
                              ),
                              const SizedBox(height: 2),
                              Text(
                                item.label,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(
                                  fontSize: 11,
                                  fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                                  color: fg,
                                  height: 1.05,
                                  decoration: TextDecoration.none,
                                ),
                              ),
                            ],
                          ),
                          if (i == 1 && badgeCount > 0)
                            Positioned(
                              top: 4,
                              right: (slotW * 0.20).clamp(8.0, 28.0),
                              child: Container(
                                padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
                                decoration: BoxDecoration(
                                  color: palette.danger,
                                  borderRadius: BorderRadius.circular(999),
                                ),
                                child: Text(
                                  badgeCount > 99 ? '99+' : '$badgeCount',
                                  style: const TextStyle(
                                    color: Colors.white,
                                    fontSize: 9,
                                    fontWeight: FontWeight.w700,
                                    decoration: TextDecoration.none,
                                  ),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ),
                  );
                }),
              ),
            ],
          );
        },
      ),
    );

    final wrapped = Material(
      type: MaterialType.transparency,
      child: barContent,
    );

    if (isLiquid || isFrosted) {
      return SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(18, 0, 18, 14),
          child: ClipRRect(
            borderRadius: BorderRadius.circular(999),
            child: BackdropFilter(
              filter: ImageFilter.blur(
                sigmaX: isLiquid ? 22 : 12,
                sigmaY: isLiquid ? 22 : 12,
              ),
              child: Material(
                type: MaterialType.transparency,
                child: Container(
                  height: 64,
                  padding: const EdgeInsets.all(6),
                  decoration: BoxDecoration(
                    color: bgColor,
                    borderRadius: BorderRadius.circular(999),
                    border: Border.all(color: border, width: isLiquid ? 1.2 : 0.8),
                  ),
                  child: LayoutBuilder(
                    builder: (context, constraints) {
                      final slotW = constraints.maxWidth / tabs.length;
                      return Stack(
                        children: [
                          AnimatedPositioned(
                            duration: const Duration(milliseconds: 340),
                            curve: Curves.elasticOut,
                            left: slotW * currentIndex,
                            top: 0,
                            bottom: 0,
                            width: slotW,
                            child: Container(
                              margin: const EdgeInsets.symmetric(horizontal: 2),
                              decoration: BoxDecoration(
                                color: palette.bar
                                    .withValues(alpha: palette.isDark ? 0.22 : 0.12),
                                borderRadius: BorderRadius.circular(999),
                              ),
                            ),
                          ),
                          Row(
                            children: List.generate(tabs.length, (i) {
                              final item = tabs[i];
                              final selected = i == currentIndex;
                              final fg = selected ? palette.bar : palette.textMuted;
                              return Expanded(
                                child: InkWell(
                                  borderRadius: BorderRadius.circular(999),
                                  onTap: () => onTap(i),
                                  child: Stack(
                                    alignment: Alignment.center,
                                    children: [
                                      Column(
                                        mainAxisAlignment: MainAxisAlignment.center,
                                        mainAxisSize: MainAxisSize.min,
                                        children: [
                                          Icon(
                                            selected ? item.activeIcon : item.icon,
                                            size: 22,
                                            color: fg,
                                          ),
                                          const SizedBox(height: 2),
                                          Text(
                                            item.label,
                                            maxLines: 1,
                                            overflow: TextOverflow.ellipsis,
                                            style: TextStyle(
                                              fontSize: 11,
                                              fontWeight:
                                                  selected ? FontWeight.w700 : FontWeight.w500,
                                              color: fg,
                                              height: 1.05,
                                              decoration: TextDecoration.none,
                                            ),
                                          ),
                                        ],
                                      ),
                                      if (i == 1 && badgeCount > 0)
                                        Positioned(
                                          top: 4,
                                          right: (slotW * 0.20).clamp(8.0, 28.0),
                                          child: Container(
                                            padding: const EdgeInsets.symmetric(
                                                horizontal: 5, vertical: 1),
                                            decoration: BoxDecoration(
                                              color: palette.danger,
                                              borderRadius: BorderRadius.circular(999),
                                            ),
                                            child: Text(
                                              badgeCount > 99 ? '99+' : '$badgeCount',
                                              style: const TextStyle(
                                                color: Colors.white,
                                                fontSize: 9,
                                                fontWeight: FontWeight.w700,
                                                decoration: TextDecoration.none,
                                              ),
                                            ),
                                          ),
                                        ),
                                    ],
                                  ),
                                ),
                              );
                            }),
                          ),
                        ],
                      );
                    },
                  ),
                ),
              ),
            ),
          ),
        ),
      );
    }
    return SafeArea(top: false, child: wrapped);
  }
}
