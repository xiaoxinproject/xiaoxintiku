import 'dart:ui';
import 'package:flutter/material.dart';

/// 精确复刻微信小程序 2.1.1beta utils/theme.js 的 6 套配色与 3 档材质
class AppPalette {
  final String key;
  final String name;
  final bool isDark;
  final Color bg;
  final Color card;
  final Color line;
  final Color bar;
  final Color dot1;
  final Color dot2;
  final Color textPrimary;
  final Color textSecondary;
  final Color textMuted;
  final Color danger;
  final Color warning;

  const AppPalette({
    required this.key,
    required this.name,
    required this.isDark,
    required this.bg,
    required this.card,
    required this.line,
    required this.bar,
    required this.dot1,
    required this.dot2,
    required this.textPrimary,
    required this.textSecondary,
    required this.textMuted,
    this.danger = const Color(0xFFE11D48),
    this.warning = const Color(0xFFD97706),
  });

  Color get success => dot2;
  Color get accent => dot1;

  /// 用于兼容旧调用处（与 Mini Program 顶栏颜色一致）
  Color get navBg => bar;

  static const List<AppPalette> all = [
    AppPalette(
      key: 'default',
      name: '晴空蔚蓝',
      isDark: false,
      bg: Color(0xFFF2F4F7),
      card: Color(0xFFFFFFFF),
      line: Color(0xFFD8DEE8),
      bar: Color(0xFF16325C),
      dot1: Color(0xFF16325C),
      dot2: Color(0xFF10B981),
      textPrimary: Color(0xFF0F172A),
      textSecondary: Color(0xFF475569),
      textMuted: Color(0xFF64748B),
    ),
    AppPalette(
      key: 'paper',
      name: '秋叶暖笺',
      isDark: false,
      bg: Color(0xFFF6EFE0),
      card: Color(0xFFFBF6EB),
      line: Color(0xFFE2D2B5),
      bar: Color(0xFFA35D32),
      dot1: Color(0xFFD97745),
      dot2: Color(0xFF5D9B6E),
      textPrimary: Color(0xFF2E2118),
      textSecondary: Color(0xFF614C3D),
      textMuted: Color(0xFF8C7562),
    ),
    AppPalette(
      key: 'sage',
      name: '竹影清茗',
      isDark: false,
      bg: Color(0xFFE8F0E6),
      card: Color(0xFFF4F8F2),
      line: Color(0xFFC6DAC9),
      bar: Color(0xFF356244),
      dot1: Color(0xFF4A7C59),
      dot2: Color(0xFFC59B57),
      textPrimary: Color(0xFF1B2E22),
      textSecondary: Color(0xFF45614E),
      textMuted: Color(0xFF6C8574),
    ),
    AppPalette(
      key: 'rose',
      name: '朝雾海棠',
      isDark: false,
      bg: Color(0xFFF7ECEF),
      card: Color(0xFFFCF6F8),
      line: Color(0xFFE8CED5),
      bar: Color(0xFF9C3F59),
      dot1: Color(0xFFC4647E),
      dot2: Color(0xFF6FA884),
      textPrimary: Color(0xFF331B23),
      textSecondary: Color(0xFF6E4754),
      textMuted: Color(0xFF96727D),
    ),
    AppPalette(
      key: 'obsidian',
      name: '静夜砚黑',
      isDark: true,
      bg: Color(0xFF0C0D10),
      card: Color(0xFF181A20),
      line: Color(0xFF2D313C),
      bar: Color(0xFFE5E7EB),
      dot1: Color(0xFFF3F4F6),
      dot2: Color(0xFF34D399),
      textPrimary: Color(0xFFF3F4F6),
      textSecondary: Color(0xFFA1A7B3),
      textMuted: Color(0xFF6E7582),
      danger: Color(0xFFFB7185),
      warning: Color(0xFFFBBF24),
    ),
    AppPalette(
      key: 'dark',
      name: '星海深蓝',
      isDark: true,
      bg: Color(0xFF10141C),
      card: Color(0xFF1A1F2A),
      line: Color(0xFF2B3344),
      bar: Color(0xFF5D8CD6),
      dot1: Color(0xFF60A5FA),
      dot2: Color(0xFF4ADE80),
      textPrimary: Color(0xFFF1F5F9),
      textSecondary: Color(0xFF94A3B8),
      textMuted: Color(0xFF64748B),
      danger: Color(0xFFFB7185),
      warning: Color(0xFFFBBF24),
    ),
  ];

  static AppPalette byKey(String key) {
    return all.firstWhere((p) => p.key == key, orElse: () => all.first);
  }
}

class SurfaceModeMeta {
  final String key;
  final String label;
  final String desc;
  const SurfaceModeMeta(this.key, this.label, this.desc);

