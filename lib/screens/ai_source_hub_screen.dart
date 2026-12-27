import 'dart:io';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import '../models/models.dart';
import '../services/doc_importer.dart';
import '../services/ocr_service.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../utils/adaptive_layout.dart';
import '../widgets/mini_components.dart';
import 'ai_generate_screen.dart';
import 'ocr_settings_screen.dart';

/// AI 智能生成题库双入口选择页：
/// 1) 拍照生成（支持连续多张拍照 + 从相册多选）
/// 2) 文档生成（支持 PDF / 文本文档 / 演示文稿）
/// 选好资料后可选本地 OCR 预处理，再进入 AI 模型与题量配置页。
class AiSourceHubScreen extends StatefulWidget {
  final AppState state;
  const AiSourceHubScreen({super.key, required this.state});

  @override
  State<AiSourceHubScreen> createState() => _AiSourceHubScreenState();
}

class _AiSourceHubScreenState extends State<AiSourceHubScreen> {
  final _picker = ImagePicker();
  final List<({String path, String name})> _photos = [];
  final List<({String name, String text, String sizeText})> _docs = [];
  bool _runningOcr = false;
  String _ocrStatus = '';

  Future<void> _captureMultiplePhotos() async {
    while (mounted) {
      final shot = await _picker.pickImage(
        source: ImageSource.camera,
        maxWidth: 1600,
        maxHeight: 1600,
        imageQuality: 85,
      );
      if (shot == null) break;
      setState(() {
        _photos.add((path: shot.path, name: shot.name));
      });
      if (!mounted) break;
      final cont = await showAppModal(
        context: context,
        palette: widget.state.palette,
        badgeText: '已拍 ${_photos.length} 张',
        title: '继续拍摄下一张？',
        content: '你可以连续拍摄多页题目或笔记，拍完后点「完成拍摄」进入下一步。',
        confirmText: '继续拍',
        cancelText: '完成拍摄',
      );
      if (cont != true) break;
    }
  }

  Future<void> _pickGalleryPhotos() async {
    final picked = await _picker.pickMultiImage(maxWidth: 1600, maxHeight: 1600, imageQuality: 85);
    if (picked.isEmpty || !mounted) return;
    setState(() {
      for (final x in picked) {
        _photos.add((path: x.path, name: x.name));
      }
    });
  }

