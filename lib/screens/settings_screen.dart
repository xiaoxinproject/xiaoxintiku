import 'dart:io';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:path_provider/path_provider.dart';
import 'package:flutter/services.dart';
import 'package:share_plus/share_plus.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../services/update_service.dart';
import 'package:intl/intl.dart';
import '../models/models.dart';
import '../services/bluetooth_share.dart';
import '../services/webdav_service.dart';
import '../services/xxt_archive.dart';
import '../services/home_widget_service.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import 'changelog_screen.dart';
import 'format_screen.dart';
import 'llm_settings_screen.dart';
import 'ocr_settings_screen.dart';

/// 1:1 复刻小程序 pages/settings/settings.wxml（迷你 UI 主题预览卡 + 材质分段 + 数据卡 + WebDAV + FSRS + 更新日志 + AI 设置）
class SettingsScreen extends StatefulWidget {
  final AppState state;
  const SettingsScreen({super.key, required this.state});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  bool _busy = false;
  bool _checkingUpdate = false;
  String _mirrorKey = 'direct';
  String _customMirror = '';

  @override
  void initState() {
    super.initState();
    _loadMirrorPref();
  }

  Future<void> _loadMirrorPref() async {
    final prefs = await SharedPreferences.getInstance();
    if (!mounted) return;
    setState(() {
      _mirrorKey = prefs.getString('xxt_update_mirror_key') ?? 'direct';
      _customMirror = prefs.getString('xxt_update_mirror_custom') ?? '';
    });
  }

