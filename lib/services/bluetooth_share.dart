import 'dart:io';
import 'dart:typed_data';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';
import '../models/models.dart';
import 'xxt_archive.dart';

/// 题库分享服务（支持系统文件分享与蓝牙传输唤起）
class BluetoothShareService {
  static Future<void> shareBankAsXxt(QuestionBank bank) async {
    final bytes = XxtArchiveService.exportSingleBank(bank);
    final safeName = bank.title.replaceAll(RegExp(r'[\\/:*?"<>|]'), '_');
    await shareBytes(bytes, '$safeName.xxt', text: '小新题库分享：${bank.title}');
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
