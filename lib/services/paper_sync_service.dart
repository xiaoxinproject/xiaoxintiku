import 'dart:convert';
import '../models/models.dart';

/// 纸质试卷与 App 题号反向联动服务
class PaperSyncService {
  /// 为导出试卷生成紧凑映射码（#1..#N -> questionId）
  static String encodePaperMap(QuestionBank bank) {
    final payload = {
      'b': bank.id,
      'q': bank.questions.map((e) => e.id).toList(),
    };
    return 'XXTPAPER:${base64UrlEncode(utf8.encode(jsonEncode(payload)))}';
  }

  /// 解析用户输入的错题题号表达，支持 "2, 5, 11-13"、"2、5、11～13"
  static List<int> parseWrongNumbers(String input, {required int maxNumber}) {
    final normalized = input
        .replaceAll('，', ',')
        .replaceAll('、', ',')
        .replaceAll('；', ',')
        .replaceAll(';', ',')
        .replaceAll('～', '-')
        .replaceAll('~', '-')
        .replaceAll('—', '-');
    final result = <int>{};
    for (final token in normalized.split(RegExp(r'[,\s]+'))) {
      final t = token.trim();
      if (t.isEmpty) continue;
      if (t.contains('-')) {
        final parts = t.split('-');
        if (parts.length == 2) {
          final a = int.tryParse(parts[0].trim());
          final b = int.tryParse(parts[1].trim());
          if (a != null && b != null) {
            final start = a < b ? a : b;
            final end = a < b ? b : a;
            for (var i = start; i <= end; i++) {
              if (i >= 1 && i <= maxNumber) result.add(i);
            }
          }
        }
      } else {
        final n = int.tryParse(t);
        if (n != null && n >= 1 && n <= maxNumber) {
          result.add(n);
        }
      }
    }
    return result.toList()..sort();
  }
}
