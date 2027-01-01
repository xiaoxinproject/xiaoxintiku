import 'dart:ui';
import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

/// 1:1 复刻小程序 app.wxss 的通栏渐变头部（.masthead）
/// 包含右上角白色折射光斑 + 左下角琥珀暖光 (#d99a2b) + 书页对勾品牌标记
class AppMasthead extends StatelessWidget {
  final AppPalette palette;
  final String title;
  final String subtitle;
  final double fontScale;

  const AppMasthead({
    super.key,
    required this.palette,
    required this.title,
    required this.subtitle,
    this.fontScale = 1.0,
  });

  @override
  Widget build(BuildContext context) {
    final topPad = MediaQuery.of(context).padding.top;
    final startColor = Color.lerp(palette.bar, Colors.black, 0.25)!;
    final endColor = Color.lerp(palette.bar, const Color(0xFF1D4478), 0.35)!;

    return Container(
      width: double.infinity,
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: const Alignment(-0.8, -1.0),
          end: const Alignment(0.8, 1.0),
          colors: palette.isDark
              ? [const Color(0xFF141B29), palette.card, const Color(0xFF1E293D)]
              : [startColor, palette.bar, endColor],
        ),
        borderRadius: const BorderRadius.vertical(bottom: Radius.circular(20)),
      ),
      child: Stack(
        children: [
          // 右上角白色折射光斑
          Positioned(
            right: -70,
            top: -80,
            child: Container(
              width: 210,
              height: 210,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    Colors.white.withValues(alpha: palette.isDark ? 0.12 : 0.22),
                    Colors.transparent,
                  ],
                ),
              ),
            ),
          ),
          // 左下角琥珀暖光
          Positioned(
            left: -55,
            bottom: -90,
            child: Container(
              width: 180,
              height: 180,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    const Color(0xFFD99A2B).withValues(alpha: palette.isDark ? 0.20 : 0.34),
                    Colors.transparent,
                  ],
                ),
              ),
            ),
          ),
          Padding(
            padding: EdgeInsets.fromLTRB(16, topPad + 14, 16, 48),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    // 品牌标记（对应小程序 .brand-mark）
                    Container(
                      width: 28,
                      height: 28,
                      decoration: BoxDecoration(
                        color: Colors.white.withValues(alpha: 0.16),
                        borderRadius: BorderRadius.circular(8),
                      ),
                      padding: const EdgeInsets.all(4.5),
                      child: const BrandLogoMark(size: 19),
                    ),
                    const SizedBox(width: 8),
                    Text(
                      '小新题库',
                      style: TextStyle(
                        color: Colors.white.withValues(alpha: 0.86),
                        fontSize: 12.5 * fontScale,
                        letterSpacing: 1.5,
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 22),
                Text(
                  title,
                  style: TextStyle(
                    color: Colors.white,
                    fontSize: 26 * fontScale,
                    fontWeight: FontWeight.w700,
                    height: 1.32,
                    letterSpacing: 0.5,
                  ),
                ),
                if (subtitle.isNotEmpty) ...[
                  const SizedBox(height: 6),
                  Text(
                    subtitle,
                    style: TextStyle(
                      color: Colors.white.withValues(alpha: 0.76),
                      fontSize: 12.5 * fontScale,
                      height: 1.5,
                    ),
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// 1:1 复刻小程序内页顶部通栏页头（.page-head）
class PageHead extends StatelessWidget {
  final AppPalette palette;
  final String tag;
  final String title;
  final String? subtitle;
  final VoidCallback? onTitleTap;
  final bool showEditIcon;
  final Widget? bottom;
  final double fontScale;

  const PageHead({
    super.key,
    required this.palette,
    required this.tag,
    required this.title,
    this.subtitle,
    this.onTitleTap,
    this.showEditIcon = false,
    this.bottom,
    this.fontScale = 1.0,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 16),
      decoration: BoxDecoration(
        color: palette.card.withValues(alpha: palette.isDark ? 0.55 : 0.78),
        border: Border(bottom: BorderSide(color: palette.line, width: 0.6)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
            decoration: BoxDecoration(
              color: palette.bar.withValues(alpha: palette.isDark ? 0.22 : 0.10),
              borderRadius: BorderRadius.circular(6),
            ),
            child: Text(
              tag,
              style: TextStyle(
                fontSize: 11 * fontScale,
                fontWeight: FontWeight.w700,
                color: palette.bar,
                letterSpacing: 0.8,
              ),
            ),
          ),
          const SizedBox(height: 8),
          GestureDetector(
            onTap: onTitleTap,
            child: Row(
              children: [
                Flexible(
                  child: Text(
                    title,
                    style: TextStyle(
                      fontSize: 22 * fontScale,
                      fontWeight: FontWeight.w700,
                      color: palette.textPrimary,
                      height: 1.25,
                    ),
                  ),
                ),
                if (showEditIcon) ...[
                  const SizedBox(width: 6),
                  Icon(Icons.edit_outlined, size: 16, color: palette.textMuted),
                ],
              ],
            ),
          ),
          if (subtitle != null && subtitle!.isNotEmpty) ...[
            const SizedBox(height: 4),
            Text(
              subtitle!,
              style: TextStyle(
                fontSize: 12.5 * fontScale,
                color: palette.textMuted,
                height: 1.45,
              ),
            ),
          ],
          if (bottom != null) ...[
            const SizedBox(height: 14),
            bottom!,
          ],
        ],
      ),
    );
  }
}

/// 1:1 复刻小程序首页题库行左侧色块（.bank-tile.tone-*）
class BankTile extends StatelessWidget {
  final String title;
  final int toneIndex;
  const BankTile({super.key, required this.title, required this.toneIndex});

  static const List<List<Color>> _tones = [
    [Color(0xFF16325C), Color(0xFF2F5F9E)],
    [Color(0xFF12805C), Color(0xFF22A97A)],
    [Color(0xFFA35D32), Color(0xFFD97745)],
    [Color(0xFF9C3F59), Color(0xFFC4647E)],
    [Color(0xFF4F46E5), Color(0xFF7C3AED)],
    [Color(0xFF0F766E), Color(0xFF14B8A6)],
  ];

  @override
  Widget build(BuildContext context) {
    final pair = _tones[toneIndex.abs() % _tones.length];
    final ch = title.trim().isEmpty ? '题' : title.trim().substring(0, 1);
    return Container(
      width: 44,
      height: 44,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: pair,
        ),
        borderRadius: BorderRadius.circular(12),
      ),
      child: Text(
        ch,
        style: const TextStyle(
          color: Colors.white,
          fontSize: 18,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

/// 1:1 复刻小程序设置页迷你 UI 主题预览卡（.theme-card / .mini-ui）
class MiniThemePreviewCard extends StatelessWidget {
  final AppPalette preview;
  final bool selected;
  final VoidCallback onTap;

  const MiniThemePreviewCard({
    super.key,
    required this.preview,
    required this.selected,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 160),
        padding: const EdgeInsets.all(8),
        decoration: BoxDecoration(
          color: preview.bg,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(
            color: selected ? preview.bar : preview.line,
            width: selected ? 2.2 : 1.0,
          ),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            // .mini-top
            Row(
              children: [
                Container(
                  width: 24,
                  height: 5,
                  decoration: BoxDecoration(
                    color: preview.bar,
                    borderRadius: BorderRadius.circular(3),
                  ),
                ),
                const Spacer(),
                Container(
                  width: 5,
                  height: 5,
                  decoration: BoxDecoration(
                    color: preview.dot1,
                    shape: BoxShape.circle,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 5),
            // .mini-card
            Container(
              padding: const EdgeInsets.all(5),
              decoration: BoxDecoration(
                color: preview.card,
                borderRadius: BorderRadius.circular(6),
                border: Border.all(color: preview.line, width: 0.7),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    height: 4,
                    width: double.infinity,
                    decoration: BoxDecoration(
                      color: preview.line,
                      borderRadius: BorderRadius.circular(2),
                    ),
                  ),
                  const SizedBox(height: 4),
                  Row(
                    children: [
                      Container(
                        width: 6,
                        height: 6,
                        decoration: BoxDecoration(
                          color: preview.dot1,
                          shape: BoxShape.circle,
                        ),
                      ),
                      const SizedBox(width: 3),
                      Container(
                        width: 6,
                        height: 6,
                        decoration: BoxDecoration(
                          color: preview.dot2,
                          shape: BoxShape.circle,
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
            const SizedBox(height: 5),
            // .mini-bot
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceEvenly,
              children: [
                Container(
                  width: 14,
                  height: 3.5,
                  decoration: BoxDecoration(
                    color: preview.bar,
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
                Container(
                  width: 14,
                  height: 3.5,
                  decoration: BoxDecoration(
                    color: preview.line,
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
                Container(
                  width: 14,
                  height: 3.5,
                  decoration: BoxDecoration(
                    color: preview.line,
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 5),
            Row(
              children: [
                Expanded(
                  child: Text(
                    preview.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 10.5,
                      fontWeight: FontWeight.w700,
                      color: preview.isDark ? Colors.white : const Color(0xFF1F2937),
                    ),
                  ),
                ),
                if (selected)
                  Container(
                    width: 14,
                    height: 14,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: preview.bar,
                      shape: BoxShape.circle,
                    ),
                    child: Icon(
                      Icons.check_rounded,
                      size: 10,
                      color: preview.isDark && preview.key == 'obsidian'
                          ? const Color(0xFF0C0D10)
                          : Colors.white,
                    ),
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// 主色（palette.bar）上的安全前景文字色，适配静夜砚黑等浅 bar 深色主题
Color onBarColor(AppPalette p) =>
    p.isDark && p.key == 'obsidian' ? const Color(0xFF0C0D10) : Colors.white;

/// 统一底部面板拖拽条
class AppSheetHandle extends StatelessWidget {
  final AppPalette palette;
  const AppSheetHandle({super.key, required this.palette});

  @override
  Widget build(BuildContext context) {
    return Center(
      child: Container(
        width: 38,
        height: 4,
        margin: const EdgeInsets.only(top: 10, bottom: 10),
        decoration: BoxDecoration(
          color: palette.line.withValues(alpha: 0.9),
          borderRadius: BorderRadius.circular(999),
        ),
      ),
    );
  }
}

/// 统一毛玻璃居中弹窗壳（带模糊遮罩与缩放淡入动效）
Future<T?> showAppCustomDialog<T>({
  required BuildContext context,
  required AppPalette palette,
  required Widget Function(BuildContext ctx) builder,
  bool barrierDismissible = true,
  double maxWidth = 420,
}) {
  return showGeneralDialog<T>(
    context: context,
    barrierDismissible: barrierDismissible,
    barrierLabel: 'app_dialog',
    barrierColor: Colors.black.withValues(alpha: palette.isDark ? 0.56 : 0.36),
    transitionDuration: const Duration(milliseconds: 200),
    transitionBuilder: (ctx, anim, _, child) {
      final curved = CurvedAnimation(parent: anim, curve: Curves.easeOutCubic);
      return FadeTransition(
        opacity: curved,
        child: ScaleTransition(
          scale: Tween<double>(begin: 0.94, end: 1.0).animate(curved),
          child: child,
        ),
      );
    },
    pageBuilder: (ctx, _, __) {
      final bottomInset = MediaQuery.of(ctx).viewInsets.bottom;
      return BackdropFilter(
        filter: ImageFilter.blur(sigmaX: 10, sigmaY: 10),
        child: Center(
          child: Padding(
            padding: EdgeInsets.fromLTRB(20, 20, 20, 20 + bottomInset),
            child: Material(
              color: Colors.transparent,
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  maxWidth: maxWidth,
                  maxHeight: MediaQuery.of(ctx).size.height * 0.86,
                ),
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(24),
                  child: BackdropFilter(
                    filter: ImageFilter.blur(sigmaX: 20, sigmaY: 20),
                    child: Container(
                      decoration: BoxDecoration(
                        color: palette.card.withValues(
                          alpha: palette.isDark ? 0.94 : 0.96,
                        ),
                        borderRadius: BorderRadius.circular(24),
                        border: Border.all(
                          color: palette.isDark
                              ? Colors.white.withValues(alpha: 0.14)
                              : palette.line.withValues(alpha: 0.85),
                          width: 1.0,
                        ),
                        boxShadow: [
                          BoxShadow(
                            color: Colors.black.withValues(alpha: 0.18),
                            blurRadius: 34,
                            offset: const Offset(0, 14),
                          ),
                        ],
                      ),
                      child: builder(ctx),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      );
    },
  );
}

/// 1:1 复刻小程序统一弹窗（components/app-modal）
Future<bool?> showAppModal({
  required BuildContext context,
  required AppPalette palette,
  required String title,
  required String content,
  String? badgeText,
  String confirmText = '确定',
  String cancelText = '取消',
  bool showCancel = true,
  bool danger = false,
}) {
  final toneColor = danger ? palette.danger : palette.bar;
  final confirmFg = danger ? Colors.white : onBarColor(palette);
  final softTint = Color.alphaBlend(palette.bar.withValues(alpha: 0.08), palette.card);
  return showAppCustomDialog<bool>(
    context: context,
    palette: palette,
    maxWidth: 360,
    builder: (ctx) => Padding(
      padding: const EdgeInsets.fromLTRB(22, 22, 22, 18),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (badgeText != null && badgeText.isNotEmpty) ...[
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
              decoration: BoxDecoration(
                color: toneColor.withValues(alpha: 0.12),
                borderRadius: BorderRadius.circular(999),
              ),
              child: Text(
                badgeText,
                style: TextStyle(
                  fontSize: 11,
                  fontWeight: FontWeight.w700,
                  color: toneColor,
                ),
              ),
            ),
            const SizedBox(height: 10),
          ],
          Text(
            title,
            textAlign: TextAlign.center,
            style: TextStyle(
              fontSize: 17.5,
              fontWeight: FontWeight.w800,
              color: palette.textPrimary,
            ),
          ),
          const SizedBox(height: 8),
          Text(
            content,
            textAlign: TextAlign.center,
            style: TextStyle(
              fontSize: 13.5,
              color: palette.textSecondary,
              height: 1.55,
            ),
          ),
          const SizedBox(height: 20),
          Row(
            children: [
              if (showCancel) ...[
                Expanded(
                  child: GestureDetector(
                    onTap: () => Navigator.pop(ctx, false),
                    child: Container(
                      height: 43,
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: softTint,
                        borderRadius: BorderRadius.circular(999),
                      ),
                      child: Text(
                        cancelText,
                        style: TextStyle(
                          fontSize: 14,
                          fontWeight: FontWeight.w700,
                          color: palette.textPrimary,
                        ),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 10),
              ],
              Expanded(
                child: GestureDetector(
                  onTap: () => Navigator.pop(ctx, true),
                  child: Container(
                    height: 43,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: toneColor,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: Text(
                      confirmText,
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w700,
                        color: confirmFg,
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    ),
  );
}

/// 统一文本输入弹窗（替代原生 AlertDialog）
Future<String?> showAppInputDialog({
  required BuildContext context,
  required AppPalette palette,
  required String title,
  String initialValue = '',
  String? hintText,
  String? suffixText,
  String? subtitle,
  String confirmText = '保存',
  String cancelText = '取消',
  TextInputType keyboardType = TextInputType.text,
  int minLines = 1,
  int maxLines = 1,
  bool autofocus = true,
}) async {
  final ctrl = TextEditingController(text: initialValue);
  final softTint = Color.alphaBlend(palette.bar.withValues(alpha: 0.08), palette.card);
  final result = await showAppCustomDialog<String>(
    context: context,
    palette: palette,
    maxWidth: 380,
    builder: (ctx) => Padding(
      padding: const EdgeInsets.fromLTRB(22, 20, 22, 18),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            title,
            style: TextStyle(
              fontSize: 17.5,
              fontWeight: FontWeight.w800,
              color: palette.textPrimary,
            ),
          ),
          if (subtitle != null && subtitle.isNotEmpty) ...[
            const SizedBox(height: 6),
            Text(
              subtitle,
              style: TextStyle(
                fontSize: 12.5,
                color: palette.textMuted,
              ),
            ),
          ],
          const SizedBox(height: 14),
          Container(
            decoration: BoxDecoration(
              color: softTint,
              borderRadius: BorderRadius.circular(14),
              border: Border.all(color: palette.line.withValues(alpha: 0.6)),
            ),
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 2),
            child: TextField(
              controller: ctrl,
              autofocus: autofocus,
              keyboardType: keyboardType,
              minLines: minLines,
              maxLines: maxLines,
              style: TextStyle(
                fontSize: 14.5,
                color: palette.textPrimary,
                height: 1.45,
              ),
              decoration: InputDecoration(
                hintText: hintText,
                hintStyle: TextStyle(fontSize: 13.5, color: palette.textMuted),
                suffixText: suffixText,
                suffixStyle: TextStyle(
                  fontSize: 13,
                  color: palette.textSecondary,
                  fontWeight: FontWeight.w600,
                ),
                border: InputBorder.none,
              ),
              onSubmitted: maxLines == 1
                  ? (v) => Navigator.pop(ctx, v)
                  : null,
            ),
          ),
          const SizedBox(height: 18),
          Row(
            children: [
              Expanded(
                child: GestureDetector(
                  onTap: () => Navigator.pop(ctx),
                  child: Container(
                    height: 43,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: softTint,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: Text(
                      cancelText,
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w700,
                        color: palette.textPrimary,
                      ),
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: GestureDetector(
                  onTap: () => Navigator.pop(ctx, ctrl.text),
                  child: Container(
                    height: 43,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: palette.bar,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: Text(
                      confirmText,
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w700,
                        color: onBarColor(palette),
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
    ),
  );
  ctrl.dispose();
  return result;
}

class AppChoiceItem<T> {
  final T value;
  final String label;
  final String? subtitle;
  final IconData? icon;
  final bool danger;
  final bool selected;

  const AppChoiceItem({
    required this.value,
    required this.label,
    this.subtitle,
    this.icon,
    this.danger = false,
    this.selected = false,
  });
}

/// 统一底部选择面板（替代 SimpleDialog / 原生菜单）
Future<T?> showAppChoiceSheet<T>({
  required BuildContext context,
  required AppPalette palette,
  required String title,
  String? subtitle,
  required List<AppChoiceItem<T>> items,
}) {
  final softTint = Color.alphaBlend(palette.bar.withValues(alpha: 0.07), palette.card);
  return showModalBottomSheet<T>(
    context: context,
    isScrollControlled: true,
    backgroundColor: palette.card,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
    ),
    builder: (ctx) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 0, 16, 14),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            AppSheetHandle(palette: palette),
            Padding(
              padding: const EdgeInsets.fromLTRB(6, 2, 6, 12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 17,
                      fontWeight: FontWeight.w800,
                      color: palette.textPrimary,
                    ),
                  ),
                  if (subtitle != null && subtitle.isNotEmpty) ...[
                    const SizedBox(height: 2),
                    Text(
                      subtitle,
                      style: TextStyle(
                        fontSize: 12.5,
                        color: palette.textMuted,
                      ),
                    ),
                  ],
                ],
              ),
            ),
            ConstrainedBox(
              constraints: BoxConstraints(
                maxHeight: MediaQuery.of(ctx).size.height * 0.56,
              ),
              child: ListView.separated(
                shrinkWrap: true,
                itemCount: items.length,
                separatorBuilder: (_, __) => const SizedBox(height: 8),
                itemBuilder: (_, i) {
                  final item = items[i];
                  final tone = item.danger ? palette.danger : palette.bar;
                  return InkWell(
                    borderRadius: BorderRadius.circular(14),
                    onTap: () => Navigator.pop(ctx, item.value),
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 11),
                      decoration: BoxDecoration(
                        color: item.selected
                            ? tone.withValues(alpha: 0.12)
                            : softTint,
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(
                          color: item.selected
                              ? tone.withValues(alpha: 0.55)
                              : Colors.transparent,
                        ),
                      ),
                      child: Row(
                        children: [
                          if (item.icon != null) ...[
                            Container(
                              width: 34,
                              height: 34,
                              decoration: BoxDecoration(
                                color: tone.withValues(alpha: 0.12),
                                borderRadius: BorderRadius.circular(10),
                              ),
                              alignment: Alignment.center,
                              child: Icon(item.icon, size: 18, color: tone),
                            ),
                            const SizedBox(width: 12),
                          ],
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  item.label,
                                  style: TextStyle(
                                    fontSize: 14.5,
                                    fontWeight: FontWeight.w700,
                                    color: item.danger
                                        ? palette.danger
                                        : palette.textPrimary,
                                  ),
                                ),
                                if (item.subtitle != null &&
                                    item.subtitle!.isNotEmpty) ...[
                                  const SizedBox(height: 2),
                                  Text(
                                    item.subtitle!,
                                    style: TextStyle(
                                      fontSize: 12,
                                      color: palette.textMuted,
                                    ),
                                  ),
                                ],
                              ],
                            ),
                          ),
                          if (item.selected)
                            Icon(Icons.check_rounded, size: 18, color: tone)
                          else if (!item.danger)
                            Icon(Icons.chevron_right_rounded,
                                size: 18, color: palette.textMuted),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ),
          ],
        ),
      ),
    ),
  );
}

/// 小程序样式按钮（.btn.primary / .btn.ghost）
class MiniBtn extends StatelessWidget {
  final String label;
  final VoidCallback? onTap;
  final AppPalette palette;
  final bool primary;
  final bool danger;
  final EdgeInsetsGeometry padding;

  const MiniBtn({
    super.key,
    required this.label,
    required this.onTap,
    required this.palette,
    this.primary = false,
    this.danger = false,
    this.padding = const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
  });

  @override
  Widget build(BuildContext context) {
    final disabled = onTap == null;
    final bg = primary
        ? palette.bar
        : danger
            ? palette.danger.withValues(alpha: 0.10)
            : palette.bg;
    final fg = primary
        ? (palette.isDark && palette.key == 'obsidian'
            ? const Color(0xFF0C0D10)
            : Colors.white)
        : danger
            ? palette.danger
            : palette.textPrimary;

    return GestureDetector(
      onTap: onTap,
      child: Opacity(
        opacity: disabled ? 0.5 : 1.0,
        child: Container(
          padding: padding,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: bg,
            borderRadius: BorderRadius.circular(11),
            border: primary
                ? null
                : Border.all(
                    color: danger
                        ? palette.danger.withValues(alpha: 0.30)
                        : palette.line,
                  ),
          ),
          child: Text(
            label,
            style: TextStyle(
              fontSize: 13.5,
              fontWeight: FontWeight.w600,
              color: fg,
            ),
          ),
        ),
      ),
    );
  }
}

/// 液态玻璃背景模糊封装（低版本自动平滑降级）
class BlurSurface extends StatelessWidget {
  final Widget child;
  final double sigma;
  final BorderRadius borderRadius;

  const BlurSurface({
    super.key,
    required this.child,
    this.sigma = 16,
    this.borderRadius = BorderRadius.zero,
  });

  @override
  Widget build(BuildContext context) {
    return ClipRRect(
      borderRadius: borderRadius,
      child: BackdropFilter(
        filter: ImageFilter.blur(sigmaX: sigma, sigmaY: sigma),
        child: child,
      ),
    );
  }
}


/// 1:1 复刻小程序 pages/index/index.wxss .brand-mark 的矢量 Logo（书页 + 对勾 + 翡翠星光）
class BrandLogoMark extends StatelessWidget {
  final double size;
  const BrandLogoMark({super.key, this.size = 24});

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      size: Size(size, size),
      painter: _BrandLogoPainter(),
    );
  }
}

class _BrandLogoPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final sx = size.width / 32.0;
    final sy = size.height / 32.0;
    canvas.save();
    canvas.scale(sx, sy);

    // 主书本轮廓
    final book = Path()
      ..moveTo(5, 10.5)
      ..cubicTo(7.8, 9.2, 12, 9.4, 16, 12.2)
      ..cubicTo(20, 9.4, 24.2, 9.2, 27, 10.5)
      ..lineTo(27, 22.8)
      ..cubicTo(24.2, 21.6, 20, 21.8, 16, 24.4)
      ..cubicTo(12, 21.8, 7.8, 21.6, 5, 22.8)
      ..close();
    canvas.drawPath(
      book,
      Paint()
        ..color = Colors.white
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.9
        ..strokeJoin = StrokeJoin.round
        ..strokeCap = StrokeCap.round,
    );

    // 外层下页轮廓
    final outer = Path()
      ..moveTo(3.2, 12.8)
      ..lineTo(3.2, 24.6)
      ..cubicTo(6.6, 23.2, 11.4, 23.6, 16, 26.2)
      ..cubicTo(20.6, 23.6, 25.4, 23.2, 28.8, 24.6)
      ..lineTo(28.8, 12.8);
    canvas.drawPath(
      outer,
      Paint()
        ..color = Colors.white.withValues(alpha: 0.62)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.4
        ..strokeJoin = StrokeJoin.round
        ..strokeCap = StrokeCap.round,
    );

    // 内部对勾
    final check = Path()
      ..moveTo(11.6, 16.6)
      ..lineTo(14.8, 19.6)
      ..lineTo(21.4, 13.2);
    canvas.drawPath(
      check,
      Paint()
        ..color = Colors.white
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.4
        ..strokeJoin = StrokeJoin.round
        ..strokeCap = StrokeCap.round,
    );

    // 右上角翡翠星芒 (#10b981)
    final star = Path()
      ..moveTo(26.5, 3.6)
      ..lineTo(27.5, 6.4)
      ..lineTo(30.2, 7.4)
      ..lineTo(27.5, 8.4)
      ..lineTo(26.5, 11.2)
      ..lineTo(25.5, 8.4)
      ..lineTo(22.8, 7.4)
      ..lineTo(25.5, 6.4)
      ..close();
    canvas.drawPath(
      star,
      Paint()
        ..color = const Color(0xFF10B981)
        ..style = PaintingStyle.fill,
    );

    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}


/// 顶部/底部平滑边缘渐隐遮罩（配合悬浮胶囊底栏与滚动列表使用，消除硬裁切感）
class EdgeFadeOverlay extends StatelessWidget {
  final Color bgColor;
  final Widget child;
  final double topHeight;
  final double bottomHeight;

  const EdgeFadeOverlay({
    super.key,
    required this.bgColor,
    required this.child,
    this.topHeight = 20,
    this.bottomHeight = 36,
  });

  @override
  Widget build(BuildContext context) {
    return Stack(
      children: [
        child,
        if (topHeight > 0)
          Positioned(
            left: 0,
            right: 0,
            top: 0,
            height: topHeight,
            child: IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [bgColor, bgColor.withValues(alpha: 0)],
                  ),
                ),
              ),
            ),
          ),
        if (bottomHeight > 0)
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            height: bottomHeight,
            child: IgnorePointer(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.bottomCenter,
                    end: Alignment.topCenter,
                    colors: [bgColor, bgColor.withValues(alpha: 0)],
                  ),
                ),
              ),
            ),
          ),
      ],
    );
  }
}


/// 将原始异常文本清洗为简洁、可读的用户提示（去除 Exception / PlatformException 外壳）
String formatUserError(Object e, {int maxLen = 80}) {
  var msg = e.toString().trim();
  if (msg.startsWith('Exception: ')) {
    msg = msg.substring('Exception: '.length).trim();
  }
  final peMatch = RegExp(r'^PlatformException\([^,]*,\s*([^,]+),').firstMatch(msg);
  if (peMatch != null) {
    msg = (peMatch.group(1) ?? msg).trim();
  }
  msg = msg.replaceAll(RegExp(r'\s+'), ' ');
  if (msg.length > maxLen) {
    msg = '${msg.substring(0, maxLen)}…';
  }
  return msg.isEmpty ? '操作失败，请稍后重试' : msg;
}

/// 统一弹出 SnackBar：先清除旧提示队列，避免连续操作时排队刷屏
void showQuickSnackBar(BuildContext context, String message) {
  final messenger = ScaffoldMessenger.maybeOf(context);
  if (messenger == null) return;
  messenger
    ..clearSnackBars()
    ..showSnackBar(SnackBar(content: Text(message)));
}
