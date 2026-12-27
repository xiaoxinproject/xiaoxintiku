import 'dart:convert';
import 'dart:typed_data';
import 'package:archive/archive.dart';
import '../models/models.dart';
import 'xxt_archive.dart';

/// 口令码导入/导出（对应小程序 utils/sharecode.js）
/// 格式：单题库 `XXT2:<base64url(gzip(json))>`，多题库 `xxtk-bundle` JSON
class ShareCodeService {
  static const String prefix = 'XXT2:';

  static String encodeBank(QuestionBank bank) {
    final jsonBytes = utf8.encode(jsonEncode(bank.toJson()));
    final gz = GZipEncoder().encode(jsonBytes) ?? jsonBytes;
    final b64 = base64UrlEncode(gz).replaceAll('=', '');
    return '$prefix$b64';
  }

  /// 多题库打包为单条可 BLE 分片传输的字符串（单题库走 XXT2:，多题库走 xxtk-bundle JSON）
  static String encodeBanks(List<QuestionBank> banks) {
    if (banks.length == 1) {
      return encodeBank(banks.first);
    }
    return jsonEncode({
      'type': 'xxtk-bundle',
      'version': 2,
      'banks': banks.map((b) => b.toJson()).toList(),
    });
  }

  static List<QuestionBank> decodeBanks(String raw) {
    final s = raw.trim();
    if (s.isEmpty) {
      throw const FormatException('口令码为空');
    }
    final compact = s.replaceAll(RegExp(r'\s+'), '');
    if (compact.startsWith(prefix)) {
      var body = compact.substring(prefix.length);
      while (body.length % 4 != 0) {
        body += '=';
      }
      final gz = base64Url.decode(body);
      final jsonBytes = GZipDecoder().decodeBytes(gz);
      final obj = jsonDecode(utf8.decode(jsonBytes)) as Map<String, dynamic>;
      return [QuestionBank.fromJson(obj)];
    }
    // 兼容直接粘贴 .xxt v1 / xxtk-bundle JSON
    final res = XxtArchiveService.importBytes(Uint8List.fromList(utf8.encode(s)));
    if (res.banks.isEmpty) {
      throw const FormatException('口令码中未包含有效题库');
    }
    return res.banks;
  }

  static QuestionBank decodeBank(String raw) => decodeBanks(raw).first;
}
