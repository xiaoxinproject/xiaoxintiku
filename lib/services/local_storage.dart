import 'dart:convert';
import 'dart:io';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/models.dart';

/// 本地大容量 JSON 文件存储（对应小程序 USER_DATA_PATH 200MB 方案）
/// + SharedPreferences 存放设置与 API Key（不上传服务器）
class LocalStorageService {
  static const _kSettingsKey = 'xxtk_settings_v2';
  static const _kProvidersKey = 'xxtk_llm_providers_v2';
  static const _kUsageKey = 'xxtk_usage_logs_v2';
  static const _kActiveCheckInsKey = 'xxtk_daily_counts_v2';

  Future<Directory> getDataDir() async {
    final base = await getApplicationDocumentsDirectory();
    final dir = Directory(p.join(base.path, 'xxtk_data'));
    if (!await dir.exists()) {
      await dir.create(recursive: true);
    }
    return dir;
  }

  Future<Directory> getImagesDir() async {
    final dir = await getDataDir();
    final imgDir = Directory(p.join(dir.path, 'images'));
    if (!await imgDir.exists()) {
      await imgDir.create(recursive: true);
    }
    return imgDir;
  }

  Future<File> _jsonFile(String name) async {
    final dir = await getDataDir();
    return File(p.join(dir.path, name));
  }

  Future<List<QuestionBank>> loadBanks() async {
    try {
      final f = await _jsonFile('banks.json');
      if (!await f.exists()) return [];
      final raw = jsonDecode(await f.readAsString());
      if (raw is! List) return [];
      return raw
          .whereType<Map>()
          .map((e) => QuestionBank.fromJson(Map<String, dynamic>.from(e)))
          .toList();
    } catch (_) {
      return [];
    }
  }

  Future<void> saveBanks(List<QuestionBank> banks) async {
    final f = await _jsonFile('banks.json');
    await f.writeAsString(jsonEncode(banks.map((b) => b.toJson()).toList()));
  }

  Future<List<BankSet>> loadBankSets() async {
    try {
      final f = await _jsonFile('bank_sets.json');
      if (!await f.exists()) return [];
      final raw = jsonDecode(await f.readAsString());
      if (raw is! List) return [];
      return raw
          .whereType<Map>()
          .map((e) => BankSet.fromJson(Map<String, dynamic>.from(e)))
          .toList();
    } catch (_) {
      return [];
    }
  }

  Future<void> saveBankSets(List<BankSet> sets) async {
    final f = await _jsonFile('bank_sets.json');
    await f.writeAsString(jsonEncode(sets.map((s) => s.toJson()).toList()));
  }

  Future<Map<String, WrongItem>> loadWrongItems() async {
    try {
      final f = await _jsonFile('wrong_items.json');
      if (!await f.exists()) return {};
      final raw = jsonDecode(await f.readAsString());
      if (raw is! Map) return {};
      final out = <String, WrongItem>{};
      raw.forEach((k, v) {
        if (v is Map) {
          out[k.toString()] = WrongItem.fromJson(Map<String, dynamic>.from(v));
        }
      });
      return out;
    } catch (_) {
      return {};
    }
  }

  Future<void> saveWrongItems(Map<String, WrongItem> items) async {
    final f = await _jsonFile('wrong_items.json');
    final map = <String, dynamic>{};
    items.forEach((k, v) => map[k] = v.toJson());
    await f.writeAsString(jsonEncode(map));
  }

  Future<List<PracticeRecord>> loadRecords() async {
    try {
      final f = await _jsonFile('records.json');
      if (!await f.exists()) return [];
      final raw = jsonDecode(await f.readAsString());
      if (raw is! List) return [];
      return raw
          .whereType<Map>()
          .map((e) => PracticeRecord.fromJson(Map<String, dynamic>.from(e)))
          .toList();
    } catch (_) {
      return [];
    }
  }

  Future<void> saveRecords(List<PracticeRecord> records) async {
    final f = await _jsonFile('records.json');
    await f.writeAsString(jsonEncode(records.map((r) => r.toJson()).toList()));
  }

  Future<AppSettings> loadSettings() async {
    final sp = await SharedPreferences.getInstance();
    final str = sp.getString(_kSettingsKey);
    if (str == null || str.isEmpty) return const AppSettings();
    try {
      return AppSettings.fromJson(jsonDecode(str) as Map<String, dynamic>);
    } catch (_) {
      return const AppSettings();
    }
  }

  Future<void> saveSettings(AppSettings settings) async {
    final sp = await SharedPreferences.getInstance();
    await sp.setString(_kSettingsKey, jsonEncode(settings.toJson()));
  }

  Future<List<LlmProvider>> loadProviders() async {
    final sp = await SharedPreferences.getInstance();
    final str = sp.getString(_kProvidersKey);
    if (str == null || str.isEmpty) return LlmProvider.defaultTemplates();
    try {
      final raw = jsonDecode(str);
      if (raw is! List) return LlmProvider.defaultTemplates();
      return raw
          .whereType<Map>()
          .map((e) => LlmProvider.fromJson(Map<String, dynamic>.from(e)))
          .toList();
    } catch (_) {
      return LlmProvider.defaultTemplates();
    }
  }

  Future<void> saveProviders(List<LlmProvider> providers) async {
    final sp = await SharedPreferences.getInstance();
    await sp.setString(
      _kProvidersKey,
      jsonEncode(providers.map((e) => e.toJson()).toList()),
    );
  }

  Future<List<UsageLog>> loadUsageLogs() async {
    final sp = await SharedPreferences.getInstance();
    final str = sp.getString(_kUsageKey);
    if (str == null || str.isEmpty) return [];
    try {
      final raw = jsonDecode(str);
      if (raw is! List) return [];
      return raw
          .whereType<Map>()
          .map((e) => UsageLog.fromJson(Map<String, dynamic>.from(e)))
          .toList();
    } catch (_) {
      return [];
    }
  }

  Future<void> saveUsageLogs(List<UsageLog> logs) async {
    final sp = await SharedPreferences.getInstance();
    // 最多保留最近 1000 条
    final trimmed = logs.length > 1000 ? logs.sublist(logs.length - 1000) : logs;
    await sp.setString(
      _kUsageKey,
      jsonEncode(trimmed.map((e) => e.toJson()).toList()),
    );
  }

  Future<Map<String, int>> loadDailyCounts() async {
    final sp = await SharedPreferences.getInstance();
    final str = sp.getString(_kActiveCheckInsKey);
    if (str == null || str.isEmpty) return {};
    try {
      final raw = jsonDecode(str) as Map;
      return raw.map((k, v) => MapEntry(k.toString(), (v as num).toInt()));
    } catch (_) {
      return {};
    }
  }

  Future<void> saveDailyCounts(Map<String, int> counts) async {
    final sp = await SharedPreferences.getInstance();
    await sp.setString(_kActiveCheckInsKey, jsonEncode(counts));
  }

  /// 计算本地存储占用（字节）
  Future<int> computeStorageBytes() async {
    final dir = await getDataDir();
    int total = 0;
    await for (final entity in dir.list(recursive: true, followLinks: false)) {
      if (entity is File) {
        total += await entity.length();
      }
    }
    return total;
  }
}
