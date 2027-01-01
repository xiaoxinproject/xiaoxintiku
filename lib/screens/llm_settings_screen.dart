import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:intl/intl.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/models.dart';
import '../services/llm_client.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/forgetting_curve_chart.dart';
import '../widgets/mini_components.dart';

const String _kDefaultPromptPrefKey = 'xxt_default_ai_prompt_v1';

const String kDefaultAiSystemPrompt = '''你是「小新题库」专业出题与题库整理助手。请根据用户提供的资料、笔记或主题，生成严格合法的 JSON 格式题库，不要输出多余解释或 Markdown 代码块以外的文字。

【题库顶层结构】
{
  "title": "题库标题",
  "description": "题库简介",
  "questions": [
    {
      "type": "SINGLE_CHOICE | MULTIPLE_CHOICE | FILL_IN_THE_BLANK | SHORT_ANSWER",
      "stem": "题干内容",
      "options": ["选项A", "选项B", "选项C", "选项D"],
      "answerIndices": [0],
      "correctAnswers": ["标准答案"],
      "explanation": "解析说明"
    }
  ]
}''';

/// 1:1 复刻小程序 pages/llm-settings/llm-settings
/// 支持：多模型保存与切换、分模型单独定价、自动拉取悬浮窗搜索多选、删除自带提供商、提示词手动保存
class LlmSettingsScreen extends StatefulWidget {
  final AppState state;
  const LlmSettingsScreen({super.key, required this.state});

  @override
  State<LlmSettingsScreen> createState() => _LlmSettingsScreenState();
}

class _LlmSettingsScreenState extends State<LlmSettingsScreen> {
  String _balanceNote = '';
  bool _testing = false;
  bool _showForm = false;
  String? _editingId;

  LlmProtocol _formProtocol = LlmProtocol.openai;
  final _nameCtrl = TextEditingController();
  final _urlCtrl = TextEditingController();
  final _keyCtrl = TextEditingController();
  final _manualModelCtrl = TextEditingController();
  final _inPriceCtrl = TextEditingController();
  final _cacheHitCtrl = TextEditingController();
  final _cacheMissCtrl = TextEditingController();
  final _promptCtrl = TextEditingController(text: kDefaultAiSystemPrompt);

  bool _showApiKey = false;
  bool _fetchingModels = false;
  final List<String> _selectedModels = [];
  String _activeFormModel = '';
  // '' 表示编辑「默认价格」，否则编辑指定模型的价格
  String _priceTargetModel = '';
  double _defaultInPrice = 0;
  double _defaultCacheHitPrice = 0;
  double _defaultCacheMissPrice = 0;
  final Map<String, Map<String, double>> _modelPrices = {};
  String _formEffort = '';

  @override
  void initState() {
    super.initState();
    _loadSavedPrompt();
    if (widget.state.providers.isEmpty) {
      _showForm = true;
    }
  }

  @override
  void dispose() {
    _nameCtrl.dispose();
    _urlCtrl.dispose();
    _keyCtrl.dispose();
    _manualModelCtrl.dispose();
    _inPriceCtrl.dispose();
    _cacheHitCtrl.dispose();
    _cacheMissCtrl.dispose();
    _promptCtrl.dispose();
    super.dispose();
  }

  Future<void> _loadSavedPrompt() async {
    final prefs = await SharedPreferences.getInstance();
    final saved = prefs.getString(_kDefaultPromptPrefKey);
    if (saved != null && saved.trim().isNotEmpty && mounted) {
      setState(() => _promptCtrl.text = saved);
    }
  }

