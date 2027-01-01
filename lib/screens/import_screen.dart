import 'dart:io';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import '../services/share_code.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/bank_set_picker.dart';
import '../widgets/mini_components.dart';

/// 合并文件与 JSON 导入（仅支持 .xxt 与 .json）
class ImportScreen extends StatefulWidget {
  final AppState state;
  final int initialTab;
  const ImportScreen({super.key, required this.state, this.initialTab = 0});

  @override
  State<ImportScreen> createState() => _ImportScreenState();
}

class _ImportScreenState extends State<ImportScreen> {
  final _pasteCtrl = TextEditingController();
  String _status = '';
  bool _busy = false;

  @override
  void dispose() {
    _pasteCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.06), p.card);

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('文件 / JSON 导入')),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 720),
          child: ListView(
            padding: const EdgeInsets.only(bottom: 36),
            children: [
              PageHead(
                palette: p,
                tag: '导入',
                title: '仅支持 .xxt / .json',
              ),
              Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  children: [
                    GlassCard(
                      palette: p,
                      surfaceMode: widget.state.settings.surfaceMode,
                      borderRadius: BorderRadius.circular(20),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Text(
                            '选择本地文件',
                            style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                          const SizedBox(height: 10),
                          MiniBtn(
                            label: _busy ? '正在导入…' : '选择 .xxt 或 .json 文件',
                            palette: p,
                            primary: true,
                            padding: const EdgeInsets.symmetric(vertical: 13),
                            onTap: _busy ? null : _pickArchiveFile,
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 12),
                    GlassCard(
                      palette: p,
                      surfaceMode: widget.state.settings.surfaceMode,
                      borderRadius: BorderRadius.circular(20),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Text(
                            '粘贴 JSON 内容',
                            style: TextStyle(
                              fontSize: 15,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                          const SizedBox(height: 10),
                          Container(
                            padding: const EdgeInsets.symmetric(
                                horizontal: 14, vertical: 6),
                            decoration: BoxDecoration(
                              color: softTint,
                              borderRadius: BorderRadius.circular(14),
                              border: Border.all(
                                  color: p.bar.withValues(alpha: 0.14)),
                            ),
                            child: TextField(
                              controller: _pasteCtrl,
                              maxLines: 8,
                              style:
                                  TextStyle(fontSize: 13, color: p.textPrimary),
                              decoration: InputDecoration(
                                hintText: '在此粘贴合法的 JSON 题库内容...',
                                hintStyle: TextStyle(color: p.textMuted),
                                border: InputBorder.none,
                              ),
                            ),
                          ),
                          const SizedBox(height: 12),
                          MiniBtn(
                            label: _busy ? '正在解析…' : '解析并导入 JSON',
                            palette: p,
                            primary: true,
                            padding: const EdgeInsets.symmetric(vertical: 13),
                            onTap: _busy ? null : _importFromPaste,
                          ),
                        ],
                      ),
                    ),
                    if (_status.isNotEmpty) ...[
                      const SizedBox(height: 12),
                      GlassCard(
                        palette: p,
                        surfaceMode: widget.state.settings.surfaceMode,
                        borderRadius: BorderRadius.circular(16),
                        child: Text(
                          _status,
                          style: TextStyle(fontSize: 13, color: p.bar),
                        ),
                      ),
                    ],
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

  Future<void> _pickArchiveFile() async {
    FilePickerResult? res;
    try {
      // Android 对自定义扩展名 .xxt 无系统 MIME 映射，使用 FileType.any 避免被过滤或无响应
      res = await FilePicker.platform.pickFiles(
        type: FileType.any,
        withData: true,
      );
    } catch (e) {
      if (mounted) setState(() => _status = '打开文件选择器失败：$e');
      return;
    }
    if (!mounted || res == null || res.files.isEmpty) return;
    final file = res.files.single;
    final name = file.name.toLowerCase();
    if (name.isNotEmpty &&
        !name.endsWith('.json') &&
        !name.endsWith('.xxt') &&
        !name.endsWith('.txt')) {
      setState(() => _status = '请选择 .xxt 或 .json 文件（当前：${file.name}）');
      return;
    }
    setState(() {
      _busy = true;
      _status = '';
    });
    try {
      final bytes = file.bytes ??
          (file.path != null ? await File(file.path!).readAsBytes() : null);
      if (bytes == null || bytes.isEmpty) {
        throw const FormatException('未能读取文件内容，请尝试将文件移至手机下载目录后重试');
      }
      final out = await widget.state.importArchiveBytes(bytes);
      if (!mounted) return;
      String setSuffix = '';
      if (out.banks.isNotEmpty) {
        final pickedSet = await showBankSetPickerDialog(
          context: context,
          state: widget.state,
          title: '导入到哪个题库集？',
          subtitle: '已导入 ${out.banks.length} 个题库，可立即归类或暂不分组',
        );
        if (pickedSet != null && mounted) {
          await widget.state.moveBanksToSet(out.banks.map((b) => b.id), pickedSet);
          if (pickedSet.isNotEmpty) {
            final name = widget.state.bankSets
                .where((bs) => bs.id == pickedSet)
                .map((bs) => bs.name)
                .firstOrNull;
            if (name != null) setSuffix = '，已移入「$name」';
          }
        }
      }
      if (!mounted) return;
      setState(() => _status =
          '成功导入 ${out.banks.length} 个题库（格式：${out.sourceFormat}，校验${out.checksumValid ? '通过' : '异常'}）$setSuffix');
    } catch (e) {
      if (!mounted) return;
      setState(() => _status = '导入失败：$e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _importFromPaste() async {
    final raw = _pasteCtrl.text.trim();
    if (raw.isEmpty) {
      setState(() => _status = '请先粘贴 JSON 内容');
      return;
    }
    if (!raw.startsWith('{') && !raw.startsWith('[')) {
      setState(() => _status = '仅支持合法的 JSON 题库格式');
      return;
    }
    setState(() => _busy = true);
    try {
      final bank = ShareCodeService.decodeBank(raw);
      await widget.state.addOrUpdateBank(bank);
      if (!mounted) return;
      String setSuffix = '';
      final pickedSet = await showBankSetPickerDialog(
        context: context,
        state: widget.state,
        title: '导入到哪个题库集？',
        subtitle: '《${bank.title}》（${bank.questions.length} 题）',
      );
      if (pickedSet != null && mounted) {
        await widget.state.moveBanksToSet([bank.id], pickedSet);
        if (pickedSet.isNotEmpty) {
          final name = widget.state.bankSets
              .where((bs) => bs.id == pickedSet)
              .map((bs) => bs.name)
              .firstOrNull;
          if (name != null) setSuffix = '，已移入「$name」';
        }
      }
      if (!mounted) return;
      setState(() => _status =
          '已成功导入《${bank.title}》，共 ${bank.questions.length} 题$setSuffix');
    } catch (e) {
      setState(() => _status = '解析失败：$e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }
}
