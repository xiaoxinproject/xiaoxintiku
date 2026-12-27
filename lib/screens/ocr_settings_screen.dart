import 'dart:io';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../models/models.dart';
import '../services/ocr_service.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../utils/adaptive_layout.dart';
import '../widgets/mini_components.dart';

/// 本地 OCR 识别引擎设置页（支持关闭直传 AI / ML Kit 内置 / 百度 PP-OCRv6 国内按需下载）
class OcrSettingsScreen extends StatefulWidget {
  final AppState state;
  const OcrSettingsScreen({super.key, required this.state});

  @override
  State<OcrSettingsScreen> createState() => _OcrSettingsScreenState();
}

class _OcrSettingsScreenState extends State<OcrSettingsScreen> {
  bool _ppDownloaded = false;
  String _ppSizeText = '检测中…';
  bool _downloading = false;
  OcrDownloadProgress? _progress;
  String? _error;

  @override
  void initState() {
    super.initState();
    _refreshStatus();
  }

  Future<void> _refreshStatus() async {
    final downloaded = await OcrService.instance.isPpOcrDownloaded();
    final size = await OcrService.instance.getPpOcrSizeText();
    if (!mounted) return;
    setState(() {
      _ppDownloaded = downloaded;
      _ppSizeText = size;
    });
  }

  Future<void> _selectEngine(OcrEngineType engine) async {
    await widget.state.updateSettings(
      widget.state.settings.copyWith(ocrEngine: engine),
    );
    if (mounted) setState(() {});
  }

