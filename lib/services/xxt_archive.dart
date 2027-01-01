import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:archive/archive.dart';
import 'package:crypto/crypto.dart';
import '../models/models.dart';
import 'package:flutter/foundation.dart';

class XxtImportResult {
  final XxtManifest? manifest;
  final List<QuestionBank> banks;
  final List<BankSet> bankSets;
  final Map<String, WrongItem> wrongItems;
  final List<PracticeRecord> records;
  final bool checksumValid;
  final String sourceFormat; // 'xxt-v2' | 'xxt-v1' | 'xxtk-bundle' | 'legacy-json'

  const XxtImportResult({
    this.manifest,
    required this.banks,
    this.bankSets = const [],
    this.wrongItems = const {},
    this.records = const [],
    this.checksumValid = true,
    required this.sourceFormat,
  });
}

/// 统一 `.xxt` v2 容器编解码（含 manifest.json、images/ 图片包与 SHA-256 校验）
/// 向下兼容：.xxt v1、xxtk-bundle、旧版 xiaoxin_quiz_backup.json
class XxtArchiveService {
  static const String legacyBackupFilename = 'xiaoxin_quiz_backup.json';

  static String sha256Hex(List<int> bytes) => sha256.convert(bytes).toString();

  static String _mimeFromExt(String ext) {
    final e = ext.toLowerCase().replaceAll('.', '');
    return switch (e) {
      'png' => 'image/png',
      'webp' => 'image/webp',
      'gif' => 'image/gif',
      'bmp' => 'image/bmp',
      _ => 'image/jpeg',
    };
  }

  static String _extFromMime(String mime) {
    final m = mime.toLowerCase();
    if (m.contains('png')) return 'png';
    if (m.contains('webp')) return 'webp';
    if (m.contains('gif')) return 'gif';
    if (m.contains('bmp')) return 'bmp';
    return 'jpg';
  }

  /// 将题库中引用的本地图片或 data URI 自动提取并打包为 ZIP 内的 images/<hash>.<ext>
  static (List<QuestionBank>, Map<String, Uint8List>) _bundleQuestionImages(
    List<QuestionBank> banks,
    Map<String, Uint8List> initialImages,
  ) {
    final packed = Map<String, Uint8List>.from(initialImages);
    final updatedBanks = <QuestionBank>[];

    for (final bank in banks) {
      final newQs = <Question>[];
      for (final q in bank.questions) {
        if (q.images.isEmpty) {
          newQs.add(q);
          continue;
        }
        final newRefs = <String>[];
        for (final raw in q.images) {
          final src = raw.trim();
          if (src.isEmpty) continue;
          if (src.startsWith('http://') || src.startsWith('https://')) {
            newRefs.add(src);
            continue;
          }
          if (src.startsWith('images/')) {
            newRefs.add(src);
            continue;
          }
          if (src.startsWith('data:image/')) {
            final comma = src.indexOf(',');
            if (comma > 0 && comma + 1 < src.length) {
              try {
                final header = src.substring(5, comma);
                final ext = _extFromMime(header);
                final bytes = base64Decode(src.substring(comma + 1));
                final key = '${sha256Hex(bytes).substring(0, 16)}.$ext';
                packed[key] = bytes;
                newRefs.add('images/$key');
                continue;
              } catch (e) { debugPrint('[xxt_archive] $e'); }
            }
          }
          // 尝试读取本地文件路径
          try {
            final f = File(src);
            if (f.existsSync()) {
              final bytes = f.readAsBytesSync();
              final dot = src.lastIndexOf('.');
              final ext = (dot >= 0 && dot + 1 < src.length)
                  ? src.substring(dot + 1).toLowerCase()
                  : 'jpg';
              final safeExt = RegExp(r'^[a-z0-9]{2,5}$').hasMatch(ext) ? ext : 'jpg';
              final key = '${sha256Hex(bytes).substring(0, 16)}.$safeExt';
              packed[key] = bytes;
              newRefs.add('images/$key');
              continue;
            }
          } catch (e) { debugPrint('[xxt_archive] $e'); }
          newRefs.add(src);
        }
        newQs.add(q.copyWith(images: newRefs));
      }
      updatedBanks.add(bank.copyWith(questions: newQs));
    }
    return (updatedBanks, packed);
  }

