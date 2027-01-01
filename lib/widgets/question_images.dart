import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import '../theme/app_theme.dart';
import 'mini_components.dart';

/// 从系统相册/文件选择器选取图片并编码为可跨设备传输的 data URI
Future<List<String>> pickQuestionImagesAsDataUris() async {
  final res = await FilePicker.platform.pickFiles(
    type: FileType.image,
    allowMultiple: true,
    withData: true,
  );
  if (res == null || res.files.isEmpty) return const [];
  final out = <String>[];
  for (final f in res.files) {
    Uint8List? bytes = f.bytes;
    if (bytes == null && f.path != null && f.path!.isNotEmpty) {
      final file = File(f.path!);
      if (await file.exists()) {
        bytes = await file.readAsBytes();
      }
    }
    if (bytes == null || bytes.isEmpty) continue;
    final ext = (f.extension ?? 'jpg').toLowerCase().replaceAll('.', '');
    final mime = switch (ext) {
      'png' => 'image/png',
      'webp' => 'image/webp',
      'gif' => 'image/gif',
      'bmp' => 'image/bmp',
      _ => 'image/jpeg',
    };
    out.add('data:$mime;base64,${base64Encode(bytes)}');
  }
  return out;
}

/// 将任意图片引用（data URI / 网络 URL / 本地路径）解析为 Flutter ImageProvider
final Map<String, MemoryImage> _dataUriImageCache = {};

ImageProvider? resolveQuestionImageProvider(String src) {
  final trimmed = src.trim();
  if (trimmed.isEmpty) return null;
  if (trimmed.startsWith('data:image/')) {
    final cached = _dataUriImageCache[trimmed];
    if (cached != null) return cached;
    final comma = trimmed.indexOf(',');
    if (comma > 0 && comma + 1 < trimmed.length) {
      try {
        final bytes = base64Decode(trimmed.substring(comma + 1));
        final img = MemoryImage(bytes);
        if (_dataUriImageCache.length >= 40) {
          _dataUriImageCache.remove(_dataUriImageCache.keys.first);
        }
        _dataUriImageCache[trimmed] = img;
        return img;
      } catch (_) {
        return null;
      }
    }
    return null;
  }
  if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
    return NetworkImage(trimmed);
  }
  final f = File(trimmed);
  if (f.existsSync()) {
    return FileImage(f);
  }
  return null;
}

/// 在答题、背题、闪卡等界面展示题目附带的图片（支持点击放大预览）
class QuestionImageGallery extends StatelessWidget {
  final List<String> images;
  final AppPalette palette;
  final double maxHeight;

  const QuestionImageGallery({
    super.key,
    required this.images,
    required this.palette,
    this.maxHeight = 220,
  });

  @override
  Widget build(BuildContext context) {
    final valid = images.where((e) => e.trim().isNotEmpty).toList();
    if (valid.isEmpty) return const SizedBox.shrink();

    return Padding(
      padding: const EdgeInsets.only(top: 12),
      child: valid.length == 1
          ? _buildTile(context, valid.first, double.infinity, maxHeight)
          : Wrap(
              spacing: 8,
              runSpacing: 8,
              children: valid
                  .map((src) => _buildTile(context, src, 128, 128))
                  .toList(),
            ),
    );
  }

  Widget _buildTile(
    BuildContext context,
    String src,
    double width,
    double height,
  ) {
    final provider = resolveQuestionImageProvider(src);
    return GestureDetector(
      onTap: provider == null
          ? null
          : () => showAppCustomDialog<void>(
                context: context,
                palette: palette,
                maxWidth: 520,
                builder: (ctx) => Padding(
                  padding: const EdgeInsets.all(14),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      ClipRRect(
                        borderRadius: BorderRadius.circular(14),
                        child: ConstrainedBox(
                          constraints: BoxConstraints(
                            maxHeight: MediaQuery.of(ctx).size.height * 0.68,
                          ),
                          child: InteractiveViewer(
                            minScale: 0.8,
                            maxScale: 4.0,
                            child: Image(
                              image: provider,
                              fit: BoxFit.contain,
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 12),
                      MiniBtn(
                        label: '关闭预览',
                        palette: palette,
                        onTap: () => Navigator.pop(ctx),
                      ),
                    ],
                  ),
                ),
              ),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(12),
        child: Container(
          width: width.isFinite ? width : double.infinity,
          height: height,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: palette.line.withValues(alpha: 0.18),
            borderRadius: BorderRadius.circular(12),
            border: Border.all(color: palette.line.withValues(alpha: 0.5)),
          ),
          child: provider != null
              ? Image(
                  image: provider,
                  fit: BoxFit.contain,
                  gaplessPlayback: true,
                  errorBuilder: (_, __, ___) => _broken(palette),
                )
              : _broken(palette),
        ),
      ),
    );
  }

  Widget _broken(AppPalette p) => Padding(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 20),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.broken_image_outlined, size: 18, color: p.textMuted),
            const SizedBox(width: 6),
            Text('图片暂无法加载',
                style: TextStyle(fontSize: 12, color: p.textMuted)),
          ],
        ),
      );
}

