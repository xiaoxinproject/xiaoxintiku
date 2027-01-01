import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../theme/app_theme.dart';

/// 全局外接键盘检测与键位提示服务
/// 仅在检测到物理/蓝牙外接键盘按键事件后激活，未连接外接键盘时保持隐藏。
class KeyboardHintService {
  KeyboardHintService._();
  static final KeyboardHintService instance = KeyboardHintService._();

  final ValueNotifier<bool> active = ValueNotifier<bool>(false);
  bool _attached = false;

  bool get isActive => active.value;

  void attach() {
    if (_attached) return;
    _attached = true;
    HardwareKeyboard.instance.addHandler(_onGlobalKey);
  }

  void detach() {
    if (!_attached) return;
    _attached = false;
    HardwareKeyboard.instance.removeHandler(_onGlobalKey);
  }

  bool _onGlobalKey(KeyEvent event) {
    if (event is KeyDownEvent) {
      // 忽略系统音量/电源等纯设备键，常见外接键盘输入立即激活键位提示
      final k = event.logicalKey;
      final isSystemOnly = k == LogicalKeyboardKey.audioVolumeUp ||
          k == LogicalKeyboardKey.audioVolumeDown ||
          k == LogicalKeyboardKey.audioVolumeMute ||
          k == LogicalKeyboardKey.goBack ||
          k == LogicalKeyboardKey.power;
      if (!isSystemOnly && !active.value) {
        active.value = true;
      }
    }
    // 始终返回 false，不拦截正常的事件分发
    return false;
  }

  /// 手动通知（例如在硬件键盘监听器中直接触发）
  void markUsed() {
    if (!active.value) {
      active.value = true;
    }
  }

  void hide() {
    if (active.value) {
      active.value = false;
    }
  }
}

/// 仿 8404.jpg 设计的浅色圆角键帽提示图标
/// 仅在检测到外接键盘使用时渲染；未连接外接键盘时返回 SizedBox.shrink()。
class KeyHintBadge extends StatelessWidget {
  final String label;
  final AppPalette? palette;
  final bool onPrimary;
  final double fontSize;
  final EdgeInsetsGeometry? margin;

  const KeyHintBadge({
    super.key,
    required this.label,
    this.palette,
    this.onPrimary = false,
    this.fontSize = 11.0,
    this.margin,
  });

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<bool>(
      valueListenable: KeyboardHintService.instance.active,
      builder: (context, isActive, _) {
        if (!isActive) return const SizedBox.shrink();
        final isSingle = label.length == 1;
        final resolvedSize = fontSize < 11.0 ? 11.0 : fontSize;
        final fg = onPrimary
            ? Colors.white.withValues(alpha: 0.86)
            : (palette?.textMuted ?? const Color(0xFF6B7280))
                .withValues(alpha: 0.68);
        final border = onPrimary
            ? Colors.white.withValues(alpha: 0.34)
            : (palette?.textMuted ?? const Color(0xFF9CA3AF))
                .withValues(alpha: palette?.isDark == true ? 0.34 : 0.32);
        final bg = onPrimary
            ? Colors.white.withValues(alpha: 0.10)
            : (palette?.isDark == true
                ? Colors.white.withValues(alpha: 0.04)
                : Colors.black.withValues(alpha: 0.018));
        return Container(
          margin: margin,
          alignment: Alignment.center,
          constraints: BoxConstraints(
            minWidth: isSingle ? 20 : 28,
            minHeight: 20,
          ),
          padding: EdgeInsets.symmetric(
            horizontal: isSingle ? 4 : 6.5,
            vertical: 1.5,
          ),
          decoration: BoxDecoration(
            color: bg,
            borderRadius: BorderRadius.circular(6),
            border: Border.all(color: border, width: 0.9),
          ),
          child: Text(
            label,
            textAlign: TextAlign.center,
            style: TextStyle(
              fontSize: resolvedSize,
              height: 1.05,
              fontWeight: FontWeight.w500,
              color: fg,
              letterSpacing: isSingle ? 0 : 0.15,
              fontFeatures: const [FontFeature.tabularFigures()],
            ),
          ),
        );
      },
    );
  }
}