  /// 将 ZIP 内解出的 images/* 还原为跨设备可直接渲染的 data URI
  static List<QuestionBank> _restoreQuestionImages(
    List<QuestionBank> banks,
    Map<String, String> imageDataUriMap,
  ) {
    if (imageDataUriMap.isEmpty) return banks;
    return banks.map((bank) {
      final newQs = bank.questions.map((q) {
        if (q.images.isEmpty) return q;
        final mapped = q.images.map((src) {
          final key = src.trim();
          return imageDataUriMap[key] ??
              imageDataUriMap['images/$key'] ??
              key;
        }).toList();
        return q.copyWith(images: mapped);
      }).toList();
      return bank.copyWith(questions: newQs);
    }).toList();
  }

  /// 打包为 `.xxt` v2 ZIP 字节流（自动将题目关联图片一并打包）
  static Uint8List exportBackupV2({
    required List<QuestionBank> banks,
    required List<BankSet> bankSets,
    required Map<String, WrongItem> wrongItems,
    required List<PracticeRecord> records,
    Map<String, Uint8List> images = const {},
    String appVersion = '3.0.1',
  }) {
    final now = DateTime.now().millisecondsSinceEpoch;
    final (bundledBanks, allImages) = _bundleQuestionImages(banks, images);

    final payload = {
      'schema': 'xxt-v2',
      'exportedAt': now,
      'banks': bundledBanks.map((b) => b.toJson()).toList(),
      'bankSets': bankSets.map((s) => s.toJson()).toList(),
      'wrongItems': wrongItems.map((k, v) => MapEntry(k, v.toJson())),
      'records': records.map((r) => r.toJson()).toList(),
    };
    final dataBytes = utf8.encode(jsonEncode(payload));
    final dataHash = sha256Hex(dataBytes);

    final archive = Archive();
    archive.addFile(ArchiveFile('data.json', dataBytes.length, dataBytes));

    final imgHashBuilder = <int>[];
    final sortedImgKeys = allImages.keys.toList()..sort();
    for (final name in sortedImgKeys) {
      final b = allImages[name]!;
      imgHashBuilder.addAll(b);
      archive.addFile(ArchiveFile('images/$name', b.length, b));
    }
    final imageHash = imgHashBuilder.isEmpty ? '' : sha256Hex(imgHashBuilder);

    int totalQuestions = 0;
    for (final b in bundledBanks) {
      totalQuestions += b.questions.length;
    }

    final manifest = XxtManifest(
      formatVersion: 2,
      appVersion: appVersion,
      dbVersion: 2,
      exportedAt: now,
      dataSha256: dataHash,
      imageSha256: imageHash,
      bankCount: bundledBanks.length,
      questionCount: totalQuestions,
    );
    final manifestBytes = utf8.encode(manifest.toPrettyJson());
    archive.addFile(ArchiveFile('manifest.json', manifestBytes.length, manifestBytes));

    final encoded = ZipEncoder().encode(archive);
    return Uint8List.fromList(encoded ?? const []);
  }

  /// 导出单个题库为 `.xxt` v2 容器（含所有题目关联图片）
  static Uint8List exportSingleBank(QuestionBank bank, {String appVersion = '3.0.1'}) {
    return exportBackupV2(
      banks: [bank],
      bankSets: const [],
      wrongItems: const {},
      records: const [],
      appVersion: appVersion,
    );
  }

