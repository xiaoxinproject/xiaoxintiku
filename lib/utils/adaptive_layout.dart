import 'package:flutter/material.dart';

/// 根据屏幕尺寸与方向自动识别手机 / 平板 / 横屏 / 大屏布局与缩放参数
class AdaptiveLayout {
  final double width;
  final double height;
  final double shortestSide;
  final Orientation orientation;

  const AdaptiveLayout._({
    required this.width,
    required this.height,
    required this.shortestSide,
    required this.orientation,
  });

  factory AdaptiveLayout.of(BuildContext context) {
    final mq = MediaQuery.of(context);
    return AdaptiveLayout._(
      width: mq.size.width,
      height: mq.size.height,
      shortestSide: mq.size.shortestSide,
      orientation: mq.orientation,
    );
  }

  bool get isLandscape => orientation == Orientation.landscape;
  bool get isTablet => shortestSide >= 600;
  bool get isLargeScreen => width >= 840;
  bool get isWideQuiz => width >= 740 && (isLandscape || isTablet);

  /// 内容区最大宽度（避免平板/大屏卡片过度拉伸）
  double get contentMaxWidth {
    if (width >= 1200) return 1120;
    if (isLargeScreen) return 960;
    if (isTablet) return 760;
    return double.infinity;
  }

  /// 刷题页主容器最大宽度
  double get quizMaxWidth {
    if (width >= 1200) return 1080;
    if (isLargeScreen) return 940;
    if (isTablet) return 780;
    return double.infinity;
  }

  /// 选择题选项列数：平板横屏与大屏自动双列展示
  int get optionColumns => isWideQuiz ? 2 : 1;

  /// 页面水平内边距
  double get horizontalPadding {
    if (width >= 1200) return 32;
    if (isLargeScreen) return 26;
    if (isTablet) return 22;
    return 16;
  }

  /// 大屏/平板横屏的温和 UI 缩放系数（避免字体过小或过大溢出）
  double get uiScale {
    if (width >= 1200) return 1.12;
    if (width >= 900) return 1.08;
    if (isTablet && isLandscape) return 1.06;
    if (isTablet) return 1.04;
    return 1.0;
  }
}

/// 便捷居中限宽容器，用于平板横屏与大屏界面自适应
class AdaptiveCenter extends StatelessWidget {
  final Widget child;
  final double? maxWidth;
  final EdgeInsetsGeometry? padding;

  const AdaptiveCenter({
    super.key,
    required this.child,
    this.maxWidth,
    this.padding,
  });

  @override
  Widget build(BuildContext context) {
    final layout = AdaptiveLayout.of(context);
    final limit = maxWidth ?? layout.contentMaxWidth;
    final content = padding != null
        ? Padding(padding: padding!, child: child)
        : child;
    if (!limit.isFinite) return content;
    return Align(
      alignment: Alignment.topCenter,
      child: ConstrainedBox(
        constraints: BoxConstraints(maxWidth: limit),
        child: content,
      ),
    );
  }
}