  Future<void> _startDownload() async {
    if (_downloading) return;
    setState(() {
      _downloading = true;
      _progress = null;
      _error = null;
    });
    try {
      await OcrService.instance.downloadPpOcrModel(
        onProgress: (p) {
          if (!mounted) return;
          setState(() => _progress = p);
        },
      );
      await _refreshStatus();
      await _selectEngine(OcrEngineType.ppOcrV6);
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('PP-OCRv6 模型下载完成并已切换启用')),
        );
      }
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e.toString().replaceFirst(RegExp(r'^Exception:\s*'), '');
      });
    } finally {
      if (mounted) {
        setState(() => _downloading = false);
      }
    }
  }

  Future<void> _importLocalModel() async {
    try {
      final res = await FilePicker.platform.pickFiles(
        allowMultiple: true,
        type: FileType.any,
      );
      if (!mounted || res == null || res.files.isEmpty) return;
      final files = res.files
          .where((f) => f.path != null)
          .map((f) => File(f.path!))
          .toList();
      if (files.isEmpty) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(content: Text('未能读取所选文件路径')),
        );
        return;
      }
      final count = await OcrService.instance.importLocalModelFiles(files);
      await _refreshStatus();
      if (!mounted) return;
      if (_ppDownloaded) {
        await _selectEngine(OcrEngineType.ppOcrV6);
      }
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('已导入 $count 个模型文件至应用私有目录，删除原文件不影响使用')),
      );
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text('本地导入失败：$e')),
        );
      }
    }
  }

  Future<void> _deleteModel() async {
    final p = widget.state.palette;
    final ok = await showAppModal(
      context: context,
      palette: p,
      badgeText: '删除模型',
      title: '删除本地 PP-OCRv6 模型？',
      content: '删除后将释放约 $_ppSizeText 存储空间，并自动切换回内置的 ML Kit 中文引擎。',
      confirmText: '删除',
      danger: true,
    );
    if (ok != true) return;
    await OcrService.instance.deletePpOcrModel();
    await _refreshStatus();
    if (widget.state.settings.ocrEngine == OcrEngineType.ppOcrV6) {
      await _selectEngine(OcrEngineType.mlKit);
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final current = s.settings.ocrEngine;
    final adaptive = AdaptiveLayout.of(context);

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('本地 OCR 识别引擎')),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 36),
        children: [
          PageHead(
            palette: p,
            tag: '预处理',
            title: '本地 OCR 设置',
          ),
          AdaptiveCenter(
            padding: EdgeInsets.symmetric(
              horizontal: adaptive.horizontalPadding,
              vertical: 16,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                _optionCard(
                  p: p,
                  surfaceMode: s.settings.surfaceMode,
                  selected: current == OcrEngineType.none,
                  icon: Icons.cloud_upload_outlined,
                  badge: '直传',
                  badgeColor: p.textMuted,
                  title: '关闭本地 OCR（直接发给 AI）',
                  desc: '',
                  onTap: () => _selectEngine(OcrEngineType.none),
                ),
                const SizedBox(height: 12),
                _optionCard(
                  p: p,
                  surfaceMode: s.settings.surfaceMode,
                  selected: current == OcrEngineType.mlKit,
                  icon: Icons.bolt_rounded,
                  badge: '已内置',
                  badgeColor: const Color(0xFF10B981),
                  title: 'Google ML Kit 中文（轻量推荐）',
                  desc: '',
                  onTap: () => _selectEngine(OcrEngineType.mlKit),
                ),
                const SizedBox(height: 12),
                _ppOcrCard(p, s.settings.surfaceMode, current == OcrEngineType.ppOcrV6),
                const SizedBox(height: 14),
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(16),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Icon(Icons.info_outline_rounded, size: 16, color: p.bar),
                          const SizedBox(width: 6),
                          Text(
                            '离线双引擎路线说明',
                            style: TextStyle(
                              fontSize: 13.5,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                        ],
                      ),

                      const SizedBox(height: 8),
                      GestureDetector(
                        onTap: () async {
                          await Clipboard.setData(const ClipboardData(
                            text: OcrService.modelScopeCollectionUrl,
                          ));
                          if (context.mounted) {
                            ScaffoldMessenger.of(context).showSnackBar(
                              const SnackBar(content: Text('已复制魔搭社区 PP-OCRv6 模型地址')),
                            );
                          }
                        },
                        child: Text(
                          '复制魔搭模型合集地址 ›',
                          style: TextStyle(
                            fontSize: 12.5,
                            fontWeight: FontWeight.w700,
                            color: p.bar,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _optionCard({
    required AppPalette p,
    required String surfaceMode,
    required bool selected,
    required IconData icon,
    required String badge,
    required Color badgeColor,
    required String title,
    required String desc,
    required VoidCallback onTap,
  }) {
    return GlassCard(
      palette: p,
      surfaceMode: surfaceMode,
      borderRadius: BorderRadius.circular(18),
      borderColor: selected ? p.bar : null,
      onTap: onTap,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 42,
            height: 42,
            decoration: BoxDecoration(
              color: (selected ? p.bar : p.textMuted).withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(13),
            ),
            alignment: Alignment.center,
            child: Icon(icon, size: 22, color: selected ? p.bar : p.textSecondary),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Flexible(
                      child: Text(
                        title,
                        style: TextStyle(
                          fontSize: 14.5,
                          fontWeight: FontWeight.w700,
                          color: p.textPrimary,
                        ),
                      ),
                    ),
                    const SizedBox(width: 6),
                    PillBadge(text: badge, color: badgeColor),
                  ],
                ),
                if (desc.isNotEmpty) ...[
                  const SizedBox(height: 5),
                  Text(
                    desc,
                    style: TextStyle(
                      fontSize: 12.5,
                      height: 1.45,
                      color: p.textSecondary,
                    ),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(width: 8),
          Icon(
            selected ? Icons.check_circle_rounded : Icons.radio_button_unchecked_rounded,
            color: selected ? p.bar : p.textMuted,
            size: 22,
          ),
        ],
      ),
    );
  }

  Widget _ppOcrCard(AppPalette p, String surfaceMode, bool selected) {
    return GlassCard(
      palette: p,
      surfaceMode: surfaceMode,
      borderRadius: BorderRadius.circular(18),
      borderColor: selected ? p.bar : null,
      onTap: () {
        if (_ppDownloaded) {
          _selectEngine(OcrEngineType.ppOcrV6);
        } else if (!_downloading) {
          _startDownload();
        }
      },
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  color: (selected ? p.bar : const Color(0xFF3B82F6))
                      .withValues(alpha: 0.14),
                  borderRadius: BorderRadius.circular(13),
                ),
                alignment: Alignment.center,
                child: Icon(
                  Icons.high_quality_rounded,
                  size: 22,
                  color: selected ? p.bar : const Color(0xFF3B82F6),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Flexible(
                          child: Text(
                            '百度 PP-OCRv6 Small（高精度）',
                            style: TextStyle(
                              fontSize: 14.5,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                        ),
                        const SizedBox(width: 6),
                        PillBadge(
                          text: _ppDownloaded ? '已下载' : '按需下载',
                          color: _ppDownloaded
                              ? const Color(0xFF10B981)
                              : const Color(0xFF3B82F6),
                        ),
                      ],
                    ),
                    const SizedBox(height: 5),
                    Text(
                      '状态：$_ppSizeText',
                      style: TextStyle(
                        fontSize: 12.5,
                        height: 1.45,
                        color: p.textSecondary,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Icon(
                selected
                    ? Icons.check_circle_rounded
                    : Icons.radio_button_unchecked_rounded,
                color: selected ? p.bar : p.textMuted,
                size: 22,
              ),
            ],
          ),
          if (_downloading) ...[
            const SizedBox(height: 12),
            ClipRRect(
              borderRadius: BorderRadius.circular(999),
              child: LinearProgressIndicator(
                value: _progress?.ratio,
                minHeight: 8,
                color: p.bar,
                backgroundColor: p.line.withValues(alpha: 0.45),
              ),
            ),
            const SizedBox(height: 6),
            Row(
              children: [
                Expanded(
                  child: Text(
                    _progress == null
                        ? '正在连接国内魔搭源…'
                        : '正在下载 ${_progress!.fileName}（${_progress!.sizeLabel} · ${_progress!.percent}%）',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 11.5, color: p.textMuted),
                  ),
                ),
                const SizedBox(width: 8),
                GestureDetector(
                  onTap: () => OcrService.instance.cancelDownload(),
                  child: Text(
                    '取消',
                    style: TextStyle(
                      fontSize: 12,
                      fontWeight: FontWeight.w700,
                      color: p.danger,
                    ),
                  ),
                ),
              ],
            ),
          ],
          if (_error != null) ...[
            const SizedBox(height: 8),
            Text(
              _error!,
              style: TextStyle(fontSize: 12, color: p.danger),
            ),
          ],
          const SizedBox(height: 12),
          Row(
            children: [
              if (!_ppDownloaded)
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      MiniBtn(
                        label: _downloading ? '下载中…' : '自动下载并启用 PP-OCRv6',
                        palette: p,
                        primary: true,
                        onTap: _downloading ? null : _startDownload,
                      ),
                      const SizedBox(height: 8),
                      MiniBtn(
                        label: '从本地选择',
                        palette: p,
                        onTap: _downloading ? null : _importLocalModel,
                      ),
                    ],
                  ),
                )
              else ...[
                Expanded(
                  child: MiniBtn(
                    label: selected ? '当前已启用' : '启用 PP-OCRv6',
                    palette: p,
                    primary: !selected,
                    onTap: selected ? null : () => _selectEngine(OcrEngineType.ppOcrV6),
                  ),
                ),
                const SizedBox(width: 8),
                MiniBtn(
                  label: '删除模型',
                  palette: p,
                  danger: true,
                  onTap: _deleteModel,
                ),
              ],
            ],
          ),
        ],
      ),
    );
  }
}