  Future<void> _pickDocuments() async {
    final res = await FilePicker.platform.pickFiles(
      allowMultiple: true,
      type: FileType.custom,
      allowedExtensions: ['pdf', 'txt', 'md', 'doc', 'docx', 'ppt', 'pptx'],
    );
    if (res == null || res.files.isEmpty || !mounted) return;
    for (final f in res.files) {
      if (f.path == null) continue;
      try {
        final bytes = await File(f.path!).readAsBytes();
        final imported = await DocImporterService.extractFromBytes(
          filename: f.name,
          bytes: bytes,
        );
        final fileSize = bytes.length;
        final sizeKb = (fileSize / 1024).toStringAsFixed(1);
        if (!mounted) return;
        setState(() {
          _docs.add((
            name: f.name,
            text: imported.needsOcrFallback ? '' : imported.text,
            sizeText: fileSize > 1024 * 1024
                ? '${(fileSize / (1024 * 1024)).toStringAsFixed(1)} MB'
                : '$sizeKb KB',
          ));
        });
      } catch (e) {
        if (mounted) {
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(content: Text('读取 ${f.name} 失败：$e')),
          );
        }
      }
    }
  }

  Future<void> _proceedToGenerate() async {
    if (_photos.isEmpty && _docs.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('请先拍摄/选择照片，或导入至少一个文档')),
      );
      return;
    }

    final engine = widget.state.settings.ocrEngine;
    final noteBuf = StringBuffer();

    if (_photos.isNotEmpty && engine != OcrEngineType.none) {
      setState(() {
        _runningOcr = true;
        _ocrStatus = '正在使用 ${engine.label} 识别 0/${_photos.length} 张照片…';
      });
      try {
        final ocrText = await OcrService.instance
            .recognizeBatch(
              _photos.map((e) => e.path).toList(),
              engine: engine,
              onProgress: (done, total) {
                if (!mounted) return;
                setState(() {
                  _ocrStatus = '正在使用 ${engine.label} 识别 $done/$total 张照片…';
                });
              },
            )
            .timeout(const Duration(seconds: 20));
        if (ocrText.isNotEmpty) {
          noteBuf.writeln(ocrText);
        }
        if (OcrService.instance.lastUsedMlKitFallback && mounted) {
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(content: Text('PP-OCRv6 推理尚未集成，已自动使用内置 ML Kit 完成识别')),
          );
        }
      } catch (_) {
        if (mounted) {
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(content: Text('本地 OCR 暂不可用，已携带图片进入下一步')),
          );
        }
      } finally {
        if (mounted) setState(() => _runningOcr = false);
      }
    }

    for (final d in _docs) {
      if (d.text.trim().isNotEmpty) {
        noteBuf.writeln('【文档：${d.name}】');
        noteBuf.writeln(d.text.trim());
        noteBuf.writeln();
      } else {
        noteBuf.writeln('【已附加文档：${d.name}】');
      }
    }

    if (!mounted) return;
    Navigator.push(
      context,
      MaterialPageRoute(
        builder: (_) => AiGenerateScreen(
          state: widget.state,
          initialImagePaths: _photos.map((e) => e.path).toList(),
          initialImageNames: _photos.map((e) => e.name).toList(),
          initialSourceNote: noteBuf.toString().trim(),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final adaptive = AdaptiveLayout.of(context);
    final ocrEngine = s.settings.ocrEngine;
    final totalSelected = _photos.length + _docs.length;

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        title: const Text('AI 智能生成题库'),
        actions: [
          IconButton(
            tooltip: '本地 OCR 设置',
            icon: const Icon(Icons.document_scanner_outlined),
            onPressed: () async {
              await Navigator.push(
                context,
                MaterialPageRoute(
                  builder: (_) => OcrSettingsScreen(state: s),
                ),
              );
              if (mounted) setState(() {});
            },
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 40),
        children: [
          PageHead(
            palette: p,
            tag: '第一步',
            title: '选择资料来源',
            bottom: GestureDetector(
              onTap: () async {
                await Navigator.push(
                  context,
                  MaterialPageRoute(
                    builder: (_) => OcrSettingsScreen(state: s),
                  ),
                );
                if (mounted) setState(() {});
              },
              child: Container(
                padding:
                    const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
                decoration: BoxDecoration(
                  color: p.bar.withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(999),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(Icons.document_scanner_outlined,
                        size: 14, color: p.bar),
                    const SizedBox(width: 6),
                    Text(
                      '本地预处理：${ocrEngine.label}',
                      style: TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w700,
                        color: p.bar,
                      ),
                    ),
                    const SizedBox(width: 4),
                    Icon(Icons.chevron_right_rounded, size: 15, color: p.bar),
                  ],
                ),
              ),
            ),
          ),
          AdaptiveCenter(
            padding: EdgeInsets.symmetric(
              horizontal: adaptive.horizontalPadding,
              vertical: 16,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                // 入口 1：拍照生成
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(22),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Row(
                        children: [
                          Container(
                            width: 48,
                            height: 48,
                            decoration: BoxDecoration(
                              color: p.bar.withValues(alpha: 0.14),
                              borderRadius: BorderRadius.circular(15),
                            ),
                            alignment: Alignment.center,
                            child: Icon(Icons.camera_alt_outlined,
                                color: p.bar, size: 24),
                          ),
                          const SizedBox(width: 12),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  children: [
                                    Text(
                                      '拍照生成',
                                      style: TextStyle(
                                        fontSize: 16.5,
                                        fontWeight: FontWeight.w800,
                                        color: p.textPrimary,
                                      ),
                                    ),
                                    if (_photos.isNotEmpty) ...[
                                      const SizedBox(width: 8),
                                      PillBadge(
                                        text: '已选 ${_photos.length} 张',
                                        color: p.bar,
                                      ),
                                    ],
                                  ],
                                ),

                              ],
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 14),
                      Row(
                        children: [
                          Expanded(
                            child: MiniBtn(
                              label: '连续拍照',
                              palette: p,
                              primary: true,
                              onTap: _runningOcr ? null : _captureMultiplePhotos,
                            ),
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: MiniBtn(
                              label: '从相册多选',
                              palette: p,
                              onTap: _runningOcr ? null : _pickGalleryPhotos,
                            ),
                          ),
                        ],
                      ),
                      if (_photos.isNotEmpty) ...[
                        const SizedBox(height: 12),
                        SizedBox(
                          height: 78,
                          child: ListView.separated(
                            scrollDirection: Axis.horizontal,
                            itemCount: _photos.length,
                            separatorBuilder: (_, __) =>
                                const SizedBox(width: 8),
                            itemBuilder: (ctx, i) {
                              final img = _photos[i];
                              return Stack(
                                children: [
                                  ClipRRect(
                                    borderRadius: BorderRadius.circular(12),
                                    child: Image.file(
                                      File(img.path),
                                      width: 78,
                                      height: 78,
                                      fit: BoxFit.cover,
                                      errorBuilder: (_, __, ___) => Container(
                                        width: 78,
                                        height: 78,
                                        color: p.line.withValues(alpha: 0.3),
                                        child: Icon(Icons.broken_image_outlined,
                                            color: p.textMuted),
                                      ),
                                    ),
                                  ),
                                  Positioned(
                                    top: 3,
                                    right: 3,
                                    child: GestureDetector(
                                      onTap: () =>
                                          setState(() => _photos.removeAt(i)),
                                      child: Container(
                                        width: 20,
                                        height: 20,
                                        decoration: const BoxDecoration(
                                          color: Colors.black54,
                                          shape: BoxShape.circle,
                                        ),
                                        child: const Icon(Icons.close_rounded,
                                            size: 12, color: Colors.white),
                                      ),
                                    ),
                                  ),
                                ],
                              );
                            },
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                const SizedBox(height: 14),

                // 入口 2：文档生成
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(22),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Row(
                        children: [
                          Container(
                            width: 48,
                            height: 48,
                            decoration: BoxDecoration(
                              color: const Color(0xFF10B981)
                                  .withValues(alpha: 0.14),
                              borderRadius: BorderRadius.circular(15),
                            ),
                            alignment: Alignment.center,
                            child: const Icon(Icons.description_outlined,
                                color: Color(0xFF10B981), size: 24),
                          ),
                          const SizedBox(width: 12),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  children: [
                                    Text(
                                      '文档生成',
                                      style: TextStyle(
                                        fontSize: 16.5,
                                        fontWeight: FontWeight.w800,
                                        color: p.textPrimary,
                                      ),
                                    ),
                                    if (_docs.isNotEmpty) ...[
                                      const SizedBox(width: 8),
                                      PillBadge(
                                        text: '已选 ${_docs.length} 个',
                                        color: const Color(0xFF10B981),
                                      ),
                                    ],
                                  ],
                                ),

                              ],
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 14),
                      MiniBtn(
                        label: '选择文档（支持多选）',
                        palette: p,
                        onTap: _runningOcr ? null : _pickDocuments,
                      ),
                      if (_docs.isNotEmpty) ...[
                        const SizedBox(height: 10),
                        ...List.generate(_docs.length, (i) {
                          final d = _docs[i];
                          return Container(
                            margin: const EdgeInsets.only(bottom: 6),
                            padding: const EdgeInsets.symmetric(
                                horizontal: 12, vertical: 8),
                            decoration: BoxDecoration(
                              color: p.line.withValues(alpha: 0.25),
                              borderRadius: BorderRadius.circular(12),
                            ),
                            child: Row(
                              children: [
                                Icon(Icons.insert_drive_file_outlined,
                                    size: 16, color: p.bar),
                                const SizedBox(width: 8),
                                Expanded(
                                  child: Text(
                                    d.name,
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: TextStyle(
                                      fontSize: 12.5,
                                      fontWeight: FontWeight.w600,
                                      color: p.textPrimary,
                                    ),
                                  ),
                                ),
                                Text(
                                  d.sizeText,
                                  style: TextStyle(
                                      fontSize: 11, color: p.textMuted),
                                ),
                                const SizedBox(width: 6),
                                GestureDetector(
                                  onTap: () =>
                                      setState(() => _docs.removeAt(i)),
                                  child: Icon(Icons.close_rounded,
                                      size: 16, color: p.textMuted),
                                ),
                              ],
                            ),
                          );
                        }),
                      ],
                    ],
                  ),
                ),

                if (_runningOcr) ...[
                  const SizedBox(height: 14),
                  GlassCard(
                    palette: p,
                    surfaceMode: s.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(16),
                    child: Row(
                      children: [
                        SizedBox(
                          width: 18,
                          height: 18,
                          child: CircularProgressIndicator(
                            strokeWidth: 2.2,
                            color: p.bar,
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            _ocrStatus,
                            style: TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w600,
                              color: p.textPrimary,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ],

                const SizedBox(height: 18),
                MiniBtn(
                  label: _runningOcr
                      ? '正在本地 OCR 识别…'
                      : (totalSelected > 0
                          ? '下一步：配置 AI 出题（已选 $totalSelected 项）'
                          : '跳过素材，直接配置 AI 出题'),
                  palette: p,
                  primary: totalSelected > 0,
                  onTap: _runningOcr
                      ? null
                      : (totalSelected > 0
                          ? _proceedToGenerate
                          : () => Navigator.push(
                                context,
                                MaterialPageRoute(
                                  builder: (_) =>
                                      AiGenerateScreen(state: widget.state),
                                ),
                              )),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
