import 'dart:io';
import 'package:flutter/services.dart';
import 'package:google_mlkit_text_recognition/google_mlkit_text_recognition.dart';
import 'package:http/http.dart' as http;
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import '../models/models.dart';
import 'package:flutter/foundation.dart';

/// PP-OCRv6 模型下载进度信息
class OcrDownloadProgress {
  final String fileName;
  final int receivedBytes;
  final int totalBytes;
  final int fileIndex;
  final int totalFiles;

  const OcrDownloadProgress({
    required this.fileName,
    required this.receivedBytes,
    required this.totalBytes,
    required this.fileIndex,
    required this.totalFiles,
  });

  double get ratio {
    if (totalBytes <= 0) return (fileIndex - 1) / totalFiles;
    final current = (receivedBytes / totalBytes).clamp(0.0, 1.0);
    return ((fileIndex - 1) + current) / totalFiles;
  }

  int get percent => (ratio * 100).round().clamp(0, 100);

  String get sizeLabel {
    final recMb = (receivedBytes / (1024 * 1024)).toStringAsFixed(1);
    if (totalBytes <= 0) return '$recMb MB';
    final totMb = (totalBytes / (1024 * 1024)).toStringAsFixed(1);
    return '$recMb / $totMb MB';
  }
}

/// 本地双引擎 OCR 服务：
/// 1. Google ML Kit 中文识别（内置轻量模型，随包打包，免下载）
/// 2. 百度 PP-OCRv6 Small（det + rec ONNX + 字典，通过 Android 原生 ONNX Runtime 真端侧推理）
class OcrService {
  OcrService._();
  static final OcrService instance = OcrService._();

  static const MethodChannel _ppOcrChannel =
      MethodChannel('com.xiaoxintiku.flutter/ppocr');

  /// 国内可直连：魔搭社区 PP-OCRv6 合集
  static const String modelScopeCollectionUrl =
      'https://www.modelscope.cn/collections/PaddlePaddle/PP-OCRv6';

  /// PP-OCRv6 Small 完整 ONNX 管线：检测模型 (det) + 识别模型 (rec) + 字典配置 (yml)
  static const List<({String name, String url, List<String> fallbackUrls})>
      ppOcrV6Files = [
    (
      name: 'PP-OCRv6_small_det.onnx',
      url:
          'https://www.modelscope.cn/models/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/master/inference.onnx',
      fallbackUrls: [
        'https://modelscope.cn/models/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/master/inference.onnx',
      ],
    ),
    (
      name: 'PP-OCRv6_small_rec.onnx',
      url:
          'https://www.modelscope.cn/models/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/master/inference.onnx',
      fallbackUrls: [
        'https://modelscope.cn/models/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/master/inference.onnx',
      ],
    ),
    (
      name: 'PP-OCRv6_small_rec_inference.yml',
      url:
          'https://www.modelscope.cn/models/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/master/inference.yml',
      fallbackUrls: [
        'https://www.modelscope.cn/models/PaddlePaddle/PP-OCRv6_small_rec/resolve/master/inference.yml',
        'https://modelscope.cn/models/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/master/inference.yml',
      ],
    ),
  ];

  /// 从本地文件导入已下载的模型并拷贝绑定至应用私有数据目录（原文件删除后仍可用）
  /// 支持同时选择 det.onnx、rec.onnx 与 inference.yml / 字典 txt
  Future<int> importLocalModelFiles(List<File> files) async {
    final dir = await _modelDir();
    int imported = 0;
    for (final f in files) {
      if (!await f.exists()) continue;
      final base = p.basename(f.path);
      final lower = base.toLowerCase();
      String targetName;
      if (lower.endsWith('.onnx')) {
        if (lower.contains('det')) {
          targetName = 'PP-OCRv6_small_det.onnx';
        } else if (lower.contains('rec')) {
          targetName = 'PP-OCRv6_small_rec.onnx';
        } else {
          targetName = 'PP-OCRv6_small_rec.onnx';
        }
      } else if (lower.endsWith('.yml') ||
          lower.endsWith('.yaml') ||
          lower.endsWith('.txt')) {
        targetName = 'PP-OCRv6_small_rec_inference.yml';
      } else {
        targetName = base;
      }
      final dest = File(p.join(dir.path, targetName));
      await f.copy(dest.path);
      imported++;
    }
    try {
      await _ppOcrChannel.invokeMethod('release');
    } catch (e) { debugPrint('[ocr_service] $e'); }
    return imported;
  }

