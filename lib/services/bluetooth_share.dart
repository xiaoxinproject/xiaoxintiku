import 'dart:io';
import 'dart:typed_data';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';
import '../models/models.dart';
import 'xxt_archive.dart';

/// 题库分享服务（支持单题库与多题库合并打包导出 `.xxt` v2 并调起系统分享）
class BluetoothShareService {
  static Future<void> shareBankAsXxt(QuestionBank bank) async {
    final bytes = XxtArchiveService.exportSingleBank(bank);
    final safeName = bank.title.replaceAll(RegExp(r'[\\/:*?"<>|]'), '_');
    await shareBytes(bytes, '$safeName.xxt', text: '小新题库分享：${bank.title}');
  }

  /// 将多个选中题库合并打包为一个 `.xxt` v2 容器并调起系统分享
  static Future<void> shareBanksAsXxt(List<QuestionBank> banks) async {
    if (banks.isEmpty) return;
    if (banks.length == 1) {
      await shareBankAsXxt(banks.first);
      return;
    }
    final bytes = XxtArchiveService.exportBackupV2(
      banks: banks,
      bankSets: const [],
      wrongItems: const {},
      records: const [],
    );
    final safeFirst = banks.first.title.replaceAll(RegExp(r'[\\/:*?"<>|]'), '_');
    final filename = '${safeFirst}_等${banks.length}个题库.xxt';
    await shareBytes(
      bytes,
      filename,
      text: '小新题库打包分享：共 ${banks.length} 个题库',
    );
  }

  static Future<void> shareBytes(
    Uint8List bytes,
    String filename, {
    String? text,
  }) async {
    final tmp = await getTemporaryDirectory();
    final file = File(p.join(tmp.path, filename));
    await file.writeAsBytes(bytes, flush: true);
    await Share.shareXFiles(
      [XFile(file.path)],
      text: text,
      subject: filename,
    );
  }
}