/// 题库编辑/手工录题界面的图片管理条（支持本地选图、粘贴图片链接、预览与删除）
class QuestionImageEditorBar extends StatelessWidget {
  final List<String> images;
  final AppPalette palette;
  final ValueChanged<List<String>> onChanged;

  const QuestionImageEditorBar({
    super.key,
    required this.images,
    required this.palette,
    required this.onChanged,
  });

  @override
  Widget build(BuildContext context) {
    final softTint =
        Color.alphaBlend(palette.bar.withValues(alpha: 0.08), palette.card);
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text(
                '题目图片 (${images.length})',
                style: TextStyle(
                  fontSize: 12.5,
                  fontWeight: FontWeight.w700,
                  color: palette.textSecondary,
                ),
              ),
              const Spacer(),
              GestureDetector(
                onTap: () async {
                  final url = await showAppInputDialog(
                    context: context,
                    palette: palette,
                    title: '添加图片链接',
                    hintText: 'https://...',
                    confirmText: '添加',
                  );
                  if (url != null && url.trim().isNotEmpty) {
                    onChanged([...images, url.trim()]);
                  }
                },
                child: Container(
                  padding:
                      const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                  decoration: BoxDecoration(
                    color: softTint,
                    borderRadius: BorderRadius.circular(999),
                  ),
                  child: Text(
                    '链接',
                    style: TextStyle(
                      fontSize: 11.5,
                      fontWeight: FontWeight.w700,
                      color: palette.textSecondary,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 6),
              GestureDetector(
                onTap: () async {
                  final picked = await pickQuestionImagesAsDataUris();
                  if (picked.isNotEmpty) {
                    onChanged([...images, ...picked]);
                  }
                },
                child: Container(
                  padding:
                      const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                  decoration: BoxDecoration(
                    color: palette.bar.withValues(alpha: 0.14),
                    borderRadius: BorderRadius.circular(999),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(Icons.add_photo_alternate_outlined,
                          size: 14, color: palette.bar),
                      const SizedBox(width: 4),
                      Text(
                        '插入图片',
                        style: TextStyle(
                          fontSize: 11.5,
                          fontWeight: FontWeight.w700,
                          color: palette.bar,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ),
          if (images.isNotEmpty) ...[
            const SizedBox(height: 8),
            SizedBox(
              height: 76,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                itemCount: images.length,
                separatorBuilder: (_, __) => const SizedBox(width: 8),
                itemBuilder: (ctx, i) {
                  final provider = resolveQuestionImageProvider(images[i]);
                  return Stack(
                    children: [
                      ClipRRect(
                        borderRadius: BorderRadius.circular(10),
                        child: Container(
                          width: 76,
                          height: 76,
                          decoration: BoxDecoration(
                            color: softTint,
                            border: Border.all(
                                color: palette.line.withValues(alpha: 0.6)),
                            borderRadius: BorderRadius.circular(10),
                          ),
                          child: provider != null
                              ? Image(image: provider, fit: BoxFit.cover)
                              : Icon(Icons.broken_image_outlined,
                                  color: palette.textMuted),
                        ),
                      ),
                      Positioned(
                        top: 3,
                        right: 3,
                        child: GestureDetector(
                          onTap: () {
                            final next = [...images]..removeAt(i);
                            onChanged(next);
                          },
                          child: Container(
                            width: 20,
                            height: 20,
                            decoration: const BoxDecoration(
                              color: Colors.black54,
                              shape: BoxShape.circle,
                            ),
                            alignment: Alignment.center,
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
    );
  }
}
