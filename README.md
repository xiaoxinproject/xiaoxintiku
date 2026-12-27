# 小新题库 · 小新 AI 题库

<p align="center">
  <img src="assets/logo.svg" width="120" alt="小新题库 Logo" />
</p>

<p align="center">
  <b>把小新文档变成会考你的老师 —— 导入资料，AI 出题，科学复习，牢牢记住。</b>
</p>

<p align="center">
  <a href="https://github.com/xiaoxinproject/xiaoxintiku/releases/latest"><img src="https://img.shields.io/github/v/release/xiaoxinproject/xiaoxintiku?style=flat-square&color=f59e0b&label=latest" alt="Latest Release" /></a>
  <a href="https://github.com/xiaoxinproject/xiaoxintiku/releases"><img src="https://img.shields.io/badge/Android-8.0%2B%20(arm64)-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android" /></a>
  <a href="https://flutter.dev"><img src="https://img.shields.io/badge/Flutter-3.50+-02569B?style=flat-square&logo=flutter&logoColor=white" alt="Flutter" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/xiaoxinproject/xiaoxintiku?style=flat-square&color=blue" alt="License" /></a>
</p>

---

## 📖 简介

**小新题库** 是一款面向大学生与备考人群的 Flutter 安卓学习应用。它可以把你手头的 **Word / PDF / PPT / 文本 / 照片 / Markdown** 资料，通过 **AI 智能出题**或**本地离线 OCR** 变成可刷、可背、可复习的互动题库，并内置 **FSRS v4.5 间隔重复**、错题本、学情统计与多端备份迁移，帮助你从「看完就忘」变成「真正掌握」。

应用界面 1:1 复刻微信小程序版 19 个页面的视觉设计，支持三种材质主题、暗色模式、字体缩放、外接键盘快捷键与平板横屏布局。

## 📥 下载安装

