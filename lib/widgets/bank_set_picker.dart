import 'package:flutter/material.dart';
import '../state/app_state.dart';
import 'mini_components.dart';

/// 悬浮窗口：选择目标题库集（支持暂不分组、选择现有题库集、或当场新建题库集并移入）
/// 返回 `null` 表示取消；返回 `''` 表示不分组；返回具体 setId 表示移入该题库集。
Future<String?> showBankSetPickerDialog({
  required BuildContext context,
  required AppState state,
  required String title,
  String? subtitle,
  String currentSetId = '',
}) async {
  final p = state.palette;
  final createSentinel = '__create_new_set__';
  final picked = await showAppChoiceSheet<String>(
    context: context,
    palette: p,
    title: title,
    subtitle: subtitle,
    items: [
      AppChoiceItem(
        value: '',
        icon: Icons.folder_off_outlined,
        label: '暂不分组（全部题库）',
        selected: currentSetId.isEmpty,
      ),
      ...state.bankSets.map(
        (bs) => AppChoiceItem(
          value: bs.id,
          icon: Icons.folder_outlined,
          label: bs.name,
          selected: currentSetId == bs.id,
        ),
      ),
      AppChoiceItem(
        value: createSentinel,
        icon: Icons.create_new_folder_outlined,
        label: '新建题库集并移入…',
      ),
    ],
  );
  if (picked == null) return null;
  if (picked == createSentinel) {
    if (!context.mounted) return null;
    final name = await showAppInputDialog(
      context: context,
      palette: p,
      title: '新建题库集',
      hintText: '例如：期末复习',
      confirmText: '创建并移入',
    );
    if (name == null || name.trim().isEmpty) return null;
    return await state.addBankSetReturningId(name);
  }
  return picked;
}
