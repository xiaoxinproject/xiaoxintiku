# 小新题库 Flutter 安卓版 (`v2.1.1-flutter`)

**1:1 复刻微信小程序 `2.1.1beta` 的全部 19 个页面与 WXSS 视觉设计**，并仅精选整合原安卓版 README 中你确认保留的 **5 项实用增强功能**（去掉了无模型空壳的本地 OCR 与多源更新检查等冗余模块）。

## 19 个页面完整对照

| 小程序页面 | Flutter 文件 | 说明 |
|---|---|---|
| `pages/index` | `home_screen.dart` | 全出血渐变头部（琥珀暖光 + 折射光斑）、叠压四格统计卡、唯一实心渐变主按钮、双栏次入口、今日目标条、题库集、色块题库行、多选悬浮栏 |
| `pages/import-hub` | `import_hub_screen.dart` | 导入中心 |
| `pages/import` | `import_screen.dart` | `.xxt` / JSON / 口令码 / Word & PDF 文档正文提取导入 |
| `pages/maker-hub` | `maker_hub_screen.dart` | 制题中心 |
| `pages/maker` | `maker_screen.dart` | 批量文本制题（`batch-parse` 规则解析） |
| `pages/ai-generate` | `ai_generate_screen.dart` | AI 智能生成题库（接入 Word/PDF 提取与缓存友好提示词） |
| `pages/format` | `format_screen.dart` | 使用帮助与格式规范 |
| `pages/detail` | `detail_screen.dart` | 题库详情（通栏页头 + 5格题型统计 + 9种模式 + 筛选 + PDF导出 + AI复核） |
| `pages/editor` | `editor_screen.dart` | 题目手工增删改 + 挖空提示 |
| `pages/quiz` | `quiz_screen.dart` | 全模式做题（3D翻面闪卡 + 挖空遮罩与编辑器 + 草稿板 + AI 流式思考导师） |
| `pages/result` | `result_screen.dart` | 独立交卷成绩与逐题解析页（导出报告 PDF / 重练错题） |
| `pages/record` | `record_screen.dart` | 独立练习历史记录详情页 |
| `pages/wrong` | `wrong_screen.dart` | 错题本（搜索、排序、到期横幅、可展开卡片、顽固题徽标） |
| `pages/stats` | `stats_screen.dart` | 学情统计（总览、FSRS 遗忘曲线、60天热力图、记录入口） |
| `pages/settings` | `settings_screen.dart` | 设置（迷你 UI 主题预览卡、字体缩放、材质分段、数据卡、WebDAV、FSRS、模型设置、更新日志） |
| `pages/llm-settings` | `llm_settings_screen.dart` | AI 模型设置（Gemini 原生、DeepSeek 余额查询、60天花费热力图） |
| `pages/search` | `search_screen.dart` | 跨题库全局搜题页 |
| `pages/bt-share` | `bt_share_screen.dart` | 蓝牙 / 文件 / `XXT2:` 口令码互传页 |
| `pages/changelog` | `changelog_screen.dart` | 独立更新日志页 |

## 精选整合的 5 项 README 增强功能
1. **Word (`.docx`) 与 PDF 文档正文提取**（纯 Dart 解析，直连 AI 出题页）
2. **WebDAV 云同步**（统一 `.xxt` v2 容器 + SHA-256 校验，兼容旧版 `xiaoxin_quiz_backup.json`，支持 WorkManager 定期同步）
3. **Gemini 原生协议 + DeepSeek `/user/balance` 余额查询 + SSE `reasoning_content` 流式思考**
4. **增强 Markdown + GFM 表格 + LaTeX 公式可读化渲染**
5. **PDF 导出**（空白原题 PDF、含解析 PDF 与带成绩学习报告 PDF）

## 本地构建

```bash
cd xiaoxintiku_flutter
flutter pub get
flutter test
flutter analyze
flutter build apk --release --target-platform android-arm64
```
