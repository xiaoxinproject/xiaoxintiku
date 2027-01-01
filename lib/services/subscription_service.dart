import 'dart:convert';
import 'dart:typed_data';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';
import 'xxt_archive.dart';

/// 题库增量订阅条目
class BankSubscription {
  final String id;
  final String name;
  final String url;
  final String targetSetId;
  final int lastCheckedAt;
  final int lastUpdatedAt;
  final String lastDigest;
  final int lastQuestionCount;
  final String lastError;

  const BankSubscription({
    required this.id,
    required this.name,
    required this.url,
    this.targetSetId = '',
    this.lastCheckedAt = 0,
    this.lastUpdatedAt = 0,
    this.lastDigest = '',
    this.lastQuestionCount = 0,
    this.lastError = '',
  });

  BankSubscription copyWith({
    String? id,
    String? name,
    String? url,
    String? targetSetId,
    int? lastCheckedAt,
    int? lastUpdatedAt,
    String? lastDigest,
    int? lastQuestionCount,
    String? lastError,
  }) {
    return BankSubscription(
      id: id ?? this.id,
      name: name ?? this.name,
      url: url ?? this.url,
      targetSetId: targetSetId ?? this.targetSetId,
      lastCheckedAt: lastCheckedAt ?? this.lastCheckedAt,
      lastUpdatedAt: lastUpdatedAt ?? this.lastUpdatedAt,
      lastDigest: lastDigest ?? this.lastDigest,
      lastQuestionCount: lastQuestionCount ?? this.lastQuestionCount,
      lastError: lastError ?? this.lastError,
    );
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'url': url,
        'targetSetId': targetSetId,
        'lastCheckedAt': lastCheckedAt,
        'lastUpdatedAt': lastUpdatedAt,
        'lastDigest': lastDigest,
        'lastQuestionCount': lastQuestionCount,
        'lastError': lastError,
      };

  factory BankSubscription.fromJson(Map<String, dynamic> json) {
    return BankSubscription(
      id: (json['id'] as String?) ?? '',
      name: (json['name'] as String?) ?? '未命名订阅',
      url: (json['url'] as String?) ?? '',
      targetSetId: (json['targetSetId'] as String?) ?? '',
      lastCheckedAt: (json['lastCheckedAt'] as num?)?.toInt() ?? 0,
      lastUpdatedAt: (json['lastUpdatedAt'] as num?)?.toInt() ?? 0,
      lastDigest: (json['lastDigest'] as String?) ?? '',
      lastQuestionCount: (json['lastQuestionCount'] as num?)?.toInt() ?? 0,
      lastError: (json['lastError'] as String?) ?? '',
    );
  }
}

class SubscriptionFetchResult {
  final Uint8List bytes;
  final String digest;
  final bool unchanged;
  final int bankCount;
  final int questionCount;

  const SubscriptionFetchResult({
    required this.bytes,
    required this.digest,
    required this.unchanged,
    required this.bankCount,
    required this.questionCount,
  });
}

/// 题库订阅与增量更新服务（支持任意直链 `.xxt` / `.json`，基于 SHA-256 去重）
class SubscriptionService {
  static const String _prefsKey = 'xxt_bank_subscriptions_v1';

  static Future<List<BankSubscription>> loadAll() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_prefsKey);
    if (raw == null || raw.isEmpty) return [];
    try {
      final list = jsonDecode(raw) as List<dynamic>;
      return list
          .whereType<Map<String, dynamic>>()
          .map(BankSubscription.fromJson)
          .where((s) => s.id.isNotEmpty && s.url.isNotEmpty)
          .toList();
    } catch (_) {
      return [];
    }
  }

  static Future<void> saveAll(List<BankSubscription> items) async {
    final prefs = await SharedPreferences.getInstance();
    final raw = jsonEncode(items.map((e) => e.toJson()).toList());
    await prefs.setString(_prefsKey, raw);
  }

  static String? normalizeUrl(String input) {
    final trimmed = input.trim();
    if (trimmed.isEmpty) return null;
    final uri = Uri.tryParse(trimmed);
    if (uri == null || !uri.hasScheme || !uri.hasAuthority) return null;
    if (uri.scheme != 'http' && uri.scheme != 'https') return null;
    return uri.toString();
  }

  static Future<SubscriptionFetchResult> fetch(BankSubscription sub) async {
    final uri = Uri.parse(sub.url.trim());
    final resp = await http.get(
      uri,
      headers: const {'User-Agent': 'XiaoxintikuApp/3.0.1'},
    ).timeout(const Duration(seconds: 20));
    if (resp.statusCode < 200 || resp.statusCode >= 300) {
      throw Exception('下载失败（HTTP ${resp.statusCode}）');
    }
    final bytes = resp.bodyBytes;
    if (bytes.isEmpty) {
      throw Exception('订阅链接返回了空内容');
    }
    final digest = XxtArchiveService.sha256Hex(bytes);
    if (sub.lastDigest.isNotEmpty && sub.lastDigest == digest) {
      return SubscriptionFetchResult(
        bytes: bytes,
        digest: digest,
        unchanged: true,
        bankCount: 0,
        questionCount: sub.lastQuestionCount,
      );
    }
    final parsed = XxtArchiveService.importBytes(bytes);
    final totalQuestions =
        parsed.banks.fold<int>(0, (sum, b) => sum + b.questions.length);
    return SubscriptionFetchResult(
      bytes: bytes,
      digest: digest,
      unchanged: false,
      bankCount: parsed.banks.length,
      questionCount: totalQuestions,
    );
  }
}