  /// 解析 `.xxt`（ZIP 容器 或 纯 JSON）或旧版 `xiaoxin_quiz_backup.json`
  static XxtImportResult importBytes(Uint8List bytes) {
    // 1. 尝试作为 ZIP (.xxt v2 容器) 解码
    if (bytes.length >= 4 && bytes[0] == 0x50 && bytes[1] == 0x4B) {
      final archive = ZipDecoder().decodeBytes(bytes);
      ArchiveFile? manifestFile;
      ArchiveFile? dataFile;
      final imageMap = <String, String>{};
      for (final f in archive.files) {
        if (!f.isFile) continue;
        if (f.name == 'manifest.json') manifestFile = f;
        if (f.name == 'data.json') dataFile = f;
        if (f.name.startsWith('images/') && f.name.length > 7) {
          final rawBytes = Uint8List.fromList(f.content as List<int>);
          final dot = f.name.lastIndexOf('.');
          final ext = (dot >= 0 && dot + 1 < f.name.length)
              ? f.name.substring(dot + 1)
              : 'jpg';
          final mime = _mimeFromExt(ext);
          imageMap[f.name] = 'data:$mime;base64,${base64Encode(rawBytes)}';
        }
      }

      if (dataFile != null) {
        final dataBytes = dataFile.content as List<int>;
        XxtManifest? manifest;
        bool valid = true;
        if (manifestFile != null) {
          final mJson = jsonDecode(utf8.decode(manifestFile.content as List<int>))
              as Map<String, dynamic>;
          manifest = XxtManifest.fromJson(mJson);
          if (manifest.dataSha256.isNotEmpty) {
            valid = sha256Hex(dataBytes) == manifest.dataSha256;
          }
        }
        final decoded = jsonDecode(utf8.decode(dataBytes)) as Map<String, dynamic>;
        final parsed = _parseJsonObject(decoded, defaultFormat: 'xxt-v2');
        final restoredBanks = _restoreQuestionImages(parsed.banks, imageMap);
        return XxtImportResult(
          manifest: manifest,
          banks: restoredBanks,
          bankSets: parsed.bankSets,
          wrongItems: parsed.wrongItems,
          records: parsed.records,
          checksumValid: valid,
          sourceFormat: 'xxt-v2',
        );
      }
    }

    // 2. 回退：纯 JSON（.xxt v1 / xxtk-bundle / xiaoxin_quiz_backup.json）
    //    或小程序导出的 Base64Url + GZip/ZLib 分享码文本
    final text = utf8.decode(bytes, allowMalformed: true).trim();
    if (text.startsWith('{') || text.startsWith('[')) {
      final raw = jsonDecode(text);
      if (raw is List) {
        final banks = raw
            .whereType<Map>()
            .map((e) => QuestionBank.fromJson(Map<String, dynamic>.from(e)))
            .toList();
        return XxtImportResult(banks: banks, sourceFormat: 'legacy-json');
      }
      if (raw is Map) {
        return _parseJsonObject(
          Map<String, dynamic>.from(raw),
          defaultFormat: 'xxt-v1',
        );
      }
      throw const FormatException('无法识别的题库或备份格式');
    }

    // 3. 兼容小程序分享码格式 .xxt（可选 XXT2: 前缀 + base64url(gzip/zlib(json))）
    final decodedShare = _tryDecodeShareCode(text);
    if (decodedShare != null) {
      return decodedShare;
    }
    throw const FormatException('无法识别的题库或备份格式');
  }

  static XxtImportResult _parseJsonObject(
    Map<String, dynamic> obj, {
    required String defaultFormat,
  }) {
    // 兼容小程序 single_document_share / questionsJson 内嵌格式
    if (obj['questionsJson'] is String && (obj['questionsJson'] as String).trim().isNotEmpty) {
      try {
        final inner = jsonDecode(obj['questionsJson'] as String);
        if (inner is List) {
          final merged = Map<String, dynamic>.from(obj);
          merged['questions'] = inner;
          return XxtImportResult(
            banks: [QuestionBank.fromJson(merged)],
            sourceFormat: 'miniprogram-xxt',
          );
        }
        if (inner is Map && inner['questions'] is List) {
          final merged = Map<String, dynamic>.from(obj);
          merged['questions'] = inner['questions'];
          return XxtImportResult(
            banks: [QuestionBank.fromJson(merged)],
            sourceFormat: 'miniprogram-xxt',
          );
        }
      } catch (e) { debugPrint('[xxt_archive] $e'); }
    }

    // 兼容 xxtk-bundle / xxtk-bt 多题库包（同时支持小程序 type 字段与旧 format 字段）
    if ((obj['format'] == 'xxtk-bundle' ||
            obj['type'] == 'xxtk-bundle' ||
            obj['type'] == 'xxtk-bt') &&
        obj['banks'] is List) {
      final banks = (obj['banks'] as List)
          .whereType<Map>()
          .map((e) => QuestionBank.fromJson(Map<String, dynamic>.from(e)))
          .toList();
      return XxtImportResult(banks: banks, sourceFormat: 'xxtk-bundle');
    }

    // 兼容完整备份 JSON（v2 data.json 或旧版 xiaoxin_quiz_backup.json）
    if (obj['banks'] is List) {
      final banks = (obj['banks'] as List)
          .whereType<Map>()
          .map((e) => QuestionBank.fromJson(Map<String, dynamic>.from(e)))
          .toList();
      final sets = (obj['bankSets'] as List? ?? const [])
          .whereType<Map>()
          .map((e) => BankSet.fromJson(Map<String, dynamic>.from(e)))
          .toList();
      final wrong = <String, WrongItem>{};
      if (obj['wrongItems'] is Map) {
        (obj['wrongItems'] as Map).forEach((k, v) {
          if (v is Map) {
            wrong[k.toString()] =
                WrongItem.fromJson(Map<String, dynamic>.from(v));
          }
        });
      }
      final records = (obj['records'] as List? ?? const [])
          .whereType<Map>()
          .map((e) => PracticeRecord.fromJson(Map<String, dynamic>.from(e)))
          .toList();
      return XxtImportResult(
        banks: banks,
        bankSets: sets,
        wrongItems: wrong,
        records: records,
        sourceFormat: obj['schema'] == 'xxt-v2' ? 'xxt-v2' : 'legacy-json',
      );
    }

    // 单题库 .xxt v1 JSON
    if (obj['questions'] is List) {
      return XxtImportResult(
        banks: [QuestionBank.fromJson(obj)],
        sourceFormat: defaultFormat,
      );
    }

    throw const FormatException('JSON 中未找到有效的 banks 或 questions 字段');
  }