  Future<void> _saveMirrorPref(String key, String custom) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString('xxt_update_mirror_key', key);
    await prefs.setString('xxt_update_mirror_custom', custom);
  }

  int _totalQuestions(AppState s) {
    int sum = 0;
    for (final b in s.banks) {
      sum += b.questions.length;
    }
    return sum;
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final mb = (s.storageBytes / (1024 * 1024)).toStringAsFixed(2);

    return Scaffold(
      backgroundColor: Colors.transparent,
      body: ListView(
        padding: EdgeInsets.only(
          top: MediaQuery.of(context).padding.top,
          bottom: 115,
        ),
        children: [
          PageHead(
            palette: p,
            tag: '设置',
            title: '偏好与信息',
          ),
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                // 主题风格（6套迷你 UI 预览卡 + 字体缩放 + 材质分段）
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('主题风格',
                          style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary)),
                      const SizedBox(height: 12),
                      GridView.count(
                        crossAxisCount: 3,
                        shrinkWrap: true,
                        physics: const NeverScrollableScrollPhysics(),
                        mainAxisSpacing: 8,
                        crossAxisSpacing: 8,
                        childAspectRatio: 0.96,
                        children: AppPalette.all
                            .map((pal) => MiniThemePreviewCard(
                                  preview: pal,
                                  selected: pal.key == s.settings.themeKey,
                                  onTap: () => s.updateSettings(
                                      s.settings.copyWith(themeKey: pal.key)),
                                ))
                            .toList(),
                      ),
                      const SizedBox(height: 16),
                      Row(
                        children: [
                          Text('字体大小',
                              style: TextStyle(
                                  fontSize: 13.5,
                                  fontWeight: FontWeight.w600,
                                  color: p.textPrimary)),
                          const Spacer(),
                          Text('${s.settings.fontScale}%',
                              style: TextStyle(
                                  fontWeight: FontWeight.w700, color: p.bar)),
                        ],
                      ),
                      SliderTheme(
                        data: SliderTheme.of(context).copyWith(
                          trackHeight: 5,
                          activeTrackColor: p.bar,
                          inactiveTrackColor: p.isDark
                              ? Colors.white.withValues(alpha: 0.28)
                              : Colors.black.withValues(alpha: 0.18),
                          thumbColor: p.bar,
                          overlayColor: p.bar.withValues(alpha: 0.16),
                          activeTickMarkColor: Colors.white.withValues(alpha: 0.65),
                          inactiveTickMarkColor: p.isDark
                              ? Colors.white.withValues(alpha: 0.35)
                              : Colors.black.withValues(alpha: 0.28),
                        ),
                        child: Slider(
                          min: 85,
                          max: 125,
                          divisions: 8,
                          value: s.settings.fontScale.toDouble(),
                          onChanged: (v) =>
                              s.updateSettings(s.settings.copyWith(fontScale: v.round())),
                        ),
                      ),
                      const SizedBox(height: 8),
                      Text('界面材质',
                          style: TextStyle(
                              fontSize: 13.5,
                              fontWeight: FontWeight.w600,
                              color: p.textPrimary)),
                      const SizedBox(height: 8),
                      Container(
                        padding: const EdgeInsets.all(3),
                        decoration: BoxDecoration(
                          color: p.bg,
                          borderRadius: BorderRadius.circular(12),
                          border: Border.all(color: p.line),
                        ),
                        child: Row(
                          children: SurfaceModeMeta.all.map((m) {
                            final active = s.settings.surfaceMode == m.key;
                            return Expanded(
                              child: GestureDetector(
                                onTap: () => s.updateSettings(
                                    s.settings.copyWith(surfaceMode: m.key)),
                                child: Container(
                                  padding: const EdgeInsets.symmetric(vertical: 8),
                                  alignment: Alignment.center,
                                  decoration: BoxDecoration(
                                    color: active ? p.card : Colors.transparent,
                                    borderRadius: BorderRadius.circular(9),
                                    boxShadow: active
                                        ? [
                                            BoxShadow(
                                              color: Colors.black.withValues(alpha: 0.06),
                                              blurRadius: 6,
                                              offset: const Offset(0, 2),
                                            ),
                                          ]
                                        : null,
                                  ),
                                  child: Text(
                                    m.label,
                                    style: TextStyle(
                                      fontSize: 12.5,
                                      fontWeight: active ? FontWeight.w700 : FontWeight.w500,
                                      color: active ? p.textPrimary : p.textMuted,
                                    ),
                                  ),
                                ),
                              ),
                            );
                          }).toList(),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 12),

                // 题库设置
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('题库设置',
                          style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary)),
                      const SizedBox(height: 4),
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        title: const Text('选项乱序',
                            style: TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
                        subtitle: Text('做题时随机打乱单选与多选的选项顺序',
                            style: TextStyle(fontSize: 12, color: p.textMuted)),
                        value: s.settings.shuffleOptions,
                        onChanged: (v) async {
                          await s.updateSettings(
                              s.settings.copyWith(shuffleOptions: v));
                          if (mounted) setState(() {});
                        },
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 12),

                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(18),
                  child: Row(
                    children: [
                      Expanded(
                        child: Text(
                          '微复习通知卡片',
                          style: TextStyle(
                            fontSize: 14.5,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary,
                          ),
                        ),
                      ),
                      MiniBtn(
                        label: '发送一条',
                        palette: p,
                        onTap: () async {
                          final ok = await HomeWidgetService.showMicroReviewNotification();
                          if (!context.mounted) return;
                          ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                            SnackBar(
                              content: Text(
                                ok ? '已发送到通知栏' : '请先允许通知权限或确保有单选题',
                              ),
                            ),
                          );
                        },
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 12),
                // 数据卡片（1:1 复刻小程序 settings.wxml）
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('数据',
                          style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary)),
                      const SizedBox(height: 10),
                      _infoLine('题库', '${s.banks.length} 个 · ${_totalQuestions(s)} 道题', p),
                      _infoLine('练习', '${s.records.length} 次', p),
                      _infoLine('错题', '${s.wrongItems.length} 道', p),
                      _infoLine('存储', '$mb MB', p),
                      const SizedBox(height: 12),
                      Row(
                        children: [
                          Expanded(
                            child: MiniBtn(
                              label: '使用帮助',
                              palette: p,
                              onTap: () => Navigator.push(
                                context,
                                MaterialPageRoute(builder: (_) => FormatScreen(state: s)),
                              ),
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: MiniBtn(
                              label: '清空错题本',
                              palette: p,
                              danger: true,
                              onTap: () async {
                                final ok = await showAppModal(
                                  context: context,
                                  palette: p,
                                  badgeText: '确认操作',
                                  title: '清空错题本？',
                                  content: '清空后无法恢复，建议先导出备份。',
                                  confirmText: '清空',
                                  danger: true,
                                );
                                if (ok == true) {
                                  await s.clearWrongItems();
                                }
                              },
                            ),
                          ),
                        ],
                      ),
                      const Divider(height: 22),
                      Text('备份与恢复',
                          style: TextStyle(fontSize: 12.5, color: p.textMuted)),
                      const SizedBox(height: 8),
                      Row(
                        children: [
                          Expanded(
                            child: MiniBtn(
                              label: '导出备份',
                              palette: p,
                              onTap: () async {
                                final bytes = XxtArchiveService.exportBackupV2(
                                  banks: s.banks,
                                  bankSets: s.bankSets,
                                  wrongItems: s.wrongItems,
                                  records: s.records,
                                );
                                await BluetoothShareService.shareBytes(
                                    bytes, 'xiaoxin_backup_v2.xxt');
                              },
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: MiniBtn(
                              label: '从备份恢复',
                              palette: p,
                              onTap: _pickAndImportBackup,
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 12),

                // WebDAV 云同步（已选定保留）
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('WebDAV 云同步',
                          style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary)),

                      const SizedBox(height: 10),
                      Row(
                        children: [
                          Expanded(
                            child: MiniBtn(
                              label: '配置',
                              palette: p,
                              onTap: _editWebDavDialog,
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: MiniBtn(
                              label: _busy ? '同步中…' : '上传备份',
                              palette: p,
                              primary: true,
                              onTap: _busy ? null : _doWebDavUpload,
                            ),
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: MiniBtn(
                              label: '恢复',
                              palette: p,
                              onTap: _busy ? null : _doWebDavRestore,
                            ),
                          ),
                        ],
                      ),
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        title: const Text('后台定期自动同步', style: TextStyle(fontSize: 13.5)),
                        subtitle: Text('每 ${s.settings.webDav.intervalHours} 小时联网自动备份',
                            style: const TextStyle(fontSize: 11.5)),
                        value: s.settings.webDav.autoSync,
                        onChanged: (v) async {
                          final next = s.settings.webDav.copyWith(autoSync: v);
                          await s.updateSettings(s.settings.copyWith(webDav: next));
                          try {
                            await WebDavService.scheduleAutoSync(next);
                          } catch (e) { debugPrint('[settings_screen] $e'); }
                        },
                      ),
                      if (s.settings.webDav.autoSync) ...[
                        const SizedBox(height: 4),
                        Wrap(
                          spacing: 8,
                          runSpacing: 8,
                          children: const [1, 6, 12, 24].map((h) {
                            final active = s.settings.webDav.intervalHours == h;
                            return GestureDetector(
                              onTap: () async {
                                final next = s.settings.webDav.copyWith(intervalHours: h);
                                await s.updateSettings(s.settings.copyWith(webDav: next));
                                try {
                                  await WebDavService.scheduleAutoSync(next);
                                } catch (e) { debugPrint('[settings_screen] $e'); }
                              },
                              child: Container(
                                padding: const EdgeInsets.symmetric(
                                    horizontal: 14, vertical: 7),
                                decoration: BoxDecoration(
                                  color: active
                                      ? p.bar
                                      : Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card),
                                  borderRadius: BorderRadius.circular(999),
                                ),
                                child: Text(
                                  '每 $h 小时',
                                  style: TextStyle(
                                    fontSize: 12.5,
                                    fontWeight: FontWeight.w700,
                                    color: active ? onBarColor(p) : p.textSecondary,
                                  ),
                                ),
                              ),
                            );
                          }).toList(),
                        ),
                      ],
                    ],
                  ),
                ),
                const SizedBox(height: 12),

                // FSRS 记忆调度设置
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(18),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('FSRS 记忆调度',
                          style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary)),
                      const SizedBox(height: 6),
                      Row(
                        children: [
                          Text('目标记忆保留率',
                              style: TextStyle(fontSize: 13, color: p.textSecondary)),
                          const Spacer(),
                          Text('${(s.settings.fsrs.desiredRetention * 100).round()}%',
                              style: TextStyle(fontWeight: FontWeight.w700, color: p.bar)),
                        ],
                      ),
                      SliderTheme(
                        data: SliderTheme.of(context).copyWith(
                          trackHeight: 5,
                          activeTrackColor: p.bar,
                          inactiveTrackColor: p.isDark
                              ? Colors.white.withValues(alpha: 0.28)
                              : Colors.black.withValues(alpha: 0.18),
                          thumbColor: p.bar,
                          overlayColor: p.bar.withValues(alpha: 0.16),
                          activeTickMarkColor: Colors.white.withValues(alpha: 0.65),
                          inactiveTickMarkColor: p.isDark
                              ? Colors.white.withValues(alpha: 0.35)
                              : Colors.black.withValues(alpha: 0.28),
                        ),
                        child: Slider(
                          min: 0.75,
                          max: 0.96,
                          divisions: 21,
                          value: s.settings.fsrs.desiredRetention,
                          onChanged: (v) => s.updateSettings(s.settings.copyWith(
                            fsrs: s.settings.fsrs.copyWith(desiredRetention: v),
                          )),
                        ),
                      ),
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: const Text('考前冲刺日期', style: TextStyle(fontSize: 13.5)),
                        subtitle: Text(
                          s.settings.fsrs.examDate.isEmpty
                              ? '未设置'
                              : s.settings.fsrs.examDate,
                        ),
                        trailing: TextButton(
                          child: const Text('选择日期'),
                          onPressed: () async {
                            final picked = await showDatePicker(
                              context: context,
                              initialDate: DateTime.now().add(const Duration(days: 30)),
                              firstDate: DateTime.now(),
                              lastDate: DateTime.now().add(const Duration(days: 730)),
                            );
                            if (picked != null) {
                              final fmt = DateFormat('yyyy-MM-dd').format(picked);
                              await s.updateSettings(s.settings.copyWith(
                                fsrs: s.settings.fsrs.copyWith(examDate: fmt),
                              ));
                            }
                          },
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 12),

                // 模型设置入口 + 更新日志入口
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(18),
                  padding: EdgeInsets.zero,
                  child: Column(
                    children: [
                      ListTile(
                        leading: Icon(Icons.auto_awesome_rounded, color: p.bar),
                        title: const Text('AI 模型设置',
                            style: TextStyle(fontWeight: FontWeight.w700)),
                        subtitle: Text('${s.activeProvider.name} · ${s.activeProvider.model}'),
                        trailing: Text('›', style: TextStyle(fontSize: 22, color: p.textMuted)),
                        onTap: () => Navigator.push(
                          context,
                          MaterialPageRoute(builder: (_) => LlmSettingsScreen(state: s)),
                        ),
                      ),
                      const Divider(height: 1),
                      ListTile(
                        leading: Icon(Icons.document_scanner_outlined, color: p.bar),
                        title: const Text('本地 OCR 识别引擎',
                            style: TextStyle(fontWeight: FontWeight.w700)),
                        subtitle: Text(s.settings.ocrEngine.label),
                        trailing: Text('›', style: TextStyle(fontSize: 22, color: p.textMuted)),
                        onTap: () async {
                          await Navigator.push(
                            context,
                            MaterialPageRoute(builder: (_) => OcrSettingsScreen(state: s)),
                          );
                          if (mounted) setState(() {});
                        },
                      ),
                      const Divider(height: 1),
                      ListTile(
                        leading: Icon(Icons.history_edu_outlined, color: p.bar),
                        title: const Text('更新日志',
                            style: TextStyle(fontWeight: FontWeight.w700)),
                        subtitle: const Text('当前版本 v$kCurrentAppVersion'),
                        trailing: Icon(Icons.chevron_right_rounded, color: p.bar),
                        onTap: () => Navigator.push(
                          context,
                          MaterialPageRoute(builder: (_) => ChangelogScreen(state: s)),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 12),

                // 关于应用（点击跳转浏览器打开 GitHub + App Logo + 分享项目链接 + 镜像检测更新）
                GlassCard(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  borderRadius: BorderRadius.circular(20),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      InkWell(
                        borderRadius: BorderRadius.circular(14),
                        onTap: () async {
                          await Clipboard.setData(
                              const ClipboardData(text: kGithubRepoUrl));
                          if (mounted) {
                            ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                              const SnackBar(
                                content: Text('已复制并准备打开 GitHub 项目主页'),
                              ),
                            );
                          }
                          await Share.share(
                            kGithubRepoUrl,
                            subject: '小新题库 GitHub 项目主页',
                          );
                        },
                        child: Padding(
                          padding: const EdgeInsets.symmetric(vertical: 4),
                          child: Row(
                            children: [
                              Container(
                                width: 42,
                                height: 42,
                                decoration: BoxDecoration(
                                  gradient: LinearGradient(
                                    begin: Alignment.topLeft,
                                    end: Alignment.bottomRight,
                                    colors: [
                                      Color.lerp(p.bar, Colors.black, 0.16)!,
                                      p.bar,
                                    ],
                                  ),
                                  borderRadius: BorderRadius.circular(12),
                                ),
                                padding: const EdgeInsets.all(7),
                                child: const BrandLogoMark(size: 26),
                              ),
                              const SizedBox(width: 12),
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(
                                      '关于应用',
                                      style: TextStyle(
                                        fontSize: 15.5,
                                        fontWeight: FontWeight.w700,
                                        color: p.textPrimary,
                                      ),
                                    ),
                                    const SizedBox(height: 2),
                                    Text(
                                      '小新题库 v$kCurrentAppVersion',
                                      style: TextStyle(
                                        fontSize: 12,
                                        color: p.textMuted,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                              Container(
                                width: 28,
                                height: 28,
                                decoration: BoxDecoration(
                                  color: Color.alphaBlend(
                                      p.bar.withValues(alpha: 0.08), p.card),
                                  shape: BoxShape.circle,
                                ),
                                alignment: Alignment.center,
                                child: Icon(Icons.open_in_new_rounded,
                                    size: 15, color: p.bar),
                              ),
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(height: 14),
                      Text(
                        '更新源镜像',
                        style: TextStyle(
                          fontSize: 12.5,
                          fontWeight: FontWeight.w600,
                          color: p.textSecondary,
                        ),
                      ),
                      const SizedBox(height: 8),
                      SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        physics: const BouncingScrollPhysics(),
                        child: Row(
                          children: [
                            ...UpdateMirror.presets.map((m) {
                              final active = _mirrorKey == m.key;
                              return Padding(
                                padding: const EdgeInsets.only(right: 8),
                                child: GestureDetector(
                                  onTap: () {
                                    setState(() => _mirrorKey = m.key);
                                    _saveMirrorPref(m.key, _customMirror);
                                  },
                                  child: Container(
                                    padding: const EdgeInsets.symmetric(
                                        horizontal: 12, vertical: 6),
                                    decoration: BoxDecoration(
                                      color: active
                                          ? p.bar
                                          : Color.alphaBlend(
                                              p.bar.withValues(alpha: 0.07),
                                              p.card),
                                      borderRadius: BorderRadius.circular(999),
                                    ),
                                    child: Text(
                                      m.label,
                                      style: TextStyle(
                                        fontSize: 11.5,
                                        fontWeight: FontWeight.w600,
                                        color: active
                                            ? Colors.white
                                            : p.textSecondary,
                                      ),
                                    ),
                                  ),
                                ),
                              );
                            }),
                            GestureDetector(
                              onTap: _editCustomMirror,
                              child: Container(
                                padding: const EdgeInsets.symmetric(
                                    horizontal: 12, vertical: 6),
                                decoration: BoxDecoration(
                                  color: _mirrorKey == 'custom'
                                      ? p.bar
                                      : Color.alphaBlend(
                                          p.bar.withValues(alpha: 0.07),
                                          p.card),
                                  borderRadius: BorderRadius.circular(999),
                                ),
                                child: Text(
                                  _customMirror.isEmpty ? '自定义镜像' : '自定义',
                                  style: TextStyle(
                                    fontSize: 11.5,
                                    fontWeight: FontWeight.w600,
                                    color: _mirrorKey == 'custom'
                                        ? Colors.white
                                        : p.textSecondary,
                                  ),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 14),
                      SizedBox(
                        width: double.infinity,
                        child: MiniBtn(
                          label: _checkingUpdate ? '检测中…' : '检测更新',
                          palette: p,
                          primary: true,
                          onTap: _checkingUpdate ? null : _checkForUpdate,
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

  Widget _infoLine(String k, String v, AppPalette p) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(k, style: TextStyle(fontSize: 13.5, color: p.textMuted)),
            Text(v,
                style: TextStyle(
                    fontSize: 13.5,
                    fontWeight: FontWeight.w600,
                    color: p.textPrimary)),
          ],
        ),
      );

  Future<void> _editWebDavDialog() async {
    final p = widget.state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    final cfg = widget.state.settings.webDav;
    final urlCtrl = TextEditingController(text: cfg.serverUrl);
    final userCtrl = TextEditingController(text: cfg.username);
    final passCtrl = TextEditingController(text: cfg.password);
    final dirCtrl = TextEditingController(text: cfg.remoteDir);
    int interval = cfg.intervalHours;

    Widget inputRow(
      String label,
      TextEditingController ctrl, {
      String? hint,
      bool obscure = false,
    }) {
      return Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              label,
              style: TextStyle(
                fontSize: 12.5,
                fontWeight: FontWeight.w700,
                color: p.textSecondary,
              ),
            ),
            const SizedBox(height: 6),
            Container(
              decoration: BoxDecoration(
                color: softTint,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: p.line.withValues(alpha: 0.6)),
              ),
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 2),
              child: TextField(
                controller: ctrl,
                obscureText: obscure,
                style: TextStyle(fontSize: 13.5, color: p.textPrimary),
                decoration: InputDecoration(
                  hintText: hint,
                  hintStyle: TextStyle(fontSize: 13, color: p.textMuted),
                  border: InputBorder.none,
                ),
              ),
            ),
          ],
        ),
      );
    }

    final saved = await showAppCustomDialog<WebDavConfig>(
      context: context,
      palette: p,
      maxWidth: 420,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setLocal) => Padding(
          padding: const EdgeInsets.fromLTRB(22, 20, 22, 18),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Text(
                    'WebDAV 云同步配置',
                    style: TextStyle(
                      fontSize: 18,
                      fontWeight: FontWeight.w800,
                      color: p.textPrimary,
                    ),
                  ),
                  const Spacer(),
                  GestureDetector(
                    onTap: () => Navigator.pop(ctx),
                    child: Container(
                      width: 30,
                      height: 30,
                      decoration: BoxDecoration(
                        color: softTint,
                        shape: BoxShape.circle,
                      ),
                      alignment: Alignment.center,
                      child: Icon(Icons.close_rounded,
                          size: 16, color: p.textSecondary),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 14),
              Flexible(
                child: SingleChildScrollView(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      inputRow('服务器地址', urlCtrl,
                          hint: 'https://dav.jianguoyun.com/dav/'),
                      inputRow('账号', userCtrl, hint: '输入 WebDAV 账号'),
                      inputRow('应用密码', passCtrl,
                          hint: '输入应用专用密码', obscure: true),
                      inputRow('远端目录', dirCtrl, hint: '/xiaoxintiku'),

                    ],
                  ),
                ),
              ),
              const SizedBox(height: 18),
              Row(
                children: [
                  Expanded(
                    child: GestureDetector(
                      onTap: () => Navigator.pop(ctx),
                      child: Container(
                        height: 43,
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: softTint,
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Text(
                          '取消',
                          style: TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w700,
                            color: p.textPrimary,
                          ),
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: GestureDetector(
                      onTap: () => Navigator.pop(
                        ctx,
                        cfg.copyWith(
                          serverUrl: urlCtrl.text.trim(),
                          username: userCtrl.text.trim(),
                          password: passCtrl.text.trim(),
                          remoteDir: dirCtrl.text.trim(),
                          intervalHours: interval,
                        ),
                      ),
                      child: Container(
                        height: 43,
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: p.bar,
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Text(
                          '保存',
                          style: TextStyle(
                            fontSize: 14,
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
          ),
        ),
      ),
    );

    urlCtrl.dispose();
    userCtrl.dispose();
    passCtrl.dispose();
    dirCtrl.dispose();

    if (saved != null) {
      await widget.state
          .updateSettings(widget.state.settings.copyWith(webDav: saved));
    }
  }

  Future<void> _doWebDavUpload() async {
    setState(() => _busy = true);
    try {
      await widget.state.uploadWebDavBackup();
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          const SnackBar(content: Text('WebDAV 云备份已上传（.xxt v2）')),
        );
      }
    } catch (e) {
      if (mounted) ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(SnackBar(content: Text('${formatUserError(e)}')));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _doWebDavRestore() async {
    setState(() => _busy = true);
    try {
      final res = await widget.state.restoreWebDavBackup();
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(content: Text('已恢复 ${res.banks.length} 个题库（${res.sourceFormat}）')),
        );
      }
    } catch (e) {
      if (mounted) ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(SnackBar(content: Text('${formatUserError(e)}')));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _pickAndImportBackup() async {
    final res = await FilePicker.platform.pickFiles(type: FileType.any);
    if (res == null || res.files.single.path == null) return;
    try {
      final bytes = await File(res.files.single.path!).readAsBytes();
      final out = await widget.state.importArchiveBytes(bytes);
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(content: Text('成功导入 ${out.banks.length} 个题库（${out.sourceFormat}）')),
        );
      }
    } catch (e) {
      if (mounted) ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(SnackBar(content: Text('导入失败：${formatUserError(e)}')));
    }
  }

  Future<void> _editCustomMirror() async {
    final val = await showAppInputDialog(
      context: context,
      palette: widget.state.palette,
      title: '自定义 GitHub 镜像',
      initialValue: _customMirror,
      hintText: '例如：https://ghfast.top/',
      confirmText: '保存',
    );
    if (val != null && val.trim().isNotEmpty) {
      setState(() {
        _mirrorKey = 'custom';
        _customMirror = val.trim();
      });
      await _saveMirrorPref('custom', _customMirror);
    }
  }

  Future<void> _checkForUpdate() async {
    final mirror = _mirrorKey == 'custom'
        ? UpdateMirror('custom', '自定义镜像', _customMirror)
        : UpdateMirror.byKey(_mirrorKey);
    setState(() => _checkingUpdate = true);
    try {
      final res = await UpdateService.checkLatest(
        mirrorPrefix: mirror.prefix,
        mirrorLabel: mirror.label,
      );
      if (!mounted) return;
      final p = widget.state.palette;
      final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
      await showAppCustomDialog<void>(
        context: context,
        palette: p,
        maxWidth: 420,
        builder: (ctx) => Padding(
              padding: const EdgeInsets.all(22),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      Container(
                        width: 42,
                        height: 42,
                        decoration: BoxDecoration(
                          color: (res.hasUpdate ? p.bar : p.success)
                              .withValues(alpha: 0.14),
                          borderRadius: BorderRadius.circular(13),
                        ),
                        alignment: Alignment.center,
                        child: Icon(
                          res.hasUpdate
                              ? Icons.system_update_rounded
                              : Icons.verified_rounded,
                          color: res.hasUpdate ? p.bar : p.success,
                          size: 22,
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              res.hasUpdate ? '发现新版本' : '已是最新版本',
                              style: TextStyle(
                                fontSize: 18,
                                fontWeight: FontWeight.w800,
                                color: p.textPrimary,
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              '拉取源：${res.mirrorLabel}',
                              style: TextStyle(
                                  fontSize: 12, color: p.textMuted),
                            ),
                          ],
                        ),
                      ),
                      GestureDetector(
                        onTap: () => Navigator.pop(ctx),
                        child: Container(
                          width: 30,
                          height: 30,
                          decoration: BoxDecoration(
                            color: softTint,
                            shape: BoxShape.circle,
                          ),
                          alignment: Alignment.center,
                          child: Icon(Icons.close_rounded,
                              size: 16, color: p.textSecondary),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 14),
                  Container(
                    padding: const EdgeInsets.symmetric(
                        horizontal: 12, vertical: 8),
                    decoration: BoxDecoration(
                      color: softTint,
                      borderRadius: BorderRadius.circular(12),
                    ),
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Text(
                          'v${res.currentVersion}',
                          style: TextStyle(
                            fontSize: 13,
                            fontWeight: FontWeight.w600,
                            color: p.textMuted,
                          ),
                        ),
                        Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 10),
                          child: Icon(Icons.arrow_forward_rounded,
                              size: 15, color: p.bar),
                        ),
                        Text(
                          'v${res.latestVersion}',
                          style: TextStyle(
                            fontSize: 13.5,
                            fontWeight: FontWeight.w800,
                            color: p.bar,
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 12),
                  ConstrainedBox(
                    constraints: const BoxConstraints(maxHeight: 190),
                    child: Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: p.bg,
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(
                            color: p.line.withValues(alpha: 0.7)),
                      ),
                      child: SingleChildScrollView(
                        child: Text(
                          res.releaseNotes,
                          style: TextStyle(
                            fontSize: 13,
                            height: 1.55,
                            color: p.textPrimary,
                          ),
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(height: 18),
                  Row(
                    children: [
                      Expanded(
                        child: GestureDetector(
                          onTap: () async {
                            await Clipboard.setData(
                                ClipboardData(text: res.downloadUrl));
                            if (ctx.mounted) Navigator.pop(ctx);
                            if (mounted) {
                              ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                                SnackBar(
                                  content: Text(
                                      '已复制${res.mirrorLabel}下载地址'),
                                ),
                              );
                            }
                          },
                          child: Container(
                            padding:
                                const EdgeInsets.symmetric(vertical: 12),
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: softTint,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: Text(
                              '复制链接',
                              style: TextStyle(
                                fontSize: 14,
                                fontWeight: FontWeight.w700,
                                color: p.textPrimary,
                              ),
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: GestureDetector(
                          onTap: () {
                            Navigator.pop(ctx);
                            _downloadUpdateApk(res);
                          },
                          child: Container(
                            padding:
                                const EdgeInsets.symmetric(vertical: 12),
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: p.bar,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: Text(
                              '直接下载',
                              style: TextStyle(
                                fontSize: 14,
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
              ),
            ),
      );
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
          SnackBar(content: Text('${formatUserError(e)}')),
        );
      }
    } finally {
      if (mounted) setState(() => _checkingUpdate = false);
    }
  }

  Future<void> _downloadUpdateApk(UpdateCheckResult res) async {
    final p = widget.state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    double progress = 0;
    int received = 0;
    int total = 0;
    String status = '正在连接下载源…';
    bool done = false;
    bool failed = false;
    bool cancelled = false;
    String savedPath = '';
    StateSetter? updateModal;
    http.Client? client;

    void safeSet(VoidCallback fn) {
      if (updateModal != null) {
        try {
          updateModal!(fn);
        } catch (e) { debugPrint('[settings_screen] $e'); }
      }
    }

    // 打开实时下载进度弹窗
    showAppCustomDialog<void>(
      context: context,
      palette: p,
      barrierDismissible: false,
      maxWidth: 380,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setLocal) {
          updateModal = setLocal;
          final pctText = total > 0 ? '${(progress * 100).clamp(0, 100).round()}%' : '';
          final sizeText = total > 0
              ? '${(received / 1048576).toStringAsFixed(1)} / ${(total / 1048576).toStringAsFixed(1)} MB'
              : (received > 0 ? '${(received / 1048576).toStringAsFixed(1)} MB' : '');
          return Padding(
            padding: const EdgeInsets.fromLTRB(22, 22, 22, 18),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    Icon(
                      done
                          ? Icons.check_circle_rounded
                          : (failed
                              ? Icons.error_outline_rounded
                              : Icons.downloading_rounded),
                      color: done ? p.success : (failed ? p.danger : p.bar),
                      size: 24,
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        done
                            ? '下载完成'
                            : (failed ? '下载失败' : '正在下载更新'),
                        style: TextStyle(
                          fontSize: 17,
                          fontWeight: FontWeight.w800,
                          color: p.textPrimary,
                        ),
                      ),
                    ),
                    if (pctText.isNotEmpty)
                      Text(
                        pctText,
                        style: TextStyle(
                          fontSize: 14,
                          fontWeight: FontWeight.w800,
                          color: p.bar,
                        ),
                      ),
                  ],
                ),
                const SizedBox(height: 12),
                Text(
                  status,
                  style: TextStyle(
                    fontSize: 13,
                    color: p.textSecondary,
                    height: 1.45,
                  ),
                ),
                if (!done && !failed) ...[
                  const SizedBox(height: 12),
                  ClipRRect(
                    borderRadius: BorderRadius.circular(999),
                    child: LinearProgressIndicator(
                      value: total > 0 ? progress.clamp(0.0, 1.0) : null,
                      minHeight: 7,
                      backgroundColor: softTint,
                      color: p.bar,
                    ),
                  ),
                  if (sizeText.isNotEmpty) ...[
                    const SizedBox(height: 6),
                    Text(
                      sizeText,
                      textAlign: TextAlign.right,
                      style: TextStyle(fontSize: 11.5, color: p.textMuted),
                    ),
                  ],
                ],
                const SizedBox(height: 18),
                Row(
                  children: [
                    Expanded(
                      child: GestureDetector(
                        onTap: () {
                          cancelled = true;
                          client?.close();
                          Navigator.pop(ctx);
                        },
                        child: Container(
                          height: 42,
                          alignment: Alignment.center,
                          decoration: BoxDecoration(
                            color: softTint,
                            borderRadius: BorderRadius.circular(999),
                          ),
                          child: Text(
                            done || failed ? '关闭' : '取消下载',
                            style: TextStyle(
                              fontSize: 14,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                        ),
                      ),
                    ),
                    if (done && savedPath.isNotEmpty) ...[
                      const SizedBox(width: 10),
                      Expanded(
                        child: GestureDetector(
                          onTap: () async {
                            Navigator.pop(ctx);
                            await Share.shareXFiles(
                              [XFile(savedPath)],
                              subject: '安装小新题库 v${res.latestVersion}',
                            );
                          },
                          child: Container(
                            height: 42,
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: p.bar,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: Text(
                              '打开/安装',
                              style: TextStyle(
                                fontSize: 14,
                                fontWeight: FontWeight.w700,
                                color: onBarColor(p),
                              ),
                            ),
                          ),
                        ),
                      ),
                    ],
                  ],
                ),
              ],
            ),
          );
        },
      ),
    );

    try {
      client = http.Client();
      final req = http.Request('GET', Uri.parse(res.downloadUrl));
      final streamed = await client.send(req).timeout(const Duration(seconds: 30));
      if (streamed.statusCode < 200 || streamed.statusCode >= 300) {
        throw Exception('服务器返回 HTTP ${streamed.statusCode}');
      }
      total = streamed.contentLength ?? 0;

      Directory dir;
      try {
        dir = (await getDownloadsDirectory()) ?? await getApplicationDocumentsDirectory();
      } catch (_) {
        dir = await getApplicationDocumentsDirectory();
      }
      final fileName = 'xiaoxintiku_v${res.latestVersion}.apk';
      final file = File('${dir.path}/$fileName');
      final sink = file.openWrite();

      safeSet(() => status = '正在下载 $fileName…');
      await for (final chunk in streamed.stream) {
        if (cancelled) {
          await sink.close();
          if (await file.exists()) await file.delete();
          return;
        }
        sink.add(chunk);
        received += chunk.length;
        if (total > 0) {
          progress = received / total;
        }
        safeSet(() {});
      }
      await sink.flush();
      await sink.close();
      savedPath = file.path;
      safeSet(() {
        done = true;
        progress = 1.0;
        status = '已保存至：$savedPath';
      });
    } catch (e) {
      if (!cancelled) {
        safeSet(() {
          failed = true;
          status = '下载出错：$e';
        });
      }
    } finally {
      client?.close();
    }
  }
}