  bool _cancelDownload = false;

  void cancelDownload() {
    _cancelDownload = true;
  }

  Future<Directory> _modelDir() async {
    final root = await getApplicationDocumentsDirectory();
    final dir = Directory(p.join(root.path, 'ocr_models', 'ppocrv6_small'));
    if (!await dir.exists()) {
      await dir.create(recursive: true);
    }
    return dir;
  }

  Future<bool> isPpOcrDownloaded() async {
    final dir = await _modelDir();
    for (final f in ppOcrV6Files) {
      final file = File(p.join(dir.path, f.name));
      if (!await file.exists() || await file.length() == 0) {
        return false;
      }
    }
    return true;
  }

  Future<String> getPpOcrSizeText() async {
    final dir = await _modelDir();
    int total = 0;
    for (final f in ppOcrV6Files) {
      final file = File(p.join(dir.path, f.name));
      if (await file.exists()) {
        total += await file.length();
      }
    }
    if (total == 0) return '未下载';
    return '${(total / (1024 * 1024)).toStringAsFixed(1)} MB';
  }

  Future<void> deletePpOcrModel() async {
    try {
      await _ppOcrChannel.invokeMethod('release');
    } catch (e) { debugPrint('[ocr_service] $e'); }
    final dir = await _modelDir();
    if (await dir.exists()) {
      await dir.delete(recursive: true);
    }
  }

  /// 从国内魔搭社区流式下载 PP-OCRv6 Small det+rec 模型与字典配置，支持进度回调与取消
  Future<void> downloadPpOcrModel({
    required void Function(OcrDownloadProgress progress) onProgress,
  }) async {
    _cancelDownload = false;
    final dir = await _modelDir();
    final client = http.Client();
    try {
      for (int i = 0; i < ppOcrV6Files.length; i++) {
        if (_cancelDownload) throw Exception('已取消下载');
        final item = ppOcrV6Files[i];
        final candidateUrls = [item.url, ...item.fallbackUrls];
        http.StreamedResponse? streamed;
        int lastStatus = 0;
        Object? lastErr;
        for (final u in candidateUrls) {
          try {
            final req = http.Request('GET', Uri.parse(u))..followRedirects = true;
            req.headers['User-Agent'] =
                'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 XiaoxintikuApp/2.8.0';
            final resp =
                await client.send(req).timeout(const Duration(seconds: 30));
            if (resp.statusCode >= 200 && resp.statusCode < 300) {
              streamed = resp;
              break;
            }
            lastStatus = resp.statusCode;
          } catch (e) {
            lastErr = e;
          }
        }
        if (streamed == null) {
          throw Exception(
            lastStatus > 0
                ? '下载失败（HTTP $lastStatus），请尝试「从本地选择」导入 det.onnx、rec.onnx 与 .yml 模型'
                : '下载失败（${lastErr ?? "网络异常"}），请尝试「从本地选择」导入模型',
          );
        }
        final total = streamed.contentLength ?? -1;
        final partFile = File(p.join(dir.path, '${item.name}.part'));
        final finalFile = File(p.join(dir.path, item.name));
        final sink = partFile.openWrite();
        bool sinkClosed = false;
        int received = 0;
        try {
          await for (final chunk in streamed.stream) {
            if (_cancelDownload) {
              throw Exception('已取消下载');
            }
            sink.add(chunk);
            received += chunk.length;
            onProgress(OcrDownloadProgress(
              fileName: item.name,
              receivedBytes: received,
              totalBytes: total,
              fileIndex: i + 1,
              totalFiles: ppOcrV6Files.length,
            ));
          }
          await sink.flush();
          await sink.close();
          sinkClosed = true;
          if (await finalFile.exists()) await finalFile.delete();
          await partFile.rename(finalFile.path);
        } catch (_) {
          if (!sinkClosed) {
            await sink.close();
            sinkClosed = true;
          }
          if (await partFile.exists()) await partFile.delete();
          rethrow;
        }
      }
      try {
        await _ppOcrChannel.invokeMethod('release');
      } catch (e) { debugPrint('[ocr_service] $e'); }
    } finally {
      client.close();
    }
  }