  Future<void> _savePrompt({bool showToast = false}) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_kDefaultPromptPrefKey, _promptCtrl.text);
    if (showToast && mounted) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('默认提示词已保存')),
      );
    }
  }

  void _syncPriceControllersToTarget() {
    if (_priceTargetModel.isEmpty) {
      _inPriceCtrl.text = _defaultInPrice > 0 ? '$_defaultInPrice' : '';
      _cacheHitCtrl.text =
          _defaultCacheHitPrice > 0 ? '$_defaultCacheHitPrice' : '';
      _cacheMissCtrl.text =
          _defaultCacheMissPrice > 0 ? '$_defaultCacheMissPrice' : '';
    } else {
      final m = _modelPrices[_priceTargetModel];
      final inp = m?['input'] ?? 0;
      final hit = m?['cacheRead'] ?? 0;
      final out = m?['output'] ?? 0;
      _inPriceCtrl.text = inp > 0 ? '$inp' : '';
      _cacheHitCtrl.text = hit > 0 ? '$hit' : '';
      _cacheMissCtrl.text = out > 0 ? '$out' : '';
    }
  }

  void _commitCurrentPriceInputs() {
    final inp = double.tryParse(_inPriceCtrl.text.trim()) ?? 0;
    final hit = double.tryParse(_cacheHitCtrl.text.trim()) ?? 0;
    final out = double.tryParse(_cacheMissCtrl.text.trim()) ?? 0;
    if (_priceTargetModel.isEmpty) {
      _defaultInPrice = inp;
      _defaultCacheHitPrice = hit;
      _defaultCacheMissPrice = out;
    } else {
      if (inp == 0 && hit == 0 && out == 0) {
        _modelPrices.remove(_priceTargetModel);
      } else {
        _modelPrices[_priceTargetModel] = {
          'input': inp,
          'cacheRead': hit,
          'output': out,
        };
      }
    }
  }

  void _switchPriceTarget(String nextModel) {
    _commitCurrentPriceInputs();
    setState(() {
      _priceTargetModel = nextModel;
      _syncPriceControllersToTarget();
    });
  }

  void _openForm(LlmProvider? existing) {
    setState(() {
      _showForm = true;
      _editingId = existing?.id;
      _formProtocol = existing?.protocol ?? LlmProtocol.openai;
      _nameCtrl.text = existing?.name ?? '';
      _urlCtrl.text = existing?.baseUrl ?? '';
      _keyCtrl.text = existing?.apiKey ?? '';
      _manualModelCtrl.clear();
      _selectedModels
        ..clear()
        ..addAll(existing?.allModels ?? const []);
      _activeFormModel = existing?.model ??
          (_selectedModels.isNotEmpty ? _selectedModels.first : '');
      _defaultInPrice = existing?.inputPricePerMillion ?? 0;
      _defaultCacheHitPrice = existing?.cacheReadPricePerMillion ?? 0;
      _defaultCacheMissPrice = existing?.outputPricePerMillion ?? 0;
      _modelPrices.clear();
      if (existing != null) {
        existing.modelPrices.forEach((k, v) {
          _modelPrices[k] = Map<String, double>.from(v);
        });
      }
      _priceTargetModel = '';
      _syncPriceControllersToTarget();
      _formEffort = existing?.reasoningEffort ?? '';
      _showApiKey = false;
    });
  }

  void _addManualModel() {
    final m = _manualModelCtrl.text.trim();
    if (m.isEmpty) return;
    setState(() {
      if (!_selectedModels.contains(m)) _selectedModels.add(m);
      if (_activeFormModel.isEmpty) _activeFormModel = m;
      _manualModelCtrl.clear();
    });
  }

  Future<void> _fetchModels() async {
    final base = LlmClientService.normalizeBaseUrl(_urlCtrl.text);
    final key = _keyCtrl.text.trim();
    if (base.isEmpty || key.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先填写 Base URL 和 API Key')),
      );
      return;
    }
    setState(() => _fetchingModels = true);
    try {
      final uri = _formProtocol == LlmProtocol.gemini
          ? Uri.parse('$base/v1beta/models?key=$key')
          : Uri.parse('$base/models');
      final headers = <String, String>{
        if (_formProtocol == LlmProtocol.anthropic) ...{
          'x-api-key': key,
          'anthropic-version': '2023-06-01',
        } else if (_formProtocol != LlmProtocol.gemini)
          'Authorization': 'Bearer $key',
        'Accept': 'application/json',
      };
      final resp = await http
          .get(uri, headers: headers)
          .timeout(const Duration(seconds: 15));
      if (resp.statusCode >= 200 && resp.statusCode < 300) {
        final data = jsonDecode(resp.body);
        final fetched = <String>[];
        if (data is Map && data['data'] is List) {
          for (final item in data['data'] as List) {
            if (item is Map && item['id'] != null) {
              final id = item['id'].toString().trim();
              if (id.isNotEmpty && !fetched.contains(id)) fetched.add(id);
            }
          }
        } else if (data is Map && data['models'] is List) {
          for (final item in data['models'] as List) {
            if (item is Map && item['name'] != null) {
              final id =
                  item['name'].toString().replaceFirst('models/', '').trim();
              if (id.isNotEmpty && !fetched.contains(id)) fetched.add(id);
            }
          }
        }
        if (fetched.isNotEmpty && mounted) {
          await _showModelPickerSheet(fetched);
        } else if (mounted) {
          ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
            const SnackBar(content: Text('接口未返回模型列表，请手动添加')),
          );
        }
      } else {
        throw Exception('HTTP ${resp.statusCode}');
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(content: Text('拉取失败：${formatUserError(e)}')),
        );
      }
    } finally {
      if (mounted) setState(() => _fetchingModels = false);
    }
  }

  /// 二级悬浮窗口：可上下滑动、搜索、多选已拉取的模型列表
  Future<void> _showModelPickerSheet(List<String> available) async {
    final p = widget.state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    final chosen = Set<String>.from(_selectedModels);
    String keyword = '';

    final confirmed = await showModalBottomSheet<List<String>>(
      context: context,
      isScrollControlled: true,
      backgroundColor: p.card,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
      ),
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setLocal) {
          final q = keyword.trim().toLowerCase();
          final filtered = q.isEmpty
              ? available
              : available
                  .where((m) => m.toLowerCase().contains(q))
                  .toList();

          return Padding(
            padding: EdgeInsets.fromLTRB(
              18,
              16,
              18,
              MediaQuery.of(ctx).viewInsets.bottom + 18,
            ),
            child: SizedBox(
              height: MediaQuery.of(ctx).size.height * 0.72,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      Text(
                        '选择模型（${available.length}）',
                        style: TextStyle(
                          fontSize: 17,
                          fontWeight: FontWeight.w800,
                          color: p.textPrimary,
                        ),
                      ),
                      const Spacer(),
                      TextButton(
                        onPressed: () {
                          setLocal(() {
                            for (final m in filtered) {
                              chosen.add(m);
                            }
                          });
                        },
                        child: Text('全选', style: TextStyle(color: p.bar)),
                      ),
                      TextButton(
                        onPressed: () => setLocal(() => chosen.clear()),
                        child: Text('清空', style: TextStyle(color: p.textMuted)),
                      ),
                    ],
                  ),
                  const SizedBox(height: 8),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 14),
                    decoration: BoxDecoration(
                      color: softTint,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: TextField(
                      onChanged: (v) => setLocal(() => keyword = v),
                      style: TextStyle(fontSize: 14, color: p.textPrimary),
                      decoration: InputDecoration(
                        icon: Icon(Icons.search_rounded,
                            size: 19, color: p.textMuted),
                        hintText: '搜索模型名称…',
                        hintStyle:
                            TextStyle(fontSize: 13.5, color: p.textMuted),
                        border: InputBorder.none,
                      ),
                    ),
                  ),
                  const SizedBox(height: 10),
                  Expanded(
                    child: filtered.isEmpty
                        ? Center(
                            child: Text(
                              '没有匹配的模型',
                              style: TextStyle(color: p.textMuted),
                            ),
                          )
                        : ListView.builder(
                            itemCount: filtered.length,
                            itemBuilder: (_, idx) {
                              final m = filtered[idx];
                              final checked = chosen.contains(m);
                              return CheckboxListTile(
                                value: checked,
                                activeColor: p.bar,
                                dense: true,
                                title: Text(
                                  m,
                                  style: TextStyle(
                                    fontSize: 13.5,
                                    fontWeight: checked
                                        ? FontWeight.w700
                                        : FontWeight.w500,
                                    color: p.textPrimary,
                                  ),
                                ),
                                onChanged: (v) {
                                  setLocal(() {
                                    if (v == true) {
                                      chosen.add(m);
                                    } else {
                                      chosen.remove(m);
                                    }
                                  });
                                },
                              );
                            },
                          ),
                  ),
                  const SizedBox(height: 10),
                  Row(
                    children: [
                      Expanded(
                        child: MiniBtn(
                          label: '取消',
                          palette: p,
                          onTap: () => Navigator.pop(ctx),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        flex: 2,
                        child: MiniBtn(
                          label: '确认添加（已选 ${chosen.length}）',
                          palette: p,
                          primary: true,
                          onTap: () => Navigator.pop(ctx, chosen.toList()),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          );
        },
      ),
    );

    if (confirmed != null) {
      setState(() {
        _selectedModels
          ..clear()
          ..addAll(confirmed);
        if (_selectedModels.isNotEmpty &&
            !_selectedModels.contains(_activeFormModel)) {
          _activeFormModel = _selectedModels.first;
        }
        if (_priceTargetModel.isNotEmpty &&
            !_selectedModels.contains(_priceTargetModel)) {
          _priceTargetModel = '';
          _syncPriceControllersToTarget();
        }
      });
    }
  }

  Future<void> _saveFormProvider() async {
    _commitCurrentPriceInputs();
    final name = _nameCtrl.text.trim();
    final url = LlmClientService.normalizeBaseUrl(_urlCtrl.text);
    final manual = _manualModelCtrl.text.trim();
    if (manual.isNotEmpty && !_selectedModels.contains(manual)) {
      _selectedModels.add(manual);
    }
    if (url.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请填写 Base URL')),
      );
      return;
    }
    final primaryModel = _selectedModels.contains(_activeFormModel)
        ? _activeFormModel
        : (_selectedModels.isNotEmpty ? _selectedModels.first : 'default');
    final savedModels =
        _selectedModels.isEmpty ? [primaryModel] : [..._selectedModels];

    final cleanPrices = <String, Map<String, double>>{};
    _modelPrices.forEach((k, v) {
      if (savedModels.contains(k)) {
        cleanPrices[k] = Map<String, double>.from(v);
      }
    });

    final saved = LlmProvider(
      id: _editingId ?? 'llm_${DateTime.now().millisecondsSinceEpoch}',
      name: name.isEmpty ? _formProtocol.label : name,
      protocol: _formProtocol,
      baseUrl: url,
      apiKey: _keyCtrl.text.trim(),
      model: primaryModel,
      models: savedModels,
      modelPrices: cleanPrices,
      reasoningEffort: _formEffort,
      inputPricePerMillion: _defaultInPrice,
      cacheReadPricePerMillion: _defaultCacheHitPrice,
      outputPricePerMillion: _defaultCacheMissPrice,
    );

    final list = [...widget.state.providers];
    final idx = list.indexWhere((e) => e.id == saved.id);
    if (idx >= 0) {
      list[idx] = saved;
    } else {
      list.add(saved);
    }
    await widget.state.saveProviders(list, activeId: saved.id);
    if (mounted) {
      setState(() {
        _showForm = false;
        _editingId = null;
      });
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        SnackBar(
            content: Text('已保存「${saved.name}」（共 ${saved.allModels.length} 个模型）')),
      );
    }
  }

  Future<void> _deleteProvider(LlmProvider prov) async {
    final p = widget.state.palette;
    final ok = await showAppModal(
      context: context,
      palette: p,
      badgeText: '确认删除',
      title: '删除提供商「${prov.name}」？',
      content: '删除后将移除该提供商及其模型与价格配置。',
      confirmText: '删除',
      danger: true,
    );
    if (ok != true) return;
    final list = widget.state.providers.where((e) => e.id != prov.id).toList();
    final nextActive = list.isEmpty
        ? ''
        : (widget.state.settings.activeProviderId == prov.id
            ? list.first.id
            : widget.state.settings.activeProviderId);
    await widget.state.saveProviders(list, activeId: nextActive);
    if (mounted) {
      setState(() {
        if (_editingId == prov.id) {
          _showForm = false;
          _editingId = null;
        }
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final fmt = DateFormat('yyyy-MM-dd');
    final costByDay = <String, num>{};
    double totalCost = 0;
    int totalTokens = 0;
    for (final log in s.usageLogs) {
      final k = fmt.format(DateTime.fromMillisecondsSinceEpoch(log.timestamp));
      costByDay[k] = (costByDay[k] ?? 0) + log.costCny;
      totalCost += log.costCny;
      totalTokens += log.totalTokens;
    }
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    final pillTint = Color.alphaBlend(p.bar.withValues(alpha: 0.12), p.card);

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(
        title: const Text('AI 模型设置'),
        actions: [
          IconButton(
            icon: Icon(_showForm ? Icons.close_rounded : Icons.add_rounded),
            tooltip: _showForm ? '收起表单' : '新增提供商',
            onPressed: () {
              if (_showForm) {
                setState(() {
                  _showForm = false;
                  _editingId = null;
                });
              } else {
                _openForm(null);
              }
            },
          ),
        ],
      ),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 760),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 40),
            children: [
              // 已有提供商列表（含删除按钮，自带提供商也可删除）
              ...s.providers.map((prov) {
                final active = prov.id == s.settings.activeProviderId;
                return GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  margin: const EdgeInsets.only(bottom: 10),
                  borderRadius: BorderRadius.circular(18),
                  onTap: () async {
                    await s.saveProviders(s.providers, activeId: prov.id);
                    setState(() {});
                  },
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Icon(
                            active
                                ? Icons.radio_button_checked
                                : Icons.radio_button_off,
                            color: active ? p.bar : p.textMuted,
                            size: 20,
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text(
                              prov.name,
                              style: TextStyle(
                                fontSize: 15,
                                fontWeight: FontWeight.w700,
                                color: p.textPrimary,
                              ),
                            ),
                          ),
                          PillBadge(text: prov.protocol.label, color: p.bar),
                          IconButton(
                            icon: const Icon(Icons.edit_outlined, size: 19),
                            tooltip: '编辑',
                            visualDensity: VisualDensity.compact,
                            onPressed: () => _openForm(prov),
                          ),
                          IconButton(
                            icon: Icon(Icons.delete_outline_rounded,
                                size: 19, color: p.danger),
                            tooltip: '删除',
                            visualDensity: VisualDensity.compact,
                            onPressed: () => _deleteProvider(prov),
                          ),
                        ],
                      ),
                      const SizedBox(height: 4),
                      Text(
                        '默认模型：${prov.model}（共 ${prov.allModels.length} 个） · Key：${prov.apiKey.isEmpty ? '未填写' : '已配置'}',
                        style: TextStyle(fontSize: 12, color: p.textMuted),
                      ),
                      if (prov.allModels.length > 1) ...[
                        const SizedBox(height: 8),
                        Wrap(
                          spacing: 6,
                          runSpacing: 6,
                          children: prov.allModels.take(8).map((m) {
                            final isCur = m == prov.model;
                            return Container(
                              padding: const EdgeInsets.symmetric(
                                  horizontal: 8, vertical: 3),
                              decoration: BoxDecoration(
                                color: isCur ? p.bar : pillTint,
                                borderRadius: BorderRadius.circular(999),
                              ),
                              child: Text(
                                m,
                                style: TextStyle(
                                  fontSize: 11,
                                  fontWeight: FontWeight.w600,
                                  color: isCur ? onBarColor(p) : p.bar,
                                ),
                              ),
                            );
                          }).toList(),
                        ),
                      ],
                      const SizedBox(height: 10),
                      Row(
                        children: [
                          MiniBtn(
                            label: '测试连通性',
                            palette: p,
                            onTap: _testing ? null : () => _testProvider(prov),
                          ),
                          if (prov.baseUrl
                              .toLowerCase()
                              .contains('deepseek')) ...[
                            const SizedBox(width: 8),
                            MiniBtn(
                              label: '查余额',
                              palette: p,
                              onTap:
                                  _testing ? null : () => _checkBalance(prov),
                            ),
                          ],
                        ],
                      ),
                    ],
                  ),
                );
              }),

              if (_balanceNote.isNotEmpty) ...[
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  margin: const EdgeInsets.only(bottom: 12),
                  child: Text(
                    _balanceNote,
                    style: TextStyle(
                        color: p.success, fontWeight: FontWeight.w600),
                  ),
                ),
              ],

              if (_showForm) ...[
                _buildProviderFormCard(p, softTint, pillTint),
                const SizedBox(height: 14),
              ],

              // 默认提示词卡片（含显式「保存」与「恢复默认」按钮）
              GlassCard(
                palette: p,
                surfaceMode: s.settings.surfaceMode,
                borderRadius: BorderRadius.circular(20),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Row(
                      children: [
                        Text(
                          '默认提示词',
                          style: TextStyle(
                            fontSize: 16,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary,
                          ),
                        ),
                        const Spacer(),
                        GestureDetector(
                          onTap: () async {
                            setState(() =>
                                _promptCtrl.text = kDefaultAiSystemPrompt);
                            await _savePrompt();
                            if (mounted) {
                              ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                                const SnackBar(content: Text('已恢复默认提示词')),
                              );
                            }
                          },
                          child: Text(
                            '恢复默认',
                            style: TextStyle(
                              fontSize: 13.5,
                              fontWeight: FontWeight.w600,
                              color: p.textMuted,
                            ),
                          ),
                        ),
                        const SizedBox(width: 12),
                        GestureDetector(
                          onTap: () => _savePrompt(showToast: true),
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                                horizontal: 14, vertical: 6),
                            decoration: BoxDecoration(
                              color: p.bar,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: const Text(
                              '保存',
                              style: TextStyle(
                                fontSize: 12.5,
                                fontWeight: FontWeight.w700,
                                color: Colors.white,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 12),
                    Container(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 14, vertical: 10),
                      decoration: BoxDecoration(
                        color: softTint,
                        borderRadius: BorderRadius.circular(14),
                        border:
                            Border.all(color: p.bar.withValues(alpha: 0.14)),
                      ),
                      child: TextField(
                        controller: _promptCtrl,
                        minLines: 6,
                        maxLines: 12,
                        style: TextStyle(
                          fontSize: 13.5,
                          height: 1.55,
                          color: p.textPrimary,
                        ),
                        decoration: const InputDecoration(
                          border: InputBorder.none,
                          isDense: true,
                          contentPadding: EdgeInsets.zero,
                        ),
                      ),
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 14),
              GlassCard(
                palette: p,
                surfaceMode: s.settings.surfaceMode,
                borderRadius: BorderRadius.circular(18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      '近 12 周 API 花费热力图',
                      style: TextStyle(
                        fontSize: 14.5,
                        fontWeight: FontWeight.w700,
                        color: p.textPrimary,
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      '累计消耗 ${(totalTokens / 1000).toStringAsFixed(1)}k tokens · 估算 ¥${totalCost.toStringAsFixed(4)}',
                      style: TextStyle(fontSize: 12, color: p.textMuted),
                    ),
                    const SizedBox(height: 10),
                    StudyHeatmap(
                      data: costByDay,
                      baseColor: p.bar,
                      palette: p,
                      weeks: 12,
                      unit: '元',
                      isCurrency: true,
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
      ),
    );
  }

  Widget _buildProviderFormCard(
    AppPalette p,
    Color softTint,
    Color pillTint,
  ) {
    Widget fieldLabel(String text, {Widget? trailing}) => Padding(
          padding: const EdgeInsets.only(bottom: 7),
          child: Row(
            children: [
              Text(
                text,
                style: TextStyle(
                  fontSize: 13.5,
                  fontWeight: FontWeight.w600,
                  color: p.textSecondary,
                ),
              ),
              const Spacer(),
              if (trailing != null) trailing,
            ],
          ),
        );

    Widget tintedInput({
      required TextEditingController controller,
      required String hint,
      bool obscure = false,
      TextInputType? keyboardType,
    }) =>
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 2),
          decoration: BoxDecoration(
            color: softTint,
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: p.bar.withValues(alpha: 0.14)),
          ),
          child: TextField(
            controller: controller,
            obscureText: obscure,
            keyboardType: keyboardType,
            style: TextStyle(fontSize: 14, color: p.textPrimary),
            decoration: InputDecoration(
              hintText: hint,
              hintStyle: TextStyle(color: p.textMuted, fontSize: 13.5),
              border: InputBorder.none,
            ),
          ),
        );

    Widget segPill(String label, bool active, VoidCallback onTap) => Expanded(
          child: GestureDetector(
            onTap: onTap,
            child: Container(
              padding: const EdgeInsets.symmetric(vertical: 10),
              alignment: Alignment.center,
              decoration: BoxDecoration(
                color: active ? p.bar : pillTint,
                borderRadius: BorderRadius.circular(999),
              ),
              child: Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TextStyle(
                  fontSize: 13.5,
                  fontWeight: FontWeight.w600,
                  color: active ? onBarColor(p) : p.textSecondary,
                ),
              ),
            ),
          ),
        );

    return GlassCard(
      palette: p,
      surfaceMode: widget.state.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            _editingId == null ? '新增提供商' : '编辑提供商',
            style: TextStyle(
              fontSize: 16,
              fontWeight: FontWeight.w700,
              color: p.textPrimary,
            ),
          ),
          const SizedBox(height: 14),

          fieldLabel('兼容协议'),
          Row(
            children: [
              segPill(
                'OpenAI',
                _formProtocol == LlmProtocol.openai,
                () => setState(() => _formProtocol = LlmProtocol.openai),
              ),
              const SizedBox(width: 8),
              segPill(
                'Anthropic',
                _formProtocol == LlmProtocol.anthropic,
                () => setState(() => _formProtocol = LlmProtocol.anthropic),
              ),
              const SizedBox(width: 8),
              segPill(
                'Responses',
                _formProtocol == LlmProtocol.responses,
                () => setState(() => _formProtocol = LlmProtocol.responses),
              ),
              const SizedBox(width: 8),
              segPill(
                'Gemini',
                _formProtocol == LlmProtocol.gemini,
                () => setState(() => _formProtocol = LlmProtocol.gemini),
              ),
            ],
          ),
          const SizedBox(height: 14),

          fieldLabel('供应商名称'),
          tintedInput(
              controller: _nameCtrl, hint: '如 OpenAI、DeepSeek、Anthropic'),
          const SizedBox(height: 14),

          fieldLabel('Base URL'),
          tintedInput(
              controller: _urlCtrl, hint: '如 https://api.openai.com/v1'),
          const SizedBox(height: 14),

          fieldLabel(
            'API Key',
            trailing: GestureDetector(
              onTap: () => setState(() => _showApiKey = !_showApiKey),
              child: Text(
                _showApiKey ? '隐藏' : '显示',
                style: TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w600,
                  color: p.bar,
                ),
              ),
            ),
          ),
          tintedInput(
            controller: _keyCtrl,
            hint: '输入服务商 API Key',
            obscure: !_showApiKey,
          ),
          const SizedBox(height: 14),

          fieldLabel(
            '启用模型（已选 ${_selectedModels.length}）',
            trailing: GestureDetector(
              onTap: _fetchingModels ? null : _fetchModels,
              child: Text(
                _fetchingModels ? '拉取中…' : '自动拉取',
                style: TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w600,
                  color: p.bar,
                ),
              ),
            ),
          ),
          Row(
            children: [
              Expanded(
                child: tintedInput(
                  controller: _manualModelCtrl,
                  hint: '手动添加模型名',
                ),
              ),
              const SizedBox(width: 8),
              GestureDetector(
                onTap: _addManualModel,
                child: Container(
                  padding: const EdgeInsets.symmetric(
                      horizontal: 14, vertical: 13),
                  decoration: BoxDecoration(
                    color: pillTint,
                    borderRadius: BorderRadius.circular(14),
                  ),
                  child: Text(
                    '+ 添加',
                    style: TextStyle(
                      fontSize: 13.5,
                      fontWeight: FontWeight.w700,
                      color: p.bar,
                    ),
                  ),
                ),
              ),
            ],
          ),
          if (_selectedModels.isNotEmpty) ...[
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: _selectedModels.map((m) {
                final isDef = m == _activeFormModel;
                return InputChip(
                  label: Text(
                    isDef ? '$m · 默认' : m,
                    style: TextStyle(
                      fontSize: 12,
                      fontWeight: isDef ? FontWeight.w700 : FontWeight.w500,
                      color: isDef ? onBarColor(p) : p.bar,
                    ),
                  ),
                  backgroundColor: isDef ? p.bar : pillTint,
                  deleteIconColor: isDef ? onBarColor(p) : p.bar,
                  onPressed: () => setState(() => _activeFormModel = m),
                  onDeleted: () {
                    setState(() {
                      _selectedModels.remove(m);
                      _modelPrices.remove(m);
                      if (_activeFormModel == m) {
                        _activeFormModel = _selectedModels.isNotEmpty
                            ? _selectedModels.first
                            : '';
                      }
                      if (_priceTargetModel == m) {
                        _priceTargetModel = '';
                        _syncPriceControllersToTarget();
                      }
                    });
                  },
                  side: BorderSide.none,
                );
              }).toList(),
            ),
          ],
          const SizedBox(height: 16),

          // 模型价格（支持切换默认价格 / 每个已添加模型单独定价）
          Row(
            children: [
              Text(
                '模型价格（选填）',
                style: TextStyle(
                  fontSize: 14.5,
                  fontWeight: FontWeight.w700,
                  color: p.textPrimary,
                ),
              ),
              const Spacer(),
              Text(
                '每百万 Tokens',
                style: TextStyle(fontSize: 12, color: p.textMuted),
              ),
            ],
          ),
          const SizedBox(height: 8),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              children: [
                _priceTargetChip('默认价格', '', p, pillTint),
                ..._selectedModels
                    .map((m) => _priceTargetChip(m, m, p, pillTint)),
              ],
            ),
          ),
          const SizedBox(height: 6),
          Text(
            _priceTargetModel.isEmpty
                ? '未单独定价的模型都会使用此默认价格（每百万 Tokens）'
                : '正在编辑「$_priceTargetModel」专属价格（留空则回退默认价格）',
            style: TextStyle(fontSize: 11.5, color: p.textMuted),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('输入价格',
                        style: TextStyle(fontSize: 12, color: p.textMuted)),
                    const SizedBox(height: 5),
                    tintedInput(
                      controller: _inPriceCtrl,
                      hint: '未设置',
                      keyboardType:
                          const TextInputType.numberWithOptions(decimal: true),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('缓存命中',
                        style: TextStyle(fontSize: 12, color: p.textMuted)),
                    const SizedBox(height: 5),
                    tintedInput(
                      controller: _cacheHitCtrl,
                      hint: '未设置',
                      keyboardType:
                          const TextInputType.numberWithOptions(decimal: true),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('缓存未命中',
                        style: TextStyle(fontSize: 12, color: p.textMuted)),
                    const SizedBox(height: 5),
                    tintedInput(
                      controller: _cacheMissCtrl,
                      hint: '未设置',
                      keyboardType:
                          const TextInputType.numberWithOptions(decimal: true),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),

          fieldLabel('思考强度（默认）'),
          Row(
            children: [
              segPill('自动', _formEffort == '',
                  () => setState(() => _formEffort = '')),
              const SizedBox(width: 8),
              segPill('低', _formEffort == 'low',
                  () => setState(() => _formEffort = 'low')),
              const SizedBox(width: 8),
              segPill('中', _formEffort == 'medium',
                  () => setState(() => _formEffort = 'medium')),
              const SizedBox(width: 8),
              segPill('高', _formEffort == 'high',
                  () => setState(() => _formEffort = 'high')),
            ],
          ),
          const SizedBox(height: 18),

          GestureDetector(
            onTap: _saveFormProvider,
            child: Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(vertical: 14),
              alignment: Alignment.center,
              decoration: BoxDecoration(
                color: p.bar,
                borderRadius: BorderRadius.circular(999),
                boxShadow: [
                  BoxShadow(
                    color: p.bar.withValues(alpha: 0.28),
                    blurRadius: 12,
                    offset: const Offset(0, 4),
                  ),
                ],
              ),
              child: const Text(
                '保存提供商',
                style: TextStyle(
                  color: Colors.white,
                  fontSize: 15.5,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _priceTargetChip(
    String label,
    String modelKey,
    AppPalette p,
    Color pillTint,
  ) {
    final active = _priceTargetModel == modelKey;
    return GestureDetector(
      onTap: () => _switchPriceTarget(modelKey),
      child: Container(
        margin: const EdgeInsets.only(right: 8),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
        decoration: BoxDecoration(
          color: active ? p.bar : pillTint,
          borderRadius: BorderRadius.circular(999),
        ),
        child: Text(
          label,
          style: TextStyle(
            color: active ? onBarColor(p) : p.textSecondary,
            fontSize: 12.5,
            fontWeight: FontWeight.w600,
          ),
        ),
      ),
    );
  }

  Future<void> _testProvider(LlmProvider prov) async {
    setState(() => _testing = true);
    try {
      final msg = await LlmClientService.testConnection(prov);
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(content: Text('${prov.name} 测试成功：$msg')),
        );
      }
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(SnackBar(content: Text('测试失败：${formatUserError(e)}')));
      }
    } finally {
      if (mounted) setState(() => _testing = false);
    }
  }

  Future<void> _checkBalance(LlmProvider prov) async {
    setState(() => _testing = true);
    try {
      final bal = await LlmClientService.fetchDeepSeekBalance(prov);
      setState(() {
        _balanceNote =
            'DeepSeek 余额：${bal.totalBalance.toStringAsFixed(2)} ${bal.currency}（赠送 ${bal.grantedBalance.toStringAsFixed(2)} / 充值 ${bal.toppedUpBalance.toStringAsFixed(2)}）';
      });
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(SnackBar(content: Text('${formatUserError(e)}')));
      }
    } finally {
      if (mounted) setState(() => _testing = false);
    }
  }
}
