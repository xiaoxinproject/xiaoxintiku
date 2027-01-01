import 'dart:convert';
import 'dart:async';
import 'dart:io';
import 'dart:math' as math;
import 'dart:ui';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/doc_importer.dart';
import '../services/llm_client.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import 'llm_settings_screen.dart';

class _PickedImage {
  final String id;
  final String path;
  final String name;
  const _PickedImage({required this.id, required this.path, required this.name});
}

class _PickedFile {
  final String id;
  final String name;
  final String sizeText;
  final bool readable;
  final int estChunks;
  final String text;
  const _PickedFile({
    required this.id,
    required this.name,
    required this.sizeText,
    required this.readable,
    required this.estChunks,
    required this.text,
  });
}

class _ModelEntry {
  final LlmProvider provider;
  final String model;
  const _ModelEntry({required this.provider, required this.model});

  String get key => '${provider.id}::$model';
  LlmProvider get asProvider => provider.copyWith(model: model);
  String get shortLabel => model.isNotEmpty ? model : provider.name;
}

class _SplitPlan {
  final String title;
  final String focus;
  final int questionCount;
  final String? chunkText;
  const _SplitPlan({
    required this.title,
    this.focus = '',
    required this.questionCount,
    this.chunkText,
  });
}

/// 1:1 复刻微信小程序 pages/ai-generate/ai-generate（完整表单 + 出题偏好 + 多模型 + 高颜值等待进度遮罩）
class AiGenerateScreen extends StatefulWidget {
  final AppState state;
  final String? initialTitle;
  final String? initialText;
  final List<String> initialImagePaths;
  final List<String> initialImageNames;
  final String? initialSourceNote;
  final bool resumeFromBg;
  const AiGenerateScreen({
    super.key,
    required this.state,
    this.initialTitle,
    this.initialText,
    this.initialImagePaths = const [],
    this.initialImageNames = const [],
    this.initialSourceNote,
    this.resumeFromBg = false,
  });

  @override
  State<AiGenerateScreen> createState() => _AiGenerateScreenState();
}

