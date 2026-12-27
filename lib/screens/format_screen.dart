import 'package:flutter/material.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/markdown_math_view.dart';
import '../widgets/mini_components.dart';

/// 对应小程序 pages/format/format（使用帮助与题库格式规范）
class FormatScreen extends StatelessWidget {
  final AppState state;
  const FormatScreen({super.key, required this.state});

  static const String _guideMd = '''
### 1. 支持的题库格式
| 格式 | 扩展名 | 说明 |
|---|---|---|
| 小新题库容器 | `.xxt` (v2) | ZIP 容器，含 `manifest.json` SHA-256 校验与四态标记 |
| 旧版备份 | `.json` | 自动兼容 `xiaoxin_quiz_backup.json` 与 `.xxt` v1 |
| 口令码 | `XXT2:...` | 适合微信/QQ 直接粘贴互传 |
| 文档提炼 | `.docx` / `.pdf` | 提取正文后交由 AI 生成题库与摘要 |

### 2. 四种题型 JSON 示例
```json
{
  "title": "示例题库",
  "questions": [
    {
      "type": "SINGLE_CHOICE",
      "stem": "FSRS 默认目标保留率是？",
      "options": ["0.75", "0.85", "0.90", "0.99"],
      "answerIndices": [2],
      "explanation": "默认采用 {{c1::0.90::保留率}}"
    }
  ]
}
```

### 3. 背诵挖空语法
> 使用 `{{c1::答案}}` 或 `{{c1::答案::提示}}` 包裹重点词。普通刷题与闪卡正反面均支持点击显隐，并可通过「编辑挖空」面板调整并持久化保存。
''';

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('使用帮助')),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 36),
        children: [
          PageHead(
            palette: p,
            tag: '格式规范',
            title: '使用帮助与格式说明',
          ),
          Padding(
            padding: const EdgeInsets.all(16),
            child: GlassCard(
              palette: p,
              surfaceMode: state.settings.surfaceMode,
              borderRadius: BorderRadius.circular(16),
              child: MarkdownMathView(text: _guideMd, palette: p, fontSize: 13.5),
            ),
          ),
        ],
      ),
    );
  }
}