  static const List<SurfaceModeMeta> all = [
    SurfaceModeMeta('normal', '普通', '纯色实底，低耗电高对比'),
    SurfaceModeMeta('frosted', '磨砂质感', '毛玻璃模糊与柔光斜纹'),
    SurfaceModeMeta('liquid', '液态玻璃', '高透折射与灵动高光边框'),
  ];
}

ThemeData buildMaterialTheme(AppPalette p, int fontScale) {
  final base = p.isDark ? Brightness.dark : Brightness.light;
  final scheme = ColorScheme(
    brightness: base,
    primary: p.bar,
    onPrimary:
        p.isDark && p.key == 'obsidian' ? const Color(0xFF0C0D10) : Colors.white,
    secondary: p.dot2,
    onSecondary: Colors.white,
    error: p.danger,
    onError: Colors.white,
    surface: p.card,
    onSurface: p.textPrimary,
    outline: p.line,
  );
  return ThemeData(
    useMaterial3: true,
    brightness: base,
    colorScheme: scheme,
    scaffoldBackgroundColor: p.bg,
    cardColor: p.card,
    dividerColor: p.line,
    appBarTheme: AppBarTheme(
      backgroundColor: Colors.transparent,
      elevation: 0,
      scrolledUnderElevation: 0,
      foregroundColor: p.textPrimary,
      titleTextStyle: TextStyle(
        color: p.textPrimary,
        fontSize: 18 * (fontScale / 100.0),
        fontWeight: FontWeight.w700,
      ),
    ),
    snackBarTheme: SnackBarThemeData(
      behavior: SnackBarBehavior.floating,
      insetPadding: const EdgeInsets.fromLTRB(16, 0, 16, 96),
      backgroundColor:
          p.isDark ? const Color(0xFF232836) : const Color(0xFF1E293B),
      contentTextStyle: const TextStyle(color: Colors.white, fontSize: 13),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
    ),
  );
}

/// 统一材质卡片：强化 磨砂质感（frosted）与 液态玻璃（liquid）的高光渐变与背景模糊
class GlassCard extends StatelessWidget {
  final Widget child;
  final AppPalette palette;
  final String surfaceMode;
  final EdgeInsetsGeometry padding;
  final EdgeInsetsGeometry? margin;
  final BorderRadius borderRadius;
  final VoidCallback? onTap;
  final VoidCallback? onLongPress;
  final Color? tintColor;
  final Color? borderColor;
  final bool enableBlur;

  const GlassCard({
    super.key,
    required this.child,
    required this.palette,
    required this.surfaceMode,
    this.padding = const EdgeInsets.all(16),
    this.margin,
    this.borderRadius = const BorderRadius.all(Radius.circular(20)),
    this.onTap,
    this.onLongPress,
    this.tintColor,
    this.borderColor,
    this.enableBlur = true,
  });