class _AiGenerateScreenState extends State<AiGenerateScreen>
    with SingleTickerProviderStateMixin {
  static const List<int> _countPresets = [10, 15, 20, 30, 50];
  static const List<String> _allTypes = ['单选题', '多选题', '填空题', '简答题'];
  static const List<String> _typeShort = ['单选', '多选', '填空', '简答'];
  static const List<String> _difficulties = ['基础', '进阶', '拔高'];
  static const List<String> _genTips = [
    '大文件会自动拆分为多段，完成后智能去重汇总',
    '解析过程中请尽量保持当前页面开启',
    '每段完成后会立即累计已提取题目数量',
    '数学与物理公式会自动整理为标准排版',
    '多模型模式下将由主模型统一审定最终答案',
  ];

  late final TextEditingController _titleCtrl;
  late final TextEditingController _countCtrl;
  late final TextEditingController _noteCtrl;
  late final TextEditingController _splitHintCtrl;
  late final AnimationController _spinCtrl;

  final Set<String> _selectedModelKeys = {};
  String _masterModelKey = '';
  final Set<String> _selectedTypes = {'单选题', '多选题', '填空题', '简答题'};
  String _difficulty = '进阶';
  bool _autoChapter = true;
  bool _splitMultiBanks = false;

  final List<_PickedImage> _images = [];
  final List<_PickedFile> _files = [];

  // 等待进度界面状态
  bool _generating = false;
  bool _cancelled = false;
  bool _cancelling = false;
  int _progress = 0;
  int _targetCeil = 12;
  String _stage = 'preparing';
  String _genTitle = '正在准备学习资料';
  String _genDetail = '即将开始解析';
  int _chunkTotal = 1;
  int _completedChunks = 0;
  int _extractedCount = 0;
  List<GenSegmentStatus> _segments = const [];
  String _activeModel = '';
  int _elapsedSec = 0;
  Timer? _timer;
  DateTime? _startAt;

  @override
  void initState() {
    super.initState();
    _titleCtrl = TextEditingController(text: widget.initialTitle ?? '');
    _countCtrl = TextEditingController(text: '15');
    _noteCtrl = TextEditingController(
      text: widget.initialSourceNote ?? widget.initialText ?? '',
    );
    _splitHintCtrl = TextEditingController();
    if (widget.initialImagePaths.isNotEmpty) {
      for (int i = 0; i < widget.initialImagePaths.length; i++) {
        final imgPath = widget.initialImagePaths[i];
        final imgName = i < widget.initialImageNames.length
            ? widget.initialImageNames[i]
            : 'photo_${i + 1}.jpg';
        _images.add(_PickedImage(
          id: 'pre_${DateTime.now().microsecondsSinceEpoch}_$i',
          path: imgPath,
          name: imgName,
        ));
      }
    }
    _spinCtrl = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1800),
    )..repeat();
    _syncProviders();
    widget.state.addListener(_onStateChanged);
    final task = widget.state.bgGenTask;
    if (widget.resumeFromBg || task.active) {
      task.screenVisible = true;
      _pullFromBgTask();
      _generating = true;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        widget.state.notifyBgGenChanged();
      });
    }
  }

  void _onStateChanged() {
    if (!mounted) return;
    final task = widget.state.bgGenTask;
    if (task.active && task.screenVisible) {
      setState(() => _pullFromBgTask());
    }
  }

  void _pullFromBgTask() {
    final task = widget.state.bgGenTask;
    _progress = task.progress;
    _targetCeil = task.targetCeil;
    _stage = task.stage;
    _genTitle = task.title;
    _genDetail = task.detail;
    _chunkTotal = task.chunkTotal;
    _completedChunks = task.completedChunks;
    _extractedCount = task.extractedCount;
    _segments = task.segments;
    _activeModel = task.activeModel;
    _elapsedSec = task.elapsedSec;
    _cancelled = task.cancelled;
  }

  void _syncToBgTask({bool notify = true}) {
    final task = widget.state.bgGenTask;
    task.progress = _progress;
    task.targetCeil = _targetCeil;
    task.stage = _stage;
    task.title = _genTitle;
    task.detail = _genDetail;
    task.chunkTotal = _chunkTotal;
    task.completedChunks = _completedChunks;
    task.extractedCount = _extractedCount;
    task.segments = _segments;
    task.activeModel = _activeModel;
    task.elapsedSec = _elapsedSec;
    task.cancelled = _cancelled;
    task.done = _stage == 'done';
    if (notify) widget.state.notifyBgGenChanged();
  }

  List<_ModelEntry> _expandModels(List<LlmProvider> providers) {
    final out = <_ModelEntry>[];
    for (final prov in providers) {
      final list = prov.allModels.where((m) => m.trim().isNotEmpty).toList();
      if (list.isEmpty) {
        if (prov.model.trim().isNotEmpty) {
          out.add(_ModelEntry(provider: prov, model: prov.model.trim()));
        }
      } else {
        for (final m in list) {
          out.add(_ModelEntry(provider: prov, model: m.trim()));
        }
      }
    }
    return out;
  }

  void _syncProviders() {
    final configured = widget.state.providers
        .where((p) => p.apiKey.trim().isNotEmpty)
        .toList();
    final entries = _expandModels(configured);
    if (entries.isEmpty) {
      _selectedModelKeys.clear();
      _masterModelKey = '';
      return;
    }
    final validKeys = entries.map((e) => e.key).toSet();
    _selectedModelKeys.removeWhere((k) => !validKeys.contains(k));
    if (_selectedModelKeys.isEmpty) {
      final active = widget.state.activeProvider;
      final activeKey = '${active.id}::${active.model.trim()}';
      if (validKeys.contains(activeKey)) {
        _selectedModelKeys.add(activeKey);
      } else {
        _selectedModelKeys.add(entries.first.key);
      }
    }
    if (!_selectedModelKeys.contains(_masterModelKey)) {
      _masterModelKey = _selectedModelKeys.first;
    }
  }

  @override
  void dispose() {
    widget.state.removeListener(_onStateChanged);
    widget.state.bgGenTask.screenVisible = false;
    // 如果仍在生成中，不要暂停任务，通知全局显示右侧悬浮进度胶囊
    if (widget.state.bgGenTask.active) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        widget.state.notifyBgGenChanged();
      });
    }
    _timer?.cancel();
    _spinCtrl.dispose();
    _titleCtrl.dispose();
    _countCtrl.dispose();
    _noteCtrl.dispose();
    _splitHintCtrl.dispose();
    super.dispose();
  }

  void _startTimer() {
    _timer?.cancel();
    _startAt = DateTime.now();
    _elapsedSec = 0;
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      final task = widget.state.bgGenTask;
      if (!task.active || task.done || task.cancelled) {
        _timer?.cancel();
        return;
      }
      final sec = DateTime.now().difference(_startAt!).inSeconds;
      _elapsedSec = sec;
      if (_stage != 'done' && _progress < _targetCeil) {
        _progress = math.min(_targetCeil, _progress + 1);
      }
      _syncToBgTask(notify: true);
      if (mounted && _generating) {
        setState(() {});
      }
    });
  }

  String _formatElapsed(int sec) {
    final m = (sec ~/ 60).toString().padLeft(2, '0');
    final r = (sec % 60).toString().padLeft(2, '0');
    return '$m:$r';
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final isWide = MediaQuery.of(context).size.width >= 760;

    final configured = s.providers.where((x) => x.apiKey.trim().isNotEmpty).toList();
    final allEntries = _expandModels(configured);
    final selectedEntries =
        allEntries.where((e) => _selectedModelKeys.contains(e.key)).toList();
    final selectedList = selectedEntries.map((e) => e.asProvider).toList();
    final ready = allEntries.isNotEmpty;
    final modelSummary = ready
        ? '已启用 ${allEntries.length} 个模型 · 当前选定 ${selectedEntries.length} 个'
        : '未配置可用模型，点击去设置';

    final leftCol = Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (configured.isNotEmpty) ...[
          GlassCard(
            palette: p,
            surfaceMode: s.settings.surfaceMode,
            borderRadius: BorderRadius.circular(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('选择参与生成的模型（可多选）',
                    style: TextStyle(
                        fontSize: 13.5,
                        fontWeight: FontWeight.w700,
                        color: p.textPrimary)),
                const SizedBox(height: 10),
                ...configured.map((prov) {
                  final pEntries =
                      allEntries.where((e) => e.provider.id == prov.id).toList();
                  if (pEntries.isEmpty) return const SizedBox.shrink();
                  return Padding(
                    padding: const EdgeInsets.only(bottom: 10),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          children: [
                            Text(
                              prov.name,
                              style: TextStyle(
                                fontSize: 11.5,
                                fontWeight: FontWeight.w700,
                                color: p.textSecondary,
                              ),
                            ),
                            if (pEntries.length > 1) ...[
                              const SizedBox(width: 6),
                              Text(
                                '${pEntries.length} 个模型',
                                style: TextStyle(
                                  fontSize: 11.0,
                                  color: p.textMuted,
                                ),
                              ),
                            ],
                          ],
                        ),
                        const SizedBox(height: 6),
                        Wrap(
                          spacing: 8,
                          runSpacing: 8,
                          children: pEntries.map((entry) {
                            final sel = _selectedModelKeys.contains(entry.key);
                            return _chip(
                              '${sel ? '✓ ' : ''}${entry.shortLabel}',
                              sel,
                              () {
                                setState(() {
                                  if (sel) {
                                    if (_selectedModelKeys.length == 1) {
                                      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                                        const SnackBar(content: Text('至少保留一个模型')),
                                      );
                                      return;
                                    }
                                    _selectedModelKeys.remove(entry.key);
                                    if (_masterModelKey == entry.key) {
                                      _masterModelKey = _selectedModelKeys.first;
                                    }
                                  } else {
                                    _selectedModelKeys.add(entry.key);
                                  }
                                });
                              },
                              p,
                            );
                          }).toList(),
                        ),
                      ],
                    ),
                  );
                }),
                if (selectedEntries.length > 1) ...[
                  const SizedBox(height: 4),
                  Container(
                    padding: const EdgeInsets.all(10),
                    decoration: BoxDecoration(
                      color: p.bg,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(color: p.line),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('主模型（汇总定稿）',
                            style: TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w600,
                                color: p.textSecondary)),
                        const SizedBox(height: 8),
                        Wrap(
                          spacing: 8,
                          runSpacing: 6,
                          children: selectedEntries.map((entry) {
                            final isM = entry.key == _masterModelKey;
                            final label = selectedEntries
                                        .where((e) =>
                                            e.provider.id == entry.provider.id)
                                        .length >
                                    1
                                ? entry.shortLabel
                                : '${entry.provider.name} · ${entry.shortLabel}';
                            return _chip(
                              '${isM ? '★ ' : ''}$label',
                              isM,
                              () => setState(() => _masterModelKey = entry.key),
                              p,
                            );
                          }).toList(),
                        ),
                      ],
                    ),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: 12),
        ],

        // 题库名称与预计题数
        GlassCard(
          palette: p,
          surfaceMode: s.settings.surfaceMode,
          borderRadius: BorderRadius.circular(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('题库名称',
                  style: TextStyle(
                      fontSize: 13.5,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const SizedBox(height: 8),
              TextField(
                controller: _titleCtrl,
                decoration: InputDecoration(
                  hintText: '例如：热工基础重点练习',
                  filled: true,
                  fillColor: p.bg,
                  contentPadding:
                      const EdgeInsets.symmetric(horizontal: 12, vertical: 11),
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                    borderSide: BorderSide(color: p.line),
                  ),
                ),
              ),
              const SizedBox(height: 14),
              Text('预计题数',
                  style: TextStyle(
                      fontSize: 13.5,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const SizedBox(height: 8),
              TextField(
                controller: _countCtrl,
                keyboardType: TextInputType.number,
                onChanged: (_) => setState(() {}),
                decoration: InputDecoration(
                  hintText: '15',
                  filled: true,
                  fillColor: p.bg,
                  contentPadding:
                      const EdgeInsets.symmetric(horizontal: 12, vertical: 11),
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                    borderSide: BorderSide(color: p.line),
                  ),
                ),
              ),
              const SizedBox(height: 10),
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: _countPresets.map((c) {
                  final active = _countCtrl.text.trim() == '$c';
                  return _chip(
                    '$c 题',
                    active,
                    () => setState(() => _countCtrl.text = '$c'),
                    p,
                  );
                }).toList(),
              ),
            ],
          ),
        ),
        const SizedBox(height: 12),

        // 出题偏好
        GlassCard(
          palette: p,
          surfaceMode: s.settings.surfaceMode,
          borderRadius: BorderRadius.circular(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('出题偏好',
                  style: TextStyle(
                      fontSize: 13.5,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const SizedBox(height: 10),
              Text('包含题型（可多选）',
                  style: TextStyle(fontSize: 12, color: p.textMuted)),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: List.generate(_allTypes.length, (i) {
                  final id = _allTypes[i];
                  final active = _selectedTypes.contains(id);
                  return _chip(
                    '${active ? '✓ ' : ''}${_typeShort[i]}',
                    active,
                    () {
                      setState(() {
                        if (active) {
                          if (_selectedTypes.length == 1) {
                            ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                              const SnackBar(content: Text('至少保留一种题型')),
                            );
                            return;
                          }
                          _selectedTypes.remove(id);
                        } else {
                          _selectedTypes.add(id);
                        }
                      });
                    },
                    p,
                  );
                }),
              ),
              const SizedBox(height: 12),
              Text('目标难度', style: TextStyle(fontSize: 12, color: p.textMuted)),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: _difficulties
                    .map((d) => _chip(
                          d,
                          _difficulty == d,
                          () => setState(() => _difficulty = d),
                          p,
                        ))
                    .toList(),
              ),
              const SizedBox(height: 12),
              GestureDetector(
                onTap: () => setState(() => _autoChapter = !_autoChapter),
                child: Row(
                  children: [
                    Expanded(
                      child: Text('按原资料章节自动归类',
                          style: TextStyle(
                              fontSize: 13, color: p.textPrimary)),
                    ),
                    Container(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 10, vertical: 4),
                      decoration: BoxDecoration(
                        color: _autoChapter
                            ? p.bar.withValues(alpha: 0.14)
                            : p.bg,
                        borderRadius: BorderRadius.circular(999),
                        border: Border.all(
                            color: _autoChapter ? p.bar : p.line),
                      ),
                      child: Text(
                        _autoChapter ? '已开启' : '已关闭',
                        style: TextStyle(
                          fontSize: 11.5,
                          fontWeight: FontWeight.w600,
                          color: _autoChapter ? p.bar : p.textMuted,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),
              GestureDetector(
                onTap: () => setState(() => _splitMultiBanks = !_splitMultiBanks),
                child: Row(
                  children: [
                    Expanded(
                      child: Text('拆分生成多个题库',
                          style: TextStyle(
                              fontSize: 13, color: p.textPrimary)),
                    ),
                    Container(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 10, vertical: 4),
                      decoration: BoxDecoration(
                        color: _splitMultiBanks
                            ? p.bar.withValues(alpha: 0.14)
                            : p.bg,
                        borderRadius: BorderRadius.circular(999),
                        border: Border.all(
                            color: _splitMultiBanks ? p.bar : p.line),
                      ),
                      child: Text(
                        _splitMultiBanks ? '已开启' : '已关闭',
                        style: TextStyle(
                          fontSize: 11.5,
                          fontWeight: FontWeight.w600,
                          color: _splitMultiBanks ? p.bar : p.textMuted,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              if (_splitMultiBanks) ...[
                const SizedBox(height: 10),
                TextField(
                  controller: _splitHintCtrl,
                  minLines: 2,
                  maxLines: 3,
                  style: TextStyle(fontSize: 12.5, color: p.textPrimary),
                  decoration: InputDecoration(
                    hintText: '填写拆分规则与数量，例如：按单元拆分成 4 个题库，每个 15 题',
                    hintStyle: TextStyle(fontSize: 12, color: p.textMuted),
                    filled: true,
                    fillColor: p.bg,
                    contentPadding: const EdgeInsets.symmetric(
                        horizontal: 12, vertical: 10),
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(12),
                      borderSide: BorderSide(color: p.line),
                    ),
                    enabledBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(12),
                      borderSide: BorderSide(color: p.line),
                    ),
                    focusedBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(12),
                      borderSide: BorderSide(color: p.bar, width: 1.2),
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
      ],
    );

    final rightCol = Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GlassCard(
          palette: p,
          surfaceMode: s.settings.surfaceMode,
          borderRadius: BorderRadius.circular(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('提供学习资料',
                  style: TextStyle(
                      fontSize: 13.5,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary)),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: _uploadBtn('+ 添加图片', Icons.image_outlined, _pickImages, p),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: _uploadBtn('+ 选择文件', Icons.upload_file_rounded, _pickFiles, p),
                  ),
                ],
              ),
              if (_images.isNotEmpty) ...[
                const SizedBox(height: 12),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: List.generate(_images.length, (i) {
                    final img = _images[i];
                    return Stack(
                      children: [
                        ClipRRect(
                          borderRadius: BorderRadius.circular(10),
                          child: Image.file(
                            File(img.path),
                            width: 68,
                            height: 68,
                            fit: BoxFit.cover,
                            errorBuilder: (_, __, ___) => Container(
                              width: 68,
                              height: 68,
                              color: p.bg,
                              alignment: Alignment.center,
                              child: Icon(Icons.broken_image_outlined,
                                  color: p.textMuted),
                            ),
                          ),
                        ),
                        Positioned(
                          right: 2,
                          top: 2,
                          child: GestureDetector(
                            onTap: () => setState(() => _images.removeAt(i)),
                            child: Container(
                              width: 18,
                              height: 18,
                              alignment: Alignment.center,
                              decoration: const BoxDecoration(
                                color: Colors.black54,
                                shape: BoxShape.circle,
                              ),
                              child: const Text('×',
                                  style: TextStyle(
                                      color: Colors.white,
                                      fontSize: 12,
                                      height: 1)),
                            ),
                          ),
                        ),
                      ],
                    );
                  }),
                ),
              ],
              if (_files.isNotEmpty) ...[
                const SizedBox(height: 12),
                ...List.generate(_files.length, (i) {
                  final f = _files[i];
                  return Container(
                    margin: const EdgeInsets.only(bottom: 8),
                    padding: const EdgeInsets.symmetric(
                        horizontal: 12, vertical: 9),
                    decoration: BoxDecoration(
                      color: p.bg,
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(color: p.line),
                    ),
                    child: Row(
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(f.name,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: TextStyle(
                                      fontSize: 13,
                                      fontWeight: FontWeight.w600,
                                      color: p.textPrimary)),
                              const SizedBox(height: 2),
                              Text(
                                '${f.sizeText}${f.readable ? ' · 可解析' : ' · 仅作标记'}${f.estChunks > 1 ? ' · 将分 ${f.estChunks} 段解析' : ''}',
                                style: TextStyle(
                                    fontSize: 11, color: p.textMuted),
                              ),
                            ],
                          ),
                        ),
                        GestureDetector(
                          onTap: () => setState(() => _files.removeAt(i)),
                          child: Text('移除',
                              style: TextStyle(
                                  fontSize: 12,
                                  fontWeight: FontWeight.w600,
                                  color: p.danger)),
                        ),
                      ],
                    ),
                  );
                }),
              ],
              const SizedBox(height: 12),
              Text('补充说明或粘贴文本',
                  style: TextStyle(
                      fontSize: 12.5,
                      fontWeight: FontWeight.w600,
                      color: p.textSecondary)),
              const SizedBox(height: 8),
              TextField(
                controller: _noteCtrl,
                maxLines: isWide ? 11 : 7,
                style: TextStyle(fontSize: 13.5, color: p.textPrimary),
                decoration: InputDecoration(
                  hintText: '可直接粘贴笔记/考点内容，或说明侧重的题型与难度',
                  filled: true,
                  fillColor: p.bg,
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                    borderSide: BorderSide(color: p.line),
                  ),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 14),
        MiniBtn(
          label: _generating
              ? '正在生成题库…'
              : (selectedList.length > 1 ? '多模型汇总生成' : '开始自动生成'),
          palette: p,
          primary: true,
          padding: const EdgeInsets.symmetric(vertical: 14),
          onTap: _generating ? null : _startGenerate,
        ),
      ],
    );

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('自动生成题库')),
      body: Stack(
        children: [
          ListView(
            padding: const EdgeInsets.only(bottom: 36),
            children: [
              PageHead(
                palette: p,
                tag: '自己出题',
                title: '自动生成题库',
              ),
              Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 1040),
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        // 模型状态栏 .model-bar
                        GestureDetector(
                          onTap: () async {
                            await Navigator.push(
                              context,
                              MaterialPageRoute(
                                  builder: (_) => LlmSettingsScreen(state: s)),
                            );
                            if (mounted) setState(_syncProviders);
                          },
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                                horizontal: 14, vertical: 11),
                            decoration: BoxDecoration(
                              color: p.card,
                              borderRadius: BorderRadius.circular(14),
                              border: Border.all(
                                color: ready
                                    ? p.success.withValues(alpha: 0.45)
                                    : p.warning.withValues(alpha: 0.55),
                              ),
                            ),
                            child: Row(
                              children: [
                                Container(
                                  width: 8,
                                  height: 8,
                                  decoration: BoxDecoration(
                                    color: ready ? p.success : p.warning,
                                    shape: BoxShape.circle,
                                  ),
                                ),
                                const SizedBox(width: 8),
                                Expanded(
                                  child: Text(
                                    modelSummary,
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: TextStyle(
                                      fontSize: 13,
                                      fontWeight: FontWeight.w600,
                                      color: p.textPrimary,
                                    ),
                                  ),
                                ),
                                Text('设置 ›',
                                    style: TextStyle(
                                        fontSize: 12.5,
                                        fontWeight: FontWeight.w600,
                                        color: p.bar)),
                              ],
                            ),
                          ),
                        ),
                        const SizedBox(height: 12),
                        if (isWide)
                          Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Expanded(child: leftCol),
                              const SizedBox(width: 14),
                              Expanded(child: rightCol),
                            ],
                          )
                        else ...[
                          leftCol,
                          const SizedBox(height: 12),
                          rightCol,
                        ],
                      ],
                    ),
                  ),
                ),
              ),
            ],
          ),

          // 高颜值全屏 AI 生成等待进度界面（1:1 复刻小程序 .gen-overlay）
          if (_generating) _buildWaitingOverlay(p),
        ],
      ),
    );
  }

  Widget _buildWaitingOverlay(AppPalette p) {
    final tipIdx = (_elapsedSec ~/ 6) % _genTips.length;
    final steps = _buildSteps();
    final isDone = _stage == 'done';
    final surfaceMode = widget.state.settings.surfaceMode;
    final isLiquid = surfaceMode == 'liquid';
    final isFrosted = surfaceMode == 'frosted';
    final isGlass = isLiquid || isFrosted;
    final accentColor = isDone ? p.success : p.bar;
    final accentEnd = isDone
        ? Color.lerp(p.success, Colors.white, p.isDark ? 0.25 : 0.15)!
        : Color.lerp(p.bar, p.dot2, 0.52)!;

    final cardDecoration = isLiquid
        ? BoxDecoration(
            borderRadius: BorderRadius.circular(28),
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: p.isDark
                  ? [
                      Colors.white.withValues(alpha: 0.16),
                      p.card.withValues(alpha: 0.52),
                      accentColor.withValues(alpha: 0.14),
                    ]
                  : [
                      Colors.white.withValues(alpha: 0.86),
                      p.card.withValues(alpha: 0.58),
                      accentColor.withValues(alpha: 0.08),
                    ],
            ),
            border: Border.all(
              color: p.isDark
                  ? Colors.white.withValues(alpha: 0.26)
                  : Colors.white.withValues(alpha: 0.94),
              width: 1.35,
            ),
            boxShadow: [
              BoxShadow(
                color: accentColor.withValues(alpha: p.isDark ? 0.22 : 0.12),
                blurRadius: 38,
                offset: const Offset(0, 18),
              ),
              BoxShadow(
                color: Colors.black.withValues(alpha: p.isDark ? 0.42 : 0.10),
                blurRadius: 24,
                offset: const Offset(0, 8),
              ),
            ],
          )
        : isFrosted
            ? BoxDecoration(
                borderRadius: BorderRadius.circular(28),
                gradient: LinearGradient(
                  begin: Alignment.topLeft,
                  end: Alignment.bottomRight,
                  colors: p.isDark
                      ? [
                          Colors.white.withValues(alpha: 0.10),
                          p.card.withValues(alpha: 0.72),
                        ]
                      : [
                          Colors.white.withValues(alpha: 0.82),
                          p.card.withValues(alpha: 0.70),
                        ],
                ),
                border: Border.all(
                  color: p.isDark
                      ? Colors.white.withValues(alpha: 0.16)
                      : Colors.white.withValues(alpha: 0.80),
                  width: 1.1,
                ),
                boxShadow: [
                  BoxShadow(
                    color: Colors.black.withValues(alpha: p.isDark ? 0.36 : 0.10),
                    blurRadius: 32,
                    offset: const Offset(0, 14),
                  ),
                ],
              )
            : BoxDecoration(
                color: p.card,
                borderRadius: BorderRadius.circular(28),
                border: Border.all(color: p.line, width: 0.9),
                boxShadow: [
                  BoxShadow(
                    color: Colors.black.withValues(alpha: p.isDark ? 0.40 : 0.10),
                    blurRadius: 30,
                    offset: const Offset(0, 14),
                  ),
                ],
              );

    final innerTileColor = isLiquid
        ? (p.isDark
            ? Colors.white.withValues(alpha: 0.08)
            : Colors.white.withValues(alpha: 0.56))
        : isFrosted
            ? (p.isDark
                ? Colors.white.withValues(alpha: 0.06)
                : Colors.white.withValues(alpha: 0.48))
            : p.bg;
    final innerTileBorder = isGlass
        ? (p.isDark
            ? Colors.white.withValues(alpha: 0.14)
            : Colors.white.withValues(alpha: 0.75))
        : p.line.withValues(alpha: 0.75);

    return Positioned.fill(
      child: Material(
        color: Colors.transparent,
        child: BackdropFilter(
          filter: ImageFilter.blur(
            sigmaX: isLiquid ? 22 : (isFrosted ? 14 : 6),
            sigmaY: isLiquid ? 22 : (isFrosted ? 14 : 6),
          ),
          child: Container(
            color: (p.isDark ? const Color(0xFF0A0F18) : const Color(0xFFF1F5FA))
                .withValues(alpha: isLiquid ? 0.58 : (isFrosted ? 0.72 : 0.92)),
            child: SafeArea(
              child: Stack(
                children: [
                  // 柔和极光背景球（让玻璃与磨砂折射更通透）
                  AnimatedBuilder(
                    animation: _spinCtrl,
                    builder: (_, __) {
                      final wave = math.sin(_spinCtrl.value * 2 * math.pi);
                      return Stack(
                        children: [
                          Positioned(
                            top: -40 + wave * 18,
                            right: -40 - wave * 12,
                            child: Container(
                              width: 260,
                              height: 260,
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: RadialGradient(
                                  colors: [
                                    accentColor.withValues(
                                        alpha: isLiquid ? 0.34 : (p.isDark ? 0.24 : 0.18)),
                                    Colors.transparent,
                                  ],
                                ),
                              ),
                            ),
                          ),
                          Positioned(
                            bottom: -55 - wave * 16,
                            left: -50 + wave * 14,
                            child: Container(
                              width: 260,
                              height: 260,
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: RadialGradient(
                                  colors: [
                                    p.dot2.withValues(
                                        alpha: isLiquid ? 0.30 : (p.isDark ? 0.22 : 0.16)),
                                    Colors.transparent,
                                  ],
                                ),
                              ),
                            ),
                          ),
                        ],
                      );
                    },
                  ),
                  Center(
                    child: SingleChildScrollView(
                      padding: const EdgeInsets.symmetric(horizontal: 22, vertical: 20),
                      child: ConstrainedBox(
                        constraints: const BoxConstraints(maxWidth: 420),
                        child: ClipRRect(
                          borderRadius: BorderRadius.circular(28),
                          child: BackdropFilter(
                            filter: ImageFilter.blur(
                              sigmaX: isLiquid ? 28 : (isFrosted ? 18 : 0),
                              sigmaY: isLiquid ? 28 : (isFrosted ? 18 : 0),
                            ),
                            child: Container(
                              padding: const EdgeInsets.fromLTRB(22, 26, 22, 22),
                              decoration: cardDecoration,
                              child: Column(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  // 随磨砂 / 液态玻璃变化的百分比能量环
                                  SizedBox(
                                    width: 138,
                                    height: 138,
                                    child: Stack(
                                      alignment: Alignment.center,
                                      children: [
                                        // 渐变进度环 + 光晕端点
                                        RepaintBoundary(
                                          child: AnimatedBuilder(
                                          animation: _spinCtrl,
                                          builder: (_, __) => CustomPaint(
                                            size: const Size(138, 138),
                                            painter: _OrbRingPainter(
                                              startColor: accentColor,
                                              endColor: accentEnd,
                                              trackColor: isGlass
                                                  ? (p.isDark
                                                      ? Colors.white.withValues(alpha: 0.12)
                                                      : accentColor.withValues(alpha: 0.12))
                                                  : p.line.withValues(alpha: 0.55),
                                              progress: (_progress / 100.0).clamp(0.0, 1.0),
                                              spinPhase: isDone ? 0 : _spinCtrl.value,
                                              surfaceMode: surfaceMode,
                                              isDark: p.isDark,
                                              ),
                                        ),
                                          ),
                                        ),
                                        // 中央材质徽章圆盘
                                        Container(
                                          width: 94,
                                          height: 94,
                                          decoration: BoxDecoration(
                                            shape: BoxShape.circle,
                                            gradient: isLiquid
                                                ? LinearGradient(
                                                    begin: Alignment.topLeft,
                                                    end: Alignment.bottomRight,
                                                    colors: p.isDark
                                                        ? [
                                                            Colors.white.withValues(alpha: 0.22),
                                                            p.card.withValues(alpha: 0.55),
                                                            accentColor.withValues(alpha: 0.18),
                                                          ]
                                                        : [
                                                            Colors.white.withValues(alpha: 0.94),
                                                            Colors.white.withValues(alpha: 0.56),
                                                            accentColor.withValues(alpha: 0.08),
                                                          ],
                                                  )
                                                : isFrosted
                                                    ? LinearGradient(
                                                        begin: Alignment.topLeft,
                                                        end: Alignment.bottomRight,
                                                        colors: p.isDark
                                                            ? [
                                                                Colors.white.withValues(alpha: 0.12),
                                                                p.card.withValues(alpha: 0.72),
                                                              ]
                                                            : [
                                                                Colors.white.withValues(alpha: 0.88),
                                                                p.bg.withValues(alpha: 0.65),
                                                              ],
                                                      )
                                                    : null,
                                            color: isGlass
                                                ? null
                                                : Color.alphaBlend(
                                                    accentColor.withValues(alpha: 0.05),
                                                    p.card,
                                                  ),
                                            border: Border.all(
                                              color: isLiquid
                                                  ? Colors.white.withValues(
                                                      alpha: p.isDark ? 0.34 : 0.95)
                                                  : isFrosted
                                                      ? Colors.white.withValues(
                                                          alpha: p.isDark ? 0.18 : 0.82)
                                                      : p.line.withValues(alpha: 0.65),
                                              width: isLiquid ? 1.4 : 0.9,
                                            ),
                                            boxShadow: [
                                              BoxShadow(
                                                color: accentColor.withValues(
                                                    alpha: isLiquid ? 0.18 : 0.08),
                                                blurRadius: isLiquid ? 22 : 12,
                                                offset: const Offset(0, 6),
                                              ),
                                            ],
                                          ),
                                          child: Column(
                                            mainAxisAlignment: MainAxisAlignment.center,
                                            children: [
                                              Row(
                                                mainAxisSize: MainAxisSize.min,
                                                crossAxisAlignment:
                                                    CrossAxisAlignment.baseline,
                                                textBaseline: TextBaseline.alphabetic,
                                                children: [
                                                  Text(
                                                    '$_progress',
                                                    style: TextStyle(
                                                      fontSize: 33,
                                                      fontWeight: FontWeight.w800,
                                                      height: 1.0,
                                                      letterSpacing: -0.8,
                                                      color: isDone
                                                          ? p.success
                                                          : p.textPrimary,
                                                      fontFeatures: const [
                                                        FontFeature.tabularFigures()
                                                      ],
                                                    ),
                                                  ),
                                                  const SizedBox(width: 1),
                                                  Text(
                                                    '%',
                                                    style: TextStyle(
                                                      fontSize: 13.5,
                                                      fontWeight: FontWeight.w700,
                                                      color: accentColor,
                                                    ),
                                                  ),
                                                ],
                                              ),
                                              const SizedBox(height: 4),
                                              Row(
                                                mainAxisSize: MainAxisSize.min,
                                                children: [
                                                  Container(
                                                    width: 5,
                                                    height: 5,
                                                    decoration: BoxDecoration(
                                                      shape: BoxShape.circle,
                                                      color: accentColor,
                                                    ),
                                                  ),
                                                  const SizedBox(width: 4),
                                                  Text(
                                                    isDone ? '已完成' : '生成中',
                                                    style: TextStyle(
                                                      fontSize: 11.0,
                                                      fontWeight: FontWeight.w600,
                                                      color: p.textMuted,
                                                    ),
                                                  ),
                                                ],
                                              ),
                                            ],
                                          ),
                                        ),
                                      ],
                                    ),
                                  ),
                                  const SizedBox(height: 18),

                                  // 主标题 + 跳动三点
                                  Row(
                                    mainAxisAlignment: MainAxisAlignment.center,
                                    children: [
                                      Flexible(
                                        child: Text(
                                          _genTitle,
                                          textAlign: TextAlign.center,
                                          style: TextStyle(
                                            fontSize: 18,
                                            fontWeight: FontWeight.w800,
                                            color: p.textPrimary,
                                          ),
                                        ),
                                      ),

                                    ],
                                  ),
                                  const SizedBox(height: 8),
                                  // 当前模型胶囊标签
                                  Container(
                                    padding: const EdgeInsets.symmetric(
                                        horizontal: 11, vertical: 4),
                                    decoration: BoxDecoration(
                                      color: accentColor.withValues(
                                          alpha: isLiquid ? 0.14 : 0.10),
                                      borderRadius: BorderRadius.circular(999),
                                      border: Border.all(
                                        color: accentColor.withValues(alpha: 0.22),
                                        width: 0.8,
                                      ),
                                    ),
                                    child: Text(
                                      _genDetail,
                                      textAlign: TextAlign.center,
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: TextStyle(
                                        fontSize: 11.5,
                                        fontWeight: FontWeight.w600,
                                        color: p.textSecondary,
                                      ),
                                    ),
                                  ),
                                  const SizedBox(height: 18),

                                  // 渐变进度条
                                  LayoutBuilder(
                                    builder: (ctx, box) {
                                      final ratio = (_progress / 100.0).clamp(0.0, 1.0);
                                      return Container(
                                        height: 8,
                                        width: box.maxWidth,
                                        decoration: BoxDecoration(
                                          color: isGlass
                                              ? (p.isDark
                                                  ? Colors.white.withValues(alpha: 0.10)
                                                  : accentColor.withValues(alpha: 0.12))
                                              : p.line.withValues(alpha: 0.5),
                                          borderRadius: BorderRadius.circular(999),
                                        ),
                                        alignment: Alignment.centerLeft,
                                        child: AnimatedContainer(
                                          duration: const Duration(milliseconds: 260),
                                          curve: Curves.easeOutCubic,
                                          width: math.max(10.0, box.maxWidth * ratio),
                                          height: 8,
                                          decoration: BoxDecoration(
                                            borderRadius: BorderRadius.circular(999),
                                            gradient: LinearGradient(
                                              colors: [accentColor, accentEnd],
                                            ),
                                            boxShadow: [
                                              BoxShadow(
                                                color: accentColor.withValues(alpha: 0.35),
                                                blurRadius: 8,
                                                offset: const Offset(0, 2),
                                              ),
                                            ],
                                          ),
                                        ),
                                      );
                                    },
                                  ),
                                  const SizedBox(height: 14),

                                  // 三项独立材质指标卡片
                                  Row(
                                    children: [
                                      _overlayMetric('$_extractedCount', '已提取题', p,
                                          innerTileColor, innerTileBorder),
                                      const SizedBox(width: 8),
                                      _overlayMetric(
                                        _chunkTotal > 1
                                            ? '$_completedChunks/$_chunkTotal'
                                            : (_activeModel.isNotEmpty ? '解析中' : '准备中'),
                                        _chunkTotal > 1 ? '已完成段' : '处理模式',
                                        p,
                                        innerTileColor,
                                        innerTileBorder,
                                      ),
                                      const SizedBox(width: 8),
                                      _overlayMetric(_formatElapsed(_elapsedSec), '已用时', p,
                                          innerTileColor, innerTileBorder),
                                    ],
                                  ),

                                  // 多段芯片
                                  if (_chunkTotal > 1 && _segments.isNotEmpty) ...[
                                    const SizedBox(height: 12),
                                    Wrap(
                                      spacing: 6,
                                      runSpacing: 6,
                                      alignment: WrapAlignment.center,
                                      children: _segments.map((seg) {
                                        Color c = p.textMuted;
                                        if (seg.status == 'done') c = p.success;
                                        if (seg.status == 'running') c = p.bar;
                                        if (seg.status == 'error') c = p.danger;
                                        return Container(
                                          padding: const EdgeInsets.symmetric(
                                              horizontal: 8, vertical: 3),
                                          decoration: BoxDecoration(
                                            color: c.withValues(alpha: 0.13),
                                            borderRadius: BorderRadius.circular(999),
                                            border: Border.all(
                                                color: c.withValues(alpha: 0.35)),
                                          ),
                                          child: Text(
                                            seg.status == 'done'
                                                ? '${seg.index} +${seg.count}'
                                                : '${seg.index}',
                                            style: TextStyle(
                                              fontSize: 11,
                                              fontWeight: FontWeight.w700,
                                              color: c,
                                            ),
                                          ),
                                        );
                                      }).toList(),
                                    ),
                                  ],
                                  const SizedBox(height: 14),

                                  // 四步垂直时间线（玻璃内嵌卡）
                                  Container(
                                    padding: const EdgeInsets.symmetric(
                                        horizontal: 14, vertical: 11),
                                    decoration: BoxDecoration(
                                      color: innerTileColor,
                                      borderRadius: BorderRadius.circular(18),
                                      border: Border.all(
                                          color: innerTileBorder, width: 0.85),
                                    ),
                                    child: Column(
                                      children: steps.map((st) {
                                        final done = st.$2 == 'done';
                                        final active = st.$2 == 'active';
                                        return Padding(
                                          padding:
                                              const EdgeInsets.symmetric(vertical: 5.5),
                                          child: Row(
                                            children: [
                                              Container(
                                                width: 20,
                                                height: 20,
                                                alignment: Alignment.center,
                                                decoration: BoxDecoration(
                                                  shape: BoxShape.circle,
                                                  color: done
                                                      ? p.success
                                                      : active
                                                          ? accentColor.withValues(
                                                              alpha: 0.16)
                                                          : p.line.withValues(alpha: 0.45),
                                                  border: active
                                                      ? Border.all(
                                                          color: accentColor, width: 1.6)
                                                      : null,
                                                  boxShadow: active || done
                                                      ? [
                                                          BoxShadow(
                                                            color: (done
                                                                    ? p.success
                                                                    : accentColor)
                                                                .withValues(alpha: 0.28),
                                                            blurRadius: 8,
                                                          ),
                                                        ]
                                                      : null,
                                                ),
                                                child: done
                                                    ? const Icon(Icons.check_rounded,
                                                        size: 12.5,
                                                        color: Colors.white)
                                                    : active
                                                        ? Container(
                                                            width: 7,
                                                            height: 7,
                                                            decoration: BoxDecoration(
                                                              color: accentColor,
                                                              shape: BoxShape.circle,
                                                            ),
                                                          )
                                                        : null,
                                              ),
                                              const SizedBox(width: 10),
                                              Expanded(
                                                child: Text(
                                                  st.$1,
                                                  style: TextStyle(
                                                    fontSize: 12.8,
                                                    fontWeight: active || done
                                                        ? FontWeight.w700
                                                        : FontWeight.w400,
                                                    color: done || active
                                                        ? p.textPrimary
                                                        : p.textMuted,
                                                  ),
                                                ),
                                              ),
                                              Text(
                                                done
                                                    ? '已完成'
                                                    : active
                                                        ? '进行中'
                                                        : '',
                                                style: TextStyle(
                                                  fontSize: 11,
                                                  fontWeight: FontWeight.w700,
                                                  color: done ? p.success : accentColor,
                                                ),
                                              ),
                                            ],
                                          ),
                                        );
                                      }).toList(),
                                    ),
                                  ),
                                  const SizedBox(height: 12),

                                  // 轮播提示
                                  Text(
                                    _genTips[tipIdx],
                                    textAlign: TextAlign.center,
                                    style: TextStyle(fontSize: 11.5, color: p.textMuted),
                                  ),
                                  if (!isDone) ...[
                                    const SizedBox(height: 14),
                                    GestureDetector(
                                      onTap: _cancelling ? null : _confirmCancel,
                                      child: Container(
                                        padding: const EdgeInsets.symmetric(
                                            horizontal: 24, vertical: 10),
                                        decoration: BoxDecoration(
                                          color: innerTileColor,
                                          borderRadius: BorderRadius.circular(999),
                                          border: Border.all(color: innerTileBorder),
                                        ),
                                        child: Text(
                                          _cancelling ? '正在取消…' : '取消生成',
                                          style: TextStyle(
                                            fontSize: 13,
                                            fontWeight: FontWeight.w700,
                                            color: p.textSecondary,
                                          ),
                                        ),
                                      ),
                                    ),
                                  ],
                                  if (isDone) ...[
                                    const SizedBox(height: 16),
                                    Row(
                                      children: [
                                        Expanded(
                                          child: GestureDetector(
                                            onTap: () {
                                              widget.state.bgGenTask.reset();
                                              widget.state.notifyBgGenChanged();
                                              setState(() => _generating = false);
                                            },
                                            child: Container(
                                              padding: const EdgeInsets.symmetric(vertical: 11),
                                              alignment: Alignment.center,
                                              decoration: BoxDecoration(
                                                color: innerTileColor,
                                                borderRadius: BorderRadius.circular(999),
                                                border: Border.all(color: innerTileBorder),
                                              ),
                                              child: Text(
                                                '留在当前',
                                                style: TextStyle(
                                                  fontSize: 13,
                                                  fontWeight: FontWeight.w700,
                                                  color: p.textSecondary,
                                                ),
                                              ),
                                            ),
                                          ),
                                        ),
                                        const SizedBox(width: 10),
                                        Expanded(
                                          child: GestureDetector(
                                            onTap: () {
                                              widget.state.bgGenTask.reset();
                                              widget.state.notifyBgGenChanged();
                                              Navigator.of(context).popUntil((route) => route.isFirst);
                                            },
                                            child: Container(
                                              padding: const EdgeInsets.symmetric(vertical: 11),
                                              alignment: Alignment.center,
                                              decoration: BoxDecoration(
                                                color: accentColor,
                                                borderRadius: BorderRadius.circular(999),
                                              ),
                                              child: Text(
                                                '返回首页',
                                                style: TextStyle(
                                                  fontSize: 13,
                                                  fontWeight: FontWeight.w700,
                                                  color: onBarColor(p),
                                                ),
                                              ),
                                            ),
                                          ),
                                        ),
                                      ],
                                    ),
                                  ],
                                ],
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  List<(String, String)> _buildSteps() {
    int idx = 0;
    if (_stage == 'done') {
      idx = 4;
    } else if (_stage == 'saving') {
      idx = 3;
    } else if (_stage == 'merging') {
      idx = 2;
    } else if (_stage == 'analyzing') {
      idx = 1;
    }
    final isMulti = _chunkTotal > 1;
    final defs = [
      isMulti ? '读取并智能拆分资料' : '读取并准备学习资料',
      isMulti ? '逐段深度解析出题' : '模型深度解析出题',
      '去重汇总与解析校对',
      '写入本地新题库',
    ];
    return List.generate(defs.length, (i) {
      final st = i < idx ? 'done' : (i == idx ? 'active' : 'pending');
      return (defs[i], st);
    });
  }

  Widget _overlayMetric(
    String val,
    String label,
    AppPalette p,
    Color bgColor,
    Color borderColor,
  ) {
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 6),
        decoration: BoxDecoration(
          color: bgColor,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(color: borderColor, width: 0.8),
        ),
        child: Column(
          children: [
            Text(
              val,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                fontSize: 15,
                fontWeight: FontWeight.w800,
                color: p.textPrimary,
                fontFeatures: const [FontFeature.tabularFigures()],
              ),
            ),
            const SizedBox(height: 2),
            Text(
              label,
              style: TextStyle(fontSize: 11.0, color: p.textMuted),
            ),
          ],
        ),
      ),
    );
  }

  Widget _chip(String label, bool active, VoidCallback onTap, AppPalette p) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
        decoration: BoxDecoration(
          color: active ? p.bar : p.bg,
          borderRadius: BorderRadius.circular(999),
          border: Border.all(color: active ? p.bar : p.line),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 12,
            fontWeight: FontWeight.w600,
            color: active
                ? (p.isDark && p.key == 'obsidian'
                    ? const Color(0xFF0C0D10)
                    : Colors.white)
                : p.textSecondary,
          ),
        ),
      ),
    );
  }

  Widget _uploadBtn(String label, IconData icon, VoidCallback onTap, AppPalette p) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 11),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: p.bg,
          borderRadius: BorderRadius.circular(12),
          border: Border.all(color: p.line),
        ),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Icon(icon, size: 17, color: p.bar),
            const SizedBox(width: 6),
            Text(label,
                style: TextStyle(
                    fontSize: 13,
                    fontWeight: FontWeight.w600,
                    color: p.textPrimary)),
          ],
        ),
      ),
    );
  }

  Future<void> _pickImages() async {
    final remain = 9 - _images.length;
    if (remain <= 0) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('最多添加 9 张图片')),
      );
      return;
    }
    final res = await FilePicker.platform.pickFiles(
      type: FileType.image,
      allowMultiple: true,
    );
    if (res == null) return;
    setState(() {
      for (final f in res.files.take(remain)) {
        if (f.path != null) {
          _images.add(_PickedImage(
            id: 'img_${DateTime.now().microsecondsSinceEpoch}_${f.name}',
            path: f.path!,
            name: f.name,
          ));
        }
      }
    });
  }

  Future<void> _pickFiles() async {
    final res = await FilePicker.platform.pickFiles(
      type: FileType.custom,
      allowedExtensions: ['docx', 'pdf', 'txt', 'md', 'csv', 'json'],
      allowMultiple: true,
    );
    if (res == null) return;
    for (final f in res.files) {
      if (f.path == null) continue;
      try {
        final bytes = await File(f.path!).readAsBytes();
        final sizeText = bytes.length < 1024
            ? '${bytes.length} B'
            : '${(bytes.length / 1024).toStringAsFixed(1)} KB';
        final doc = await DocImporterService.extractFromBytes(
          filename: f.name,
          bytes: bytes,
        );
        final text = doc.needsOcrFallback ? '' : doc.text;
        final chunks = text.isNotEmpty
            ? LlmClientService.splitTextIntoChunks(text).length
            : 1;
        setState(() {
          _files.add(_PickedFile(
            id: 'file_${DateTime.now().microsecondsSinceEpoch}_${f.name}',
            name: f.name,
            sizeText: sizeText,
            readable: text.isNotEmpty,
            estChunks: chunks,
            text: text,
          ));
          if (_titleCtrl.text.trim().isEmpty && doc.title.isNotEmpty) {
            _titleCtrl.text = doc.title;
          }
        });
      } catch (e) {
        if (mounted) {
          ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
            SnackBar(content: Text('解析 ${f.name} 失败：${formatUserError(e)}')),
          );
        }
      }
    }
  }

  Future<void> _confirmCancel() async {
    final ok = await showAppModal(
      context: context,
      palette: widget.state.palette,
      badgeText: '提示',
      title: '取消生成题库？',
      content: '当前未完成的解析进度将被停止。',
      confirmText: '确认取消',
      cancelText: '继续等待',
      danger: true,
    );
    if (ok == true && mounted) {
      _cancelled = true;
      widget.state.bgGenTask.cancelled = true;
      widget.state.bgGenTask.active = false;
      widget.state.notifyBgGenChanged();
      _timer?.cancel();
      setState(() {
        _cancelling = true;
        _generating = false;
      });
    }
  }

  Future<void> _startGenerate() async {
    final configured = widget.state.providers
        .where((p) => p.apiKey.trim().isNotEmpty)
        .toList();
    final allEntries = _expandModels(configured);
    final selectedEntries =
        allEntries.where((e) => _selectedModelKeys.contains(e.key)).toList();
    final selectedList = selectedEntries.map((e) => e.asProvider).toList();

    if (selectedList.isEmpty) {
      final go = await showAppModal(
        context: context,
        palette: widget.state.palette,
        title: '请先配置模型',
        content: '前往「AI 模型设置」填写 API Key。',
        confirmText: '去设置',
      );
      if (go == true && mounted) {
        await Navigator.push(
          context,
          MaterialPageRoute(builder: (_) => LlmSettingsScreen(state: widget.state)),
        );
        if (mounted) setState(_syncProviders);
      }
      return;
    }

    final title = _titleCtrl.text.trim();
    if (title.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先输入题库名称')),
      );
      return;
    }

    final parts = <String>[];
    for (final f in _files) {
      if (f.readable && f.text.isNotEmpty) {
        parts.add('【文件：${f.name}】\n${f.text}');
      } else {
        parts.add('【已提供文件：${f.name}】');
      }
    }
    final note = _noteCtrl.text.trim();
    if (note.isNotEmpty) parts.add('【补充说明 / 资料正文】\n$note');
    for (final img in _images) {
      parts.add('【已附加图片：${img.name}】');
    }
    final combined = parts.join('\n\n').trim();
    if (combined.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请至少提供图片、文件或资料正文')),
      );
      return;
    }

    final targetCount = (int.tryParse(_countCtrl.text.trim()) ?? 15).clamp(1, 200);
    final estChunks = LlmClientService.estimateBatchCount(combined, targetCount);
    final master = selectedEntries
        .firstWhere(
          (e) => e.key == _masterModelKey,
          orElse: () => selectedEntries.first,
        )
        .asProvider;

    widget.state.bgGenTask
      ..reset()
      ..active = true
      ..screenVisible = true;
    widget.state.notifyBgGenChanged();
    setState(() {
      _generating = true;
      _cancelled = false;
      _cancelling = false;
      _progress = 6;
      _targetCeil = estChunks > 1 ? 16 : 78;
      _stage = estChunks > 1 ? 'splitting' : 'preparing';
      _genTitle = estChunks > 1 ? '正在拆分长资料' : '正在准备学习资料';
      _genDetail = estChunks > 1
          ? '预计拆分为 $estChunks 段，逐段解析并汇总'
          : (selectedList.length > 1
              ? '已调度 ${selectedList.length} 个模型协同分析'
              : '正在连接模型服务');
      _chunkTotal = estChunks;
      _completedChunks = 0;
      _extractedCount = 0;
      _segments = const [];
      _activeModel = selectedList.first.model;
    });
    _startTimer();

    try {
      final attachedImageUris = <String>[];
      final attachedImageNames = <String>[];
      for (final img in _images) {
        try {
          final file = File(img.path);
          if (await file.exists()) {
            final bytes = await file.readAsBytes();
            final dot = img.name.lastIndexOf('.');
            final ext = (dot >= 0 && dot + 1 < img.name.length)
                ? img.name.substring(dot + 1).toLowerCase()
                : 'jpg';
            final mime = ext == 'png'
                ? 'image/png'
                : (ext == 'webp' ? 'image/webp' : 'image/jpeg');
            attachedImageUris.add('data:$mime;base64,${base64Encode(bytes)}');
            attachedImageNames.add(img.name);
          }
        } catch (e) { debugPrint('[ai_generate_screen] $e'); }
      }

      if (_splitMultiBanks) {
        final splitHint = _splitHintCtrl.text.trim();
        setState(() {
          _progress = 6;
          _targetCeil = 14;
          _stage = 'splitting';
          _genTitle = '正在规划题库拆分';
          _genDetail = splitHint.isNotEmpty ? splitHint : '根据资料结构自动拆分为多个题库';
          _activeModel = master.model;
        });

        final plans = await _planMultiBanks(
          master: master,
          baseTitle: title,
          sourceText: combined,
          splitHint: splitHint,
          defaultCount: targetCount,
        );
        if (!mounted || _cancelled) return;

        // 创建题库集用于归类本次拆分生成的所有子题库
        String createdSetId = '';
        if (plans.length > 1) {
          final beforeIds = widget.state.bankSets.map((e) => e.id).toSet();
          await widget.state.addBankSet(title);
          for (final bs in widget.state.bankSets) {
            if (!beforeIds.contains(bs.id)) {
              createdSetId = bs.id;
              break;
            }
          }
        }

        final generatedBanks = <QuestionBank>[];
        int totalQ = 0;
        for (int i = 0; i < plans.length; i++) {
          if (!mounted || _cancelled) break;
          final plan = plans[i];
          final basePct = 14 + ((i / plans.length) * 78).round();
          final endPct = 14 + (((i + 1) / plans.length) * 78).round();
          final subSource = (plan.chunkText != null && plan.chunkText!.trim().isNotEmpty)
              ? plan.chunkText!.trim()
              : (plan.focus.trim().isNotEmpty
                  ? '【本次子题库聚焦范围】\n${plan.focus.trim()}\n\n$combined'
                  : combined);

          if (mounted) {
            setState(() {
              _stage = 'analyzing';
              _progress = math.max(_progress, basePct);
              _targetCeil = math.max(basePct + 2, endPct - 2);
              _chunkTotal = plans.length;
              _completedChunks = i;
              _genTitle = '正在生成（${i + 1}/${plans.length}）：${plan.title}';
              _genDetail = plan.focus.isNotEmpty ? plan.focus : '目标 ${plan.questionCount} 道题';
            });
          }

          final subBank = await LlmClientService.generateBankWithProgress(
            providers: selectedList,
            masterProvider: master,
            title: plan.title,
            targetCount: plan.questionCount,
            sourceText: subSource,
            allowedTypes: _selectedTypes.toList(),
            difficulty: _difficulty,
            autoChapter: _autoChapter,
            attachedImageDataUris: attachedImageUris,
            attachedImageNames: attachedImageNames,
            isCancelled: () => _cancelled || widget.state.bgGenTask.cancelled,
            onUsage: (prov, resp) => widget.state.logUsage(provider: prov, resp: resp),
            onProgress: (info) {
              final scaled = basePct +
                  ((info.progress.clamp(0, 100) / 100.0) * (endPct - basePct)).round();
              _progress = math.max(_progress, scaled.clamp(0, 95));
              _stage = info.stage;
              _genDetail = info.detail;
              _extractedCount = totalQ + info.extractedCount;
              _activeModel = info.activeModel;
              _syncToBgTask(notify: true);
              if (mounted) setState(() {});
            },
          );

          if (subBank.questions.isNotEmpty) {
            final saved = subBank.copyWith(
              title: plan.title,
              setId: createdSetId,
            );
            await widget.state.addOrUpdateBank(saved);
            generatedBanks.add(saved);
            totalQ += saved.questions.length;
            if (mounted) {
              setState(() {
                _completedChunks = i + 1;
                _extractedCount = totalQ;
              });
            }
          }
        }

        _timer?.cancel();
        if (generatedBanks.isEmpty) {
          widget.state.bgGenTask.reset();
          widget.state.notifyBgGenChanged();
          if (!mounted) return;
          setState(() => _generating = false);
          await showAppModal(
            context: context,
            palette: widget.state.palette,
            title: _cancelled ? '已取消生成' : '未识别到有效题目',
            content: _cancelled
                ? '本次尚未完成任何子题库。'
                : '请检查资料内容或拆分规则后重试。',
            showCancel: false,
          );
          return;
        }

        _progress = 100;
        _stage = 'done';
        _genTitle = _cancelled ? '已保留已完成子题库' : '全部子题库已就绪';
        _genDetail = '共生成 ${generatedBanks.length} 个题库，累计 $totalQ 道题';
        _extractedCount = totalQ;
        _syncToBgTask(notify: true);
        if (!mounted) return;
        setState(() {});
        final backHome = await showAppModal(
          context: context,
          palette: widget.state.palette,
          badgeText: '已保存',
          title: '已生成 ${generatedBanks.length} 个题库',
          content: createdSetId.isNotEmpty
              ? '共 $totalQ 道题，已归入题库集《$title》。'
              : '共 $totalQ 道题，已保存到首页题库列表。',
          confirmText: '返回首页',
          cancelText: '留在当前',
        );
        if (backHome == true && mounted) {
          widget.state.bgGenTask.reset();
          widget.state.notifyBgGenChanged();
          Navigator.of(context).popUntil((route) => route.isFirst);
        }
        return;
      }

      final bank = await LlmClientService.generateBankWithProgress(
        providers: selectedList,
        masterProvider: master,
        title: title,
        targetCount: targetCount,
        sourceText: combined,
        allowedTypes: _selectedTypes.toList(),
        difficulty: _difficulty,
        autoChapter: _autoChapter,
        attachedImageDataUris: attachedImageUris,
        attachedImageNames: attachedImageNames,
        isCancelled: () => _cancelled || widget.state.bgGenTask.cancelled,
        onUsage: (prov, resp) => widget.state.logUsage(provider: prov, resp: resp),
        onPartialBank: (partial) async {
          if (partial.questions.isNotEmpty) {
            await widget.state.addOrUpdateBank(partial);
          }
        },
        onProgress: (info) {
          _progress = math.max(_progress, info.progress.clamp(0, 99));
          _stage = info.stage;
          _genTitle = info.title;
          _genDetail = info.detail;
          _chunkTotal = info.chunkTotal;
          _completedChunks = info.completedChunks;
          _extractedCount = info.extractedCount;
          _segments = info.segments;
          _activeModel = info.activeModel;
          if (info.stage == 'analyzing' && info.chunkTotal > 0) {
            _targetCeil = math.max(
              _progress,
              10 + ((info.chunkIndex / info.chunkTotal) * 72).round() - 2,
            );
          } else if (info.stage == 'merging') {
            _targetCeil = 95;
          }
          _syncToBgTask(notify: true);
          if (mounted) setState(() {});
        },
      );

      if (_cancelled && bank.questions.isNotEmpty) {
        _timer?.cancel();
        widget.state.bgGenTask.reset();
        widget.state.notifyBgGenChanged();
        await widget.state.addOrUpdateBank(bank);
        if (!mounted) return;
        setState(() => _generating = false);
        final backHome = await showAppModal(
          context: context,
          palette: widget.state.palette,
          badgeText: '已保留进度',
          title: '已保存 ${bank.questions.length} 道题',
          content: '生成已取消，已完成部分已自动保存到《${bank.title}》。',
          confirmText: '返回首页',
          cancelText: '留在当前',
        );
        if (backHome == true && mounted) {
          Navigator.of(context).popUntil((route) => route.isFirst);
        }
        return;
      }

      if (_cancelled) {
        _timer?.cancel();
        widget.state.bgGenTask.reset();
        widget.state.notifyBgGenChanged();
        return;
      }
      if (bank.questions.isEmpty) {
        _timer?.cancel();
        widget.state.bgGenTask.reset();
        widget.state.notifyBgGenChanged();
        if (!mounted) return;
        setState(() => _generating = false);
        await showAppModal(
          context: context,
          palette: widget.state.palette,
          title: '未识别到有效题目',
          content: '请检查资料内容或模型返回后重试。',
          showCancel: false,
        );
        return;
      }

      _progress = 96;
      _stage = 'saving';
      _genTitle = '正在保存新题库';
      _genDetail = '整理题目编号与解析格式';
      _syncToBgTask(notify: true);
      if (mounted) setState(() {});
      await widget.state.addOrUpdateBank(bank);

      _timer?.cancel();
      _progress = 100;
      _stage = 'done';
      _genTitle = '题库已就绪';
      _genDetail = '共成功汇总 ${bank.questions.length} 道题';
      _extractedCount = bank.questions.length;
      _syncToBgTask(notify: true);
      if (!mounted) return;
      setState(() {});
      final backHome = await showAppModal(
        context: context,
        palette: widget.state.palette,
        badgeText: '已保存',
        title: '题库已生成',
        content: '《${bank.title}》共 ${bank.questions.length} 道题，已保存到首页题库列表。',
        confirmText: '返回首页',
        cancelText: '留在当前',
      );
      if (backHome == true && mounted) {
        widget.state.bgGenTask.reset();
        widget.state.notifyBgGenChanged();
        Navigator.of(context).popUntil((route) => route.isFirst);
      }
    } catch (e) {
      _timer?.cancel();
      widget.state.bgGenTask.reset();
      widget.state.notifyBgGenChanged();
      if (!mounted || _cancelled) return;
      setState(() => _generating = false);
      await showAppModal(
        context: context,
        palette: widget.state.palette,
        title: '生成失败',
        content: '$e',
        showCancel: false,
        danger: true,
      );
    }
  }

  Future<List<_SplitPlan>> _planMultiBanks({
    required LlmProvider master,
    required String baseTitle,
    required String sourceText,
    required String splitHint,
    required int defaultCount,
  }) async {
    final preview = sourceText.length > 6000
        ? '${sourceText.substring(0, 3000)}\n...（中间内容省略）...\n${sourceText.substring(sourceText.length - 2500)}'
        : sourceText;
    final sysPrompt =
        '你是学习资料拆分规划助手。请严格输出 JSON 数组，不要输出任何额外文字或 markdown 代码块。'
        '数组每个元素格式为：{"title":"子题库标题","focus":"该子题库聚焦的章节/知识点","questionCount":15}。'
        '至少 2 个、最多 8 个子题库，questionCount 介于 5 到 50。';
    final usrPrompt = [
      '主标题：$baseTitle',
      '用户拆分要求：${splitHint.isNotEmpty ? splitHint : "按单元、章节或核心知识点自动拆分"}',
      '单题库默认参考题量：$defaultCount',
      '资料节选：\n$preview',
    ].join('\n\n');

    try {
      final resp = await LlmClientService.chat(
        provider: master,
        systemPrompt: sysPrompt,
        userPrompt: usrPrompt,
        maxTokens: 1500,
      );
      widget.state.logUsage(provider: master, resp: resp);
      final raw = resp.text.trim();
      final sIdx = raw.indexOf('[');
      final eIdx = raw.lastIndexOf(']');
      if (sIdx >= 0 && eIdx > sIdx) {
        final decoded = jsonDecode(raw.substring(sIdx, eIdx + 1));
        if (decoded is List && decoded.isNotEmpty) {
          final list = <_SplitPlan>[];
          for (int i = 0; i < decoded.length && i < 8; i++) {
            final item = decoded[i];
            if (item is Map) {
              final t = (item['title'] ?? '').toString().trim();
              final f = (item['focus'] ?? '').toString().trim();
              final cRaw = item['questionCount'];
              final c = (cRaw is num ? cRaw.toInt() : int.tryParse('$cRaw') ?? defaultCount)
                  .clamp(5, 50);
              list.add(_SplitPlan(
                title: t.isNotEmpty ? t : '$baseTitle（${i + 1}）',
                focus: f,
                questionCount: c,
              ));
            }
          }
          if (list.isNotEmpty) return list;
        }
      }
    } catch (_) {
      // 规划失败时自动降级到本地章节/长度拆分
    }
    return _fallbackSplitPlan(
      baseTitle: baseTitle,
      sourceText: sourceText,
      defaultCount: defaultCount,
    );
  }

  List<_SplitPlan> _fallbackSplitPlan({
    required String baseTitle,
    required String sourceText,
    required int defaultCount,
  }) {
    final trimmed = sourceText.trim();
    if (trimmed.isEmpty) {
      return [
        _SplitPlan(title: '$baseTitle（上）', questionCount: defaultCount),
        _SplitPlan(title: '$baseTitle（下）', questionCount: defaultCount),
      ];
    }
    final headingReg = RegExp(
      r'^(?:第[一二三四五六七八九十百千万0-9]+[章节单元讲篇]|Chapter\s+\d+|#{1,2}\s+.+)',
      multiLine: true,
    );
    final matches = headingReg.allMatches(trimmed).toList();
    if (matches.length >= 2) {
      final sections = <_SplitPlan>[];
      for (int i = 0; i < matches.length && sections.length < 6; i++) {
        final start = matches[i].start;
        final end = i + 1 < matches.length ? matches[i + 1].start : trimmed.length;
        final chunk = trimmed.substring(start, end).trim();
        final heading = matches[i].group(0)?.replaceAll(RegExp(r'^#+\s*'), '').trim() ?? '';
        if (chunk.length >= 80) {
          sections.add(_SplitPlan(
            title: heading.isNotEmpty ? '$baseTitle·$heading' : '$baseTitle（${sections.length + 1}）',
            focus: heading,
            questionCount: defaultCount,
            chunkText: chunk,
          ));
        }
      }
      if (sections.length >= 2) return sections;
    }
    final parts = trimmed.length > 8000 ? 3 : 2;
    final step = (trimmed.length / parts).ceil();
    return List.generate(parts, (i) {
      final start = i * step;
      final end = math.min(trimmed.length, start + step);
      return _SplitPlan(
        title: '$baseTitle（第${i + 1}部分）',
        focus: '资料第 ${i + 1}/$parts 部分',
        questionCount: defaultCount,
        chunkText: trimmed.substring(start, end),
      );
    });
  }
}

