import 'dart:convert';
import 'dart:typed_data';
import 'package:http/http.dart' as http;
import 'package:workmanager/workmanager.dart';
import '../models/models.dart';
import 'xxt_archive.dart';

/// WebDAV 云同步服务（兼容坚果云等）：
/// - 自动 MKCOL 创建子目录
/// - 统一使用 `.xxt` v2 容器备份
/// - 恢复时自动兼容旧版 `xiaoxin_quiz_backup.json`
/// - WorkManager 后台定期自动同步调度（仅联网时执行，指数退避重试）
class WebDavService {
  static const String v2RemoteFile = 'xiaoxin_backup_v2.xxt';
  static const String legacyRemoteFile = 'xiaoxin_quiz_backup.json';
  static const String syncTaskName = 'xxtk_webdav_periodic_sync';

  static Map<String, String> _authHeaders(WebDavConfig cfg) {
    final token = base64Encode(utf8.encode('${cfg.username}:${cfg.password}'));
    return {'Authorization': 'Basic $token'};
  }

  static String _normalizeDirUrl(WebDavConfig cfg) {
    var base = cfg.serverUrl.trim();
    if (!base.endsWith('/')) base += '/';
    final dir = cfg.remoteDir.trim().replaceAll(RegExp(r'^/+|/+$'), '');
    return dir.isEmpty ? base : '$base$dir/';
  }

  /// 确保远端目录存在（MKCOL）
  static Future<void> ensureRemoteDir(WebDavConfig cfg) async {
    final dirUrl = _normalizeDirUrl(cfg);
    final req = http.Request('MKCOL', Uri.parse(dirUrl));
    req.headers.addAll(_authHeaders(cfg));
    final resp = await http.Client().send(req).timeout(const Duration(seconds: 20));
    // 201 Created 或 405 Method Not Allowed（已存在）均视为正常
    if (resp.statusCode != 201 && resp.statusCode != 405 && resp.statusCode != 200) {
      throw Exception('WebDAV 创建目录失败 (${resp.statusCode})');
    }
  }

  /// 上传 `.xxt` v2 云备份
  static Future<void> uploadBackup(WebDavConfig cfg, Uint8List xxtBytes) async {
    if (!cfg.isConfigured) {
      throw Exception('请先填写完整的 WebDAV 地址、账号与应用密码');
    }
    await ensureRemoteDir(cfg);
    final fileUrl = '${_normalizeDirUrl(cfg)}$v2RemoteFile';
    final resp = await http
        .put(
          Uri.parse(fileUrl),
          headers: {
            ..._authHeaders(cfg),
            'Content-Type': 'application/octet-stream',
          },
          body: xxtBytes,
        )
        .timeout(const Duration(seconds: 60));

    if (resp.statusCode < 200 || resp.statusCode >= 300) {
      throw Exception('WebDAV 上传失败 (${resp.statusCode})');
    }
  }

  /// 下载并解析云备份（优先 .xxt v2，找不到时自动回退旧版 xiaoxin_quiz_backup.json）
  static Future<XxtImportResult> downloadBackup(WebDavConfig cfg) async {
    if (!cfg.isConfigured) {
      throw Exception('请先填写完整的 WebDAV 地址、账号与应用密码');
    }
    final dirUrl = _normalizeDirUrl(cfg);

    // 1. 优先尝试 .xxt v2
    final v2Resp = await http
        .get(Uri.parse('$dirUrl$v2RemoteFile'), headers: _authHeaders(cfg))
        .timeout(const Duration(seconds: 60));
    if (v2Resp.statusCode == 200) {
      return XxtArchiveService.importBytes(v2Resp.bodyBytes);
    }

    // 2. 自动回退旧版 JSON
    if (v2Resp.statusCode == 404) {
      final legacyResp = await http
          .get(Uri.parse('$dirUrl$legacyRemoteFile'), headers: _authHeaders(cfg))
          .timeout(const Duration(seconds: 60));
      if (legacyResp.statusCode == 200) {
        return XxtArchiveService.importBytes(legacyResp.bodyBytes);
      }
      throw Exception('云端未找到备份文件（$v2RemoteFile 或 $legacyRemoteFile）');
    }

    throw Exception('WebDAV 下载失败 (${v2Resp.statusCode})');
  }

  /// 配置 Android WorkManager 定期后台同步
  static Future<void> scheduleAutoSync(WebDavConfig cfg) async {
    if (!cfg.autoSync || !cfg.isConfigured) {
      await Workmanager().cancelByUniqueName(syncTaskName);
      return;
    }
    await Workmanager().registerPeriodicTask(
      syncTaskName,
      syncTaskName,
      frequency: Duration(hours: cfg.intervalHours.clamp(1, 24)),
      existingWorkPolicy: ExistingPeriodicWorkPolicy.update,
      constraints: Constraints(networkType: NetworkType.connected),
      backoffPolicy: BackoffPolicy.exponential,
      backoffPolicyDelay: const Duration(minutes: 15),
    );
  }
}