  /// 最近一次识别是否因异常或模型缺失而回退至 ML Kit
  bool lastUsedMlKitFallback = false;

  /// 回退说明（供上层 UI 提示）
  String lastFallbackReason = '';

  /// 对单张本地图片执行 OCR
  Future<String> recognizeImage(
    String imagePath, {
    required OcrEngineType engine,
  }) async {
    lastUsedMlKitFallback = false;
    lastFallbackReason = '';
    if (engine == OcrEngineType.none) return '';
    final file = File(imagePath);
    if (!await file.exists()) return '';
    try {
      if (await file.length() == 0) return '';
    } catch (_) {
      return '';
    }

    if (engine == OcrEngineType.ppOcrV6) {
      final ready = await isPpOcrDownloaded();
      if (ready) {
        final dir = await _modelDir();
        final detPath = p.join(dir.path, 'PP-OCRv6_small_det.onnx');
        final recPath = p.join(dir.path, 'PP-OCRv6_small_rec.onnx');
        final ymlPath = p.join(dir.path, 'PP-OCRv6_small_rec_inference.yml');
        try {
          final nativeText = await _ppOcrChannel.invokeMethod<String>(
            'recognize',
            {
              'imagePath': imagePath,
              'detModelPath': detPath,
              'recModelPath': recPath,
              'configPath': ymlPath,
            },
          );
          if (nativeText != null) {
            return nativeText.trim();
          }
        } catch (e) {
          lastFallbackReason = 'PP-OCRv6 原生推理失败（$e），已自动回退至 ML Kit 中文识别';
        }
      } else {
        lastFallbackReason =
            '本地 PP-OCRv6 缺少检测模型/识别模型或字典（需 det.onnx、rec.onnx 与 .yml），已自动回退至 ML Kit 中文识别';
      }
      lastUsedMlKitFallback = true;
    }

    TextRecognizer? recognizer;
    try {
      recognizer = TextRecognizer(script: TextRecognitionScript.chinese);
      final inputImage = InputImage.fromFilePath(imagePath);
      final recognized = await recognizer
          .processImage(inputImage)
          .timeout(const Duration(seconds: 12));
      return recognized.text.trim();
    } catch (_) {
      return '';
    } finally {
      try {
        await recognizer?.close();
      } catch (e) { debugPrint('[ocr_service] $e'); }
    }
  }

  /// 批量识别多张图片并带进度回调
  Future<String> recognizeBatch(
    List<String> imagePaths, {
    required OcrEngineType engine,
    void Function(int done, int total)? onProgress,
  }) async {
    if (engine == OcrEngineType.none || imagePaths.isEmpty) return '';
    final buf = StringBuffer();
    for (int i = 0; i < imagePaths.length; i++) {
      final text = await recognizeImage(imagePaths[i], engine: engine);
      if (text.isNotEmpty) {
        buf.writeln('--- 第 ${i + 1} 张图片 OCR 识别结果 ---');
        buf.writeln(text);
        buf.writeln();
      }
      onProgress?.call(i + 1, imagePaths.length);
    }
    return buf.toString().trim();
  }
}
