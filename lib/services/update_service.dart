import 'dart:convert';
import 'package:http/http.dart' as http;

const String kGithubRepoUrl = 'https://github.com/xiaoxinproject/xiaoxintiku';
const String kGithubApiLatestUrl =
    'https://api.github.com/repos/xiaoxinproject/xiaoxintiku/releases/latest';
const String kCurrentAppVersion = '3.0.3';

class UpdateMirror {
  final String key;
  final String label;
  final String prefix; // e.g. 'https://ghfast.top/'
  const UpdateMirror(this.key, this.label, this.prefix);

  static const List<UpdateMirror> presets = [
    UpdateMirror('direct', 'GitHub 直连', ''),
    UpdateMirror('ghfast', '国内镜像 1 (ghfast)', 'https://ghfast.top/'),
    UpdateMirror('ghproxy', '国内镜像 2 (ghproxy)', 'https://ghproxy.net/'),
    UpdateMirror('gh_proxy', '国内镜像 3 (gh-proxy)', 'https://gh-proxy.com/'),
  ];

  static UpdateMirror byKey(String key) {
    return presets.firstWhere((m) => m.key == key, orElse: () => presets.first);
  }
}

class UpdateCheckResult {
  final bool hasUpdate;
  final String currentVersion;
  final String latestVersion;
  final String releaseNotes;
  final String htmlUrl;
  final String downloadUrl;
  final String mirrorLabel;

  const UpdateCheckResult({
    required this.hasUpdate,
    required this.currentVersion,
    required this.latestVersion,
    required this.releaseNotes,
    required this.htmlUrl,
    required this.downloadUrl,
    required this.mirrorLabel,
  });
}

class UpdateService {
  static String applyMirror(String rawUrl, String mirrorPrefix) {
    final trimmed = mirrorPrefix.trim();
    if (trimmed.isEmpty) return rawUrl;
    final normalized = trimmed.endsWith('/') ? trimmed : '$trimmed/';
    return '$normalized$rawUrl';
  }

  static Future<UpdateCheckResult> checkLatest({
    required String mirrorPrefix,
    required String mirrorLabel,
  }) async {
    final apiUrl = mirrorPrefix.trim().isEmpty
        ? kGithubApiLatestUrl
        : applyMirror(kGithubApiLatestUrl, mirrorPrefix);

    final resp = await http
        .get(
          Uri.parse(apiUrl),
          headers: const {
            'Accept': 'application/vnd.github+json',
            'User-Agent': 'Xiaoxintiku-Flutter/$kCurrentAppVersion',
          },
        )
        .timeout(const Duration(seconds: 12));

    if (resp.statusCode == 404) {
      throw Exception('仓库暂无已发布的 Release 版本');
    }
    if (resp.statusCode < 200 || resp.statusCode >= 300) {
      throw Exception('检测失败（HTTP ${resp.statusCode}），可尝试切换国内镜像');
    }

    final data = jsonDecode(resp.body) as Map<String, dynamic>;
    final rawTag = (data['tag_name'] ?? '').toString().trim();
    final latestVer = rawTag.replaceFirst(RegExp(r'^[vV]'), '');
    final notes = (data['body'] ?? '').toString().trim();
    final htmlUrl = (data['html_url'] ?? '$kGithubRepoUrl/releases').toString();

    String apkUrl = '';
    if (data['assets'] is List) {
      for (final item in data['assets'] as List) {
        if (item is Map && item['browser_download_url'] != null) {
          final u = item['browser_download_url'].toString();
          if (u.toLowerCase().endsWith('.apk')) {
            apkUrl = u;
            break;
          }
          if (apkUrl.isEmpty) apkUrl = u;
        }
      }
    }
    final targetDownload = applyMirror(
      apkUrl.isEmpty ? htmlUrl : apkUrl,
      mirrorPrefix,
    );

    return UpdateCheckResult(
      hasUpdate: compareVersions(latestVer, kCurrentAppVersion) > 0,
      currentVersion: kCurrentAppVersion,
      latestVersion: latestVer.isEmpty ? rawTag : latestVer,
      releaseNotes: notes.isEmpty ? '暂无详细更新说明' : notes,
      htmlUrl: htmlUrl,
      downloadUrl: targetDownload,
      mirrorLabel: mirrorLabel,
    );
  }

  /// 返回 > 0 表示 a > b，0 表示相等，< 0 表示 a < b
  static int compareVersions(String a, String b) {
    List<int> parse(String v) => v
        .split(RegExp(r'[-+]'))
        .first
        .split('.')
        .map((s) => int.tryParse(s.trim()) ?? 0)
        .toList();
    final pa = parse(a);
    final pb = parse(b);
    final len = pa.length > pb.length ? pa.length : pb.length;
    for (int i = 0; i < len; i++) {
      final va = i < pa.length ? pa[i] : 0;
      final vb = i < pb.length ? pb[i] : 0;
      if (va != vb) return va.compareTo(vb);
    }
    return 0;
  }
}