class _OrbRingPainter extends CustomPainter {
  final Color startColor;
  final Color endColor;
  final Color trackColor;
  final double progress;
  final double spinPhase;
  final String surfaceMode;
  final bool isDark;

  const _OrbRingPainter({
    required this.startColor,
    required this.endColor,
    required this.trackColor,
    required this.progress,
    required this.spinPhase,
    required this.surfaceMode,
    required this.isDark,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final radius = size.width / 2 - 9;
    final rect = Rect.fromCircle(center: center, radius: radius);
    final isLiquid = surfaceMode == 'liquid';
    final isFrosted = surfaceMode == 'frosted';
    const strokeW = 8.5;

    // 外圈柔光轨道（磨砂/液态玻璃增强折射层次）
    if (isLiquid || isFrosted) {
      canvas.drawCircle(
        center,
        radius + 4,
        Paint()
          ..color = startColor.withValues(alpha: isLiquid ? 0.16 : 0.08)
          ..style = PaintingStyle.stroke
          ..strokeWidth = isLiquid ? 3.0 : 1.5
          ..maskFilter = MaskFilter.blur(BlurStyle.normal, isLiquid ? 7 : 4),
      );
    }

    // 底层环形轨道
    canvas.drawCircle(
      center,
      radius,
      Paint()
        ..color = trackColor
        ..style = PaintingStyle.stroke
        ..strokeWidth = strokeW,
    );

    // 渐变进度主弧
    final sweep = math.max(0.06, progress) * 2 * math.pi;
    final startAngle = -math.pi / 2;
    final arcPaint = Paint()
      ..shader = SweepGradient(
        startAngle: 0,
        endAngle: 2 * math.pi,
        colors: [startColor, endColor, startColor],
        stops: const [0.0, 0.55, 1.0],
        transform: GradientRotation(startAngle),
      ).createShader(rect)
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeW
      ..strokeCap = StrokeCap.round;

    // 进度弧投影光晕
    if (isLiquid || isFrosted) {
      canvas.drawArc(
        rect,
        startAngle,
        sweep,
        false,
        Paint()
          ..color = startColor.withValues(alpha: isLiquid ? 0.34 : 0.20)
          ..style = PaintingStyle.stroke
          ..strokeWidth = strokeW + 3
          ..strokeCap = StrokeCap.round
          ..maskFilter = MaskFilter.blur(BlurStyle.normal, isLiquid ? 6 : 4),
      );
    }

    canvas.drawArc(rect, startAngle, sweep, false, arcPaint);

    // 无拖尾简洁设计：仅保留圆角渐变主弧与末端珠点

    // 进度末端发光珠点
    final tipAngle = startAngle + sweep;
    final tip = Offset(
      center.dx + math.cos(tipAngle) * radius,
      center.dy + math.sin(tipAngle) * radius,
    );
    canvas.drawCircle(
      tip,
      isLiquid ? 7.5 : 6.0,
      Paint()
        ..color = endColor.withValues(alpha: isLiquid ? 0.42 : 0.28)
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 5),
    );
    canvas.drawCircle(
      tip,
      4.2,
      Paint()..color = Colors.white.withValues(alpha: 0.96),
    );
    canvas.drawCircle(
      tip,
      2.2,
      Paint()..color = startColor,
    );
  }

  @override
  bool shouldRepaint(covariant _OrbRingPainter old) =>
      old.progress != progress ||
      old.startColor != startColor ||
      old.endColor != endColor ||
      old.spinPhase != spinPhase ||
      old.surfaceMode != surfaceMode ||
      old.isDark != isDark;
}