  @override
  Widget build(BuildContext context) {
    final isLiquid = surfaceMode == 'liquid';
    final isFrosted = surfaceMode == 'frosted';
    final baseColor = tintColor ?? palette.card;

    double blurSigma = 0;
    Color resolvedBorderColor = palette.line;
    double borderWidth = 0.85;
    Gradient? gradient;
    Color? solidColor;
    List<BoxShadow> shadows;

    if (isLiquid && !enableBlur) {
      // 模拟静止液态玻璃的柔和底色渐变，避免拖动抬起时骤然变成纯白卡片
      solidColor = null;
      gradient = LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: palette.isDark
            ? [
                Color.alphaBlend(Colors.white.withValues(alpha: 0.16), palette.bg),
                Color.alphaBlend(palette.bar.withValues(alpha: 0.14), baseColor),
              ]
            : [
                Color.alphaBlend(Colors.white.withValues(alpha: 0.52), palette.bg),
                Color.alphaBlend(palette.bar.withValues(alpha: 0.10), palette.bg),
              ],
      );
      borderWidth = 1.4;
      resolvedBorderColor = palette.isDark
          ? Colors.white.withValues(alpha: 0.28)
          : Colors.white.withValues(alpha: 0.92);
      shadows = const [];
    } else if (isFrosted && !enableBlur) {
      solidColor = null;
      gradient = LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: palette.isDark
            ? [
                Color.alphaBlend(Colors.white.withValues(alpha: 0.10), baseColor),
                baseColor,
              ]
            : [
                Color.alphaBlend(Colors.white.withValues(alpha: 0.58), palette.bg),
                Color.alphaBlend(palette.bar.withValues(alpha: 0.06), palette.bg),
              ],
      );
      borderWidth = 1.15;
      resolvedBorderColor = palette.isDark
          ? Colors.white.withValues(alpha: 0.22)
          : Colors.white.withValues(alpha: 0.88);
      shadows = const [];
    } else if (isLiquid) {
      blurSigma = 36;
      borderWidth = 1.35;
      resolvedBorderColor = palette.isDark
          ? Colors.white.withValues(alpha: 0.32)
          : Colors.white.withValues(alpha: 0.96);
      gradient = LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: palette.isDark
            ? [
                Colors.white.withValues(alpha: 0.20),
                baseColor.withValues(alpha: 0.28),
                palette.bar.withValues(alpha: 0.18),
              ]
            : [
                Colors.white.withValues(alpha: 0.64),
                baseColor.withValues(alpha: 0.32),
                Color.alphaBlend(
                  palette.bar.withValues(alpha: 0.14),
                  Colors.white,
                ).withValues(alpha: 0.42),
              ],
      );
      shadows = [
        BoxShadow(
          color: palette.bar.withValues(alpha: palette.isDark ? 0.28 : 0.12),
          blurRadius: 28,
          offset: const Offset(0, 12),
        ),
        BoxShadow(
          color: Colors.black.withValues(alpha: palette.isDark ? 0.38 : 0.08),
          blurRadius: 12,
          offset: const Offset(0, 4),
        ),
      ];
    } else if (isFrosted) {
      blurSigma = 24;
      borderWidth = 1.15;
      resolvedBorderColor = palette.isDark
          ? Colors.white.withValues(alpha: 0.20)
          : Colors.white.withValues(alpha: 0.90);
      gradient = LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: palette.isDark
            ? [
                baseColor.withValues(alpha: 0.58),
                baseColor.withValues(alpha: 0.46),
              ]
            : [
                Colors.white.withValues(alpha: 0.58),
                baseColor.withValues(alpha: 0.42),
              ],
      );
      shadows = [
        BoxShadow(
          color: Colors.black.withValues(alpha: palette.isDark ? 0.24 : 0.05),
          blurRadius: 16,
          offset: const Offset(0, 6),
        ),
      ];
    } else {
      solidColor = baseColor;
      shadows = [
        BoxShadow(
          color: Colors.black.withValues(alpha: palette.isDark ? 0.18 : 0.03),
          blurRadius: 8,
          offset: const Offset(0, 3),
        ),
      ];
    }

    Widget box = Container(
      padding: padding,
      decoration: BoxDecoration(
        color: solidColor,
        gradient: gradient,
        borderRadius: borderRadius,
        border: Border.all(color: borderColor ?? resolvedBorderColor, width: borderWidth),
        boxShadow: shadows,
      ),
      child: child,
    );

    if (blurSigma > 0 && enableBlur) {
      box = ClipRRect(
        borderRadius: borderRadius,
        child: BackdropFilter(
          filter: ImageFilter.blur(sigmaX: blurSigma, sigmaY: blurSigma),
          child: box,
        ),
      );
    }

    if (onTap != null || onLongPress != null) {
      box = Material(
        color: Colors.transparent,
        child: InkWell(
          borderRadius: borderRadius,
          onTap: onTap,
          onLongPress: onLongPress,
          child: box,
        ),
      );
    }

    if (margin != null) {
      return Padding(padding: margin!, child: box);
    }
    return box;
  }
}

/// 统一的小胶囊徽标
class PillBadge extends StatelessWidget {
  final String text;
  final Color color;
  final IconData? icon;

  const PillBadge({
    super.key,
    required this.text,
    required this.color,
    this.icon,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.13),
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: color.withValues(alpha: 0.28), width: 0.7),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (icon != null) ...[
            Icon(icon, size: 11, color: color),
            const SizedBox(width: 3),
          ],
          Flexible(
            child: Text(
              text,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                color: color,
                fontSize: 11,
                fontWeight: FontWeight.w600,
                height: 1.1,
              ),
            ),
          ),
        ],
      ),
    );
  }
}


/// 轻量内联材质底色辅助（让刷题页/结算页等非 GlassCard 容器同样随 surfaceMode 通透变化）
Color glassSurfaceColor(AppPalette palette, String surfaceMode, {Color? base}) {
  final c = base ?? palette.card;
  if (surfaceMode == 'liquid') {
    return palette.isDark
        ? Color.alphaBlend(Colors.white.withValues(alpha: 0.08), c).withValues(alpha: 0.46)
        : Color.alphaBlend(Colors.white.withValues(alpha: 0.34), c).withValues(alpha: 0.54);
  }
  if (surfaceMode == 'frosted') {
    return palette.isDark
        ? c.withValues(alpha: 0.62)
        : Color.alphaBlend(Colors.white.withValues(alpha: 0.24), c).withValues(alpha: 0.68);
  }
  return c;
}