  /// 尝试解码微信小程序分享码格式 .xxt（支持 XXT2: 前缀或裸 base64url(gzip/zlib/plain json)）
  static XxtImportResult? _tryDecodeShareCode(String raw) {
    var code = raw.replaceAll(RegExp(r'[\s\r\n\t]+'), '');
    if (code.startsWith('XXT2:')) {
      code = code.substring(5);
    }
    if (code.isEmpty) return null;
    // 兼容 "分享码：xxx" 前缀
    final colonIdx = code.contains('：') ? code.lastIndexOf('：') : code.lastIndexOf(':');
    if (colonIdx >= 0 && colonIdx < 24 && !code.substring(0, colonIdx).contains('/')) {
      code = code.substring(colonIdx + 1);
    }
    code = code.replaceAll(RegExp(r'^-+'), '').replaceAll(RegExp(r'=+$'), '');
    var padded = code.replaceAll('-', '+').replaceAll('_', '/');
    while (padded.length % 4 != 0) {
      padded += '=';
    }
    Uint8List compressed;
    try {
      compressed = base64Decode(padded);
    } catch (_) {
      return null;
    }
    List<int>? jsonBytes;
    try {
      jsonBytes = GZipDecoder().decodeBytes(compressed);
    } catch (_) {
      try {
        jsonBytes = ZLibDecoder().decodeBytes(compressed);
      } catch (_) {
        jsonBytes = compressed;
      }
    }
    try {
      final decoded = jsonDecode(utf8.decode(jsonBytes));
      if (decoded is Map) {
        return _parseJsonObject(
          Map<String, dynamic>.from(decoded),
          defaultFormat: 'miniprogram-xxt',
        );
      }
      if (decoded is List) {
        final banks = decoded
            .whereType<Map>()
            .map((e) => QuestionBank.fromJson(Map<String, dynamic>.from(e)))
            .toList();
        if (banks.isNotEmpty) {
          return XxtImportResult(banks: banks, sourceFormat: 'miniprogram-xxt');
        }
      }
    } catch (_) {
      return null;
    }
    return null;
  }

  /// 增量合并两个题库列表（按 id 或 title 去重，并按题干去重题目）
  static List<QuestionBank> mergeBanks(
    List<QuestionBank> existing,
    List<QuestionBank> incoming,
  ) {
    final map = <String, QuestionBank>{};
    for (final b in existing) {
      map[b.id] = b;
    }
    for (final inc in incoming) {
      final match = map[inc.id];
      if (match == null) {
        map[inc.id] = inc;
      } else {
        final seenStems = match.questions.map((q) => q.stem.trim()).toSet();
        final mergedQ = [...match.questions];
        for (final q in inc.questions) {
          if (!seenStems.contains(q.stem.trim())) {
            mergedQ.add(q);
            seenStems.add(q.stem.trim());
          }
        }
        map[inc.id] = match.copyWith(
          questions: mergedQ,
          updatedAt: DateTime.now().millisecondsSinceEpoch,
        );
      }
    }
    return map.values.toList()..sort((a, b) => b.updatedAt.compareTo(a.updatedAt));
  }
}
