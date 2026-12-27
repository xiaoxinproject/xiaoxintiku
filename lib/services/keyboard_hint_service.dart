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
    this.fontSize = 10.5,
    this.margin,
  });

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<bool>(
      valueListenable: KeyboardHintService.instance.active,
      builder: (context, isActive, _) {
        if (!isActive) return const SizedBox.shrink();
        final fg = onPrimary
            ? Colors.white.withValues(alpha: 0.88)
            : (palette?.textMuted ?? const Color(0xFF6B7280))
                .withValues(alpha: 0.78);
        final border = onPrimary
            ? Colors.white.withValues(alpha: 0.36)
            : (palette?.line ?? const Color(0xFFD1D5DB))
                .withValues(alpha: 0.85);
        final bg = onPrimary
            ? Colors.white.withValues(alpha: 0.14)
            : (palette?.isDark == true
                ? Colors.white.withValues(alpha: 0.06)
                : Colors.black.withValues(alpha: 0.03));
        return Container(
          margin: margin,
          constraints: const BoxConstraints(minWidth: 18, minHeight: 16),
          padding: const EdgeInsets.symmetric(horizontal: 4.5, vertical: 1),
          decoration: BoxDecoration(
            color: bg,
            borderRadius: BorderRadius.circular(5),
            border: Border.all(color: border, width: 0.9),
          ),
          child: Text(
            label,
            textAlign: TextAlign.center,
            style: TextStyle(
              fontSize: fontSize,
              height: 1.05,
              fontWeight: FontWeight.w600,
              color: fg,
              letterSpacing: 0.1,
            ),
          ),
        );
      },
    );
  }
}
