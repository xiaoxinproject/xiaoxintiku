import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// 安卓桌面学习进度小组件 + 「微复习」可交互小组件/通知栏卡片同步服务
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
    } catch (e) {
      debugPrint('[home_widget_service] sync skipped: $e');
    }
  }

  /// 同步「微复习」单选题队列（FSRS 错题/到期题优先）
  static Future<void> syncMicroReview(List<Map<String, dynamic>> items) async {
    try {
      await _channel.invokeMethod('syncMicroReview', {
        'queueJson': jsonEncode(items),
      });
    } catch (e) {
      debugPrint('[home_widget_service] syncMicroReview skipped: $e');
    }
  }

  /// 拉取并清空用户在桌面小组件 / 通知栏卡片上完成的待同步作答
  static Future<List<Map<String, dynamic>>> drainPendingAnswers() async {
    try {
      final raw = await _channel.invokeMethod<String>('drainPendingAnswers');
      if (raw == null || raw.isEmpty || raw == '[]') return const [];
      final decoded = jsonDecode(raw) as List<dynamic>;
      return decoded
          .whereType<Map>()
          .map((e) => Map<String, dynamic>.from(e))
          .toList();
    } catch (e) {
      debugPrint('[home_widget_service] drainPendingAnswers skipped: $e');
      return const [];
    }
  }

  /// 立即弹出一条可直接在通知栏作答 A/B/C/D 的微复习卡片
  static Future<bool> showMicroReviewNotification() async {
    try {
      final ok = await _channel.invokeMethod<bool>('showMicroReviewNotification');
      return ok == true;
    } catch (e) {
      debugPrint('[home_widget_service] showMicroReviewNotification skipped: $e');
      return false;
    }
  }
}
