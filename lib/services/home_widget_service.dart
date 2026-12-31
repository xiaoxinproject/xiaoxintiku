import 'package:flutter/services.dart';

/// 安卓桌面学习进度小组件同步服务（零外部依赖，通过 MethodChannel 更新原生 AppWidget）。
class HomeWidgetService {
  static const MethodChannel _channel =
      MethodChannel('com.xiaoxintiku.flutter/home_widget');

  static Future<void> sync({
    required int todayCount,
    required int dailyGoal,
    required int wrongCount,
    required int bankCount,
  }) async {
    try {
      await _channel.invokeMethod('updateWidget', {
        'todayCount': todayCount,
        'dailyGoal': dailyGoal < 1 ? 30 : dailyGoal,
        'wrongCount': wrongCount,
        'bankCount': bankCount,
      });
    } catch (_) {
      // 非安卓平台或测试环境无原生 Channel 时静默跳过
    }
  }
}