前往 **[Releases 发布页](https://github.com/xiaoxinproject/xiaoxintiku/releases/latest)** 下载最新 APK：

- **系统要求**：Android 8.0（API 26）及以上，arm64-v8a
- **版本**：v2.5.2（versionCode 252）
- **安装**：下载 `xiaoxintiku-v2.5.2-arm64-release.apk` 后直接安装；首次使用请在「设置 → AI 模型设置」中配置自己的模型服务商与 API Key

> 当前 Release 安装包使用 Android 调试签名构建，适合直接安装体验；自行二次分发前建议配置正式上传密钥。

## ✨ 核心功能

### 🤖 AI 智能出题
- **分段出题 + 断点保护**：长资料按约 3200 字智能切段、多题量自动拆批并跨批去重，每批完成即写入本地快照，中途取消或异常也不丢失已生成题目
- **多服务商 / 多模型**：原生支持 Gemini、DeepSeek、通义千问模板，也可添加任意 OpenAI 兼容端点；同一供应商可保存多个模型并分别设置价格
- **AI 质检与 Diff 预览**：全量分批复核题目，修改前后差异对比，可逐项应用修改
- **AI 助手**：答题页支持流式思考解析，闪卡模式可实时提取重点并生成挖空遮罩
- **花费透明**：DeepSeek 余额查询、60 天 AI 花费热力图、按模型计费统计

### 📷 文档与拍照导入
- 导入 `.xxt` / `.json` 题库、`XXT2:` 口令码
- 提取 **Word (.docx) / PDF / TXT / Markdown / PPT / PPTX** 正文直接出题（含 PDF 内嵌图片）
- 拍照生成：连续拍照或相册多选，内置 **ML Kit 中文 OCR** 与 **PP-OCRv6 ONNX Runtime 端侧离线推理**（det + rec + CTC），复杂版面与手写识别更准

### 🎯 刷题与记忆
- 四种题型：**单选 / 多选 / 填空 / 简答**，支持题干与解析内嵌图片、LaTeX 公式渲染
- 多种练习模式：顺序练习、随机练习、强化闯关（答错滞后重答）、错题重练、只练收藏、背题模式、3D 翻面闪卡、模拟考试等
- **FSRS v4.5 间隔重复**：遗忘曲线可视化、考前冲刺、顽固题识别
- **错题本**：搜索、排序、到期提醒、可展开卡片
- **学习统计**：总览看板、60 天热力图、练习历史记录、题库集筛选
- 手写草稿板、挖空遮罩 `{{c1::答案::提示}}`、答题收藏、题目标记四态管理

### ☁️ 数据与迁移
- 大容量本地存储，自动兼容旧版数据
- **`.xxt` v2 容器**：题目图片一并打包，记录应用/数据库版本与 SHA-256 校验
- **WebDAV 云同步**：支持坚果云等，WorkManager 后台定期同步，兼容旧版 `xiaoxin_quiz_backup.json`
- **蓝牙 / BLE 双向传题库**：原生外设广播与 GATT Server，支持多题库打包直传、`XXT2:` 口令码与系统文件分享
- **PDF 导出**：空白原题卷、含解析卷、带成绩学习报告；支持试卷抬头信息栏、多题型分组与页码

### 🎨 界面与体验
- 19 个页面完整复刻：主页、导入中心、制题中心、题库详情、做题、成绩、错题本、统计、设置、AI 模型设置、全局搜题、蓝牙互传、更新日志等
- 三种材质主题（普通 / 磨砂质感 / 液态玻璃）、暖光渐变视觉、统一毛玻璃弹窗
- 外接键盘快捷键（1–4 / A–F / 方向键 / 空格 / F / G / M / R）、平板横屏自适应

## 🛠️ 技术栈

| 类别 | 技术 |
|---|---|
| 客户端 | Flutter 3.50+ / Dart 3.14+（Material 3） |
| 本地存储 | 文件存储 + SharedPreferences |
| 文档解析 | 纯 Dart 解析 DOCX / PDF / PPTX / Markdown，PDF 渲染与导出 |
| OCR | Google ML Kit 中文识别、Microsoft ONNX Runtime 1.23 + PP-OCRv6 |
| 蓝牙 | Android 原生 BLE（Kotlin MethodChannel）+ flutter_blue_plus |
| 网络与同步 | HTTP / WebDAV / SSE 流式输出、WorkManager 后台任务 |

## 📁 项目结构

```text
xiaoxintiku/
├── android/                 # Android 工程与原生插件（BLE、PP-OCRv6 ONNX 推理）
│   └── app/src/main/kotlin/com/xiaoxintiku/flutter/
│       ├── MainActivity.kt      # MethodChannel 注册
│       └── PpOcrEngine.kt       # PP-OCRv6 det + rec + CTC 原生推理引擎
├── assets/                  # Logo 等静态资源
├── lib/
│   ├── main.dart / app.dart     # 入口、路由与全局主题
│   ├── models/                  # 题库 / 题目 / 练习记录模型
│   ├── screens/                 # 19 个业务页面
│   ├── services/                # AI 客户端、OCR、文档导入、.xxt 归档、WebDAV、PDF 导出等
│   ├── state/                   # 全局应用状态
│   ├── theme/                   # 配色、材质与组件主题
│   ├── utils/                   # 自适应布局等工具
│   └── widgets/                 # 公式渲染、遗忘曲线、草稿板等通用组件
├── test/                    # 单元测试（挖空解析、FSRS 调度、.xxt 归档）
├── pubspec.yaml
└── README.md
```

## 🚀 本地构建

环境要求：Flutter 3.50+（Dart 3.14+）、JDK 17+、Android SDK Platform 36 / Build-Tools 36.0.0。

```bash
flutter pub get
flutter analyze
flutter test
flutter build apk --release --target-platform android-arm64
```

产物位于 `build/app/outputs/flutter-apk/app-release.apk`。

## 📝 更新日志

完整更新记录见应用内「更新日志」页面或仓库的 [Releases](https://github.com/xiaoxinproject/xiaoxintiku/releases) 页面。

**v2.5.2 亮点**：蓝牙接收界面统一雷达波纹 Hero 视觉、过滤弱信号与无名称设备、「接收中」设备置顶高亮，设备列表限高可滑动；同时集成 PP-OCRv6 ONNX 端侧离线推理、BLE 原生双向传题库、PDF 试卷排版升级与全量 AI 质检。

## 📄 开源协议

本项目基于 [MIT License](LICENSE) 开源。