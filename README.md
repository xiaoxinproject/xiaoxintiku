# 小新 AI 题库

> 把小新文档变成会考你的老师 —— 导入 Word / PDF / 照片，AI 自动提炼总结、出题测验、整理错题并统计学习进度。

一款基于 **Jetpack Compose + Material 3 风格重设计** 的 Android 学习助手。支持接入任意大模型（内置 Gemini / DeepSeek / 通义千问模板，也可添加任意 OpenAI 兼容端点），支持本地离线 OCR 识别，题目与作答完全保存在本机数据库中。

---

## ✨ 功能特性

### 📄 文档导入 → AI 智能出题
- 支持 **Word (.docx)**、**PDF** 文档导入，自动解析正文
- 扫描版 PDF（无文字层）自动渲染为图片并走本地 OCR 识别
- AI 自动生成 **Markdown 内容总结**，并按文档知识点设计多样化题目
- 题目数量由 AI 根据文档实际信息量自适应决定（知识点密的文档多出，简略的少出）
- **增强 Markdown 与公式渲染**：文档详情摘要支持 GFM 表格（横向滚动与线框）、代码块、引用块、**加粗** / *斜体* / `行内代码`，以及行内/行间 LaTeX 数学公式的可读化渲染。

### 🎯 四种题型
| 题型 | 说明 |
|---|---|
| 单选 | 4 个选项，有且仅有一个正确答案 |
| 多选 | 4-5 个选项，两个及以上正确答案 |
| 填空 | 题干含 `___` 挖空，含参考答案 |
| 简答 / 名词解释 | 开放式问答，含采分要点与解析 |

### 📷 拍照识别（本地 OCR）
- 支持连续拍照或相册多选，自动合并多张图片文字
- **双 OCR 引擎可切换**：
  - **ML Kit 中文（轻量）** — 体积小、速度快，适合印刷体
  - **PP-OCRv6（高精度）** — PaddleOCR v6 端侧推理（ONNX Runtime），复杂版面与手写更强
- OCR 前置运行，**图片不上传**；识别出的文字再交给大模型，因此 DeepSeek / 千问等纯文本模型也能处理图片

### 🧠 自定义 AI 服务商
- 内置 **Gemini / DeepSeek / 通义千问** 三套模板，一键启用
- 支持 **任意新增** 服务商：
  - `OpenAI 兼容` — DeepSeek、通义千问、Kimi、Ollama、OneAPI、各类中转站
  - `Gemini 原生` — Google Gemini 官方接口
- 每个服务商可单独配置 Base URL、API Key、模型名，支持一键 **测试连通性**
- API Key 仅保存在本机 SharedPreferences，不上传

### 📚 题库管理与刷题
- 题库列表、搜索、编辑、删除
- 支持 **手动创建空白题库**，自由增删改题目
- 答题模式：逐题作答、交卷判分、查看解析
- **错题本**：自动汇总做错的题目，支持标记「已掌握」、筛选未掌握、以及 **错题重练**

### 📊 学习统计
- 题库数、练习次数、平均正确率、错题掌握度
- 最近 5 次练习得分走势柱状图
- 题目表现排行（最高分 / 平均分）
- 完整的历史记录列表

### 📤 分享与同步
- **蓝牙分享**
- **WebDAV 云同步**：支持坚果云等 WebDAV 服务，一键备份 / 恢复，增量合并导入
- **统一 `.xxt` v2 云备份容器**：WebDAV 同步已从纯 JSON 切换为 `.xxt` 容器，完整包含题库、作答记录、配图及四态题目标记（已掌握 / 收藏 / 重点 / 斩题），并在 `manifest.json` 中记录应用/数据库版本与 SHA-256 校验值；恢复时自动兼容旧版 `xiaoxin_quiz_backup.json`。
- **后台自动同步（WorkManager）**：定期自动备份交由 Android WorkManager 调度，仅在联网时执行并支持失败指数退避重试，切后台或锁屏不影响同步任务。
- **多源更新检查**：内置 jsDelivr / Gitee / GitHub Raw 多源 `update.json` 回退检查，提升国内网络环境下的稳定性。
- **PDF 导出**：导出原题 PDF 或带成绩的学习报告

### 🎨 现代风格 UI
- 悬浮式 **Liquid Glass 胶囊 Tab 栏**（API 31+ 真模糊，低版本自动降级）
- 大标题随滚动收起
- iOS 语义色板、9 级字体层级、弹簧动效
- 深色 / 浅色主题自适应

---

## 📱 系统要求

| 项目 | 要求 |
|---|---|
| Android 版本 | **Android 8.0 (API 26) 及以上** |
| 架构 | **arm64-v8a**（部分构建含 x86_64 用于模拟器调试） |
| 包名 | `com.aistudio.docquiz.qxzpwt` |
| 权限 | 存储/相机/蓝牙/网络 |

---

## 🚀 快速开始

### 方式一：直接安装 APK

1. 到 [Releases](https://github.com/xiaoxinproject/xiaoxintiku/releases) 下载最新版本 APK
2. 在手机上允许「安装未知来源应用」后安装
3. 打开应用 → 进入 **设置** → 配置 AI 服务商 API Key（见下文）

### 方式二：从源码构建

**环境要求**：Android Studio Ladybug 或更新版本 · JDK 17 · Android SDK 36

```bash
# 1. 克隆仓库
git clone https://github.com/xiaoxinproject/xiaoxintiku.git
cd xiaoxintiku

# 2. 打开 Android Studio → Open → 选择项目目录
# 3. 配置 GEMINI_API_KEY（可选，用于默认 Gemini 提供商）
#    在项目根目录创建 .env 文件：
#    GEMINI_API_KEY=你的Gemini密钥

# 4. 构建 Debug 包
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk

# 5. 或构建 Release 包（需配置签名，见下方「发布说明」）
./gradlew :app:assembleRelease
```

> 首次构建会下载依赖并编译本地 OCR 模型，耗时约 2-5 分钟。

---

## 📖 使用教程

### 1. 配置 AI 服务商（必做）

1. 打开应用 → 底部 Tab 点 **设置**
2. 在 **AI 服务商** 区块，点击任一服务商进行编辑，或点 **新增服务商**
3. 按需填写：
   - **接口协议**：OpenAI 兼容（大多数服务） / Gemini 原生
   - **Base URL**：例如 `https://api.deepseek.com/v1`
   - **API Key**：你的密钥
   - **模型名称**：例如 `deepseek-chat`、`qwen-plus`
4. 点击 **测试连通性** 确认配置无误，再点 **保存**
5. 点击列表中的服务商即可切换为当前使用

> 支持任意 OpenAI 兼容端点：本地 Ollama（`http://你的IP:11434/v1`）、OneAPI、各类中转站等。

### 2. 导入文档生成题库

1. 底部 Tab 选 **导入**
2. 选择 **文档导入** 或 **拍照识别**
3. 输入题库标题（不填则用文件名）
4. 选择 `.docx` / `.pdf` 文件（或拍照 / 选图）
5. 点击 **开始生成题库**，等待 AI 完成
6. 完成后可选择 **开始练习** 或 **再导一份**

### 3. 拍照识图（本地 OCR 优先）

- 拍照或选图后，应用会先在本机离线识别文字，**不把图片上传到网络**
- 可在 **设置 → 本地文字识别** 切换引擎：
  - **ML Kit（轻量）**：推荐日常印刷体文档，几乎不占额外空间
  - **PP-OCRv6（高精度）**：合适复杂版面、手写笔记（首次识别需加载模型约 1-2 秒）
- 识别出的文字会作为提示词发给大模型，因此 **DeepSeek / 千问等纯文本模型也能处理图片**

### 4. 刷题与错题本

1. 底部 Tab 选 **题库** → 点击题库卡片进入详情
2. 可在详情页 **编辑题目**（增删改、改答案/解析）
3. 点击 **开始练习** 逐题作答，交卷后查看得分与解析
4. 做错的题自动进入 **错题本** Tab
5. 错题本中可标记 **已掌握**、筛选未掌握，或一键 **重练错题**

### 5. 学习统计与历史

- 底部 Tab 选 **学习**，顶部分段控件切换 **学习统计** / **评测历史**
- 统计页可按题库筛选，查看平均正确率、错题掌握度、最近得分走势
- 点击历史记录可直接重新练习对应题库，或导出 PDF 报告

### 6. 分享题库给好友

- 题库卡片点 **分享** ，支持蓝牙分享
- 导入采用增量合并，**不会覆盖本地已有数据**

### 7. 云同步备份（WebDAV）

1. 设置页 → **WebDAV 云同步**
2. 选择服务商（如坚果云）并填写地址、账号、应用密码
3. 点 **备份** 上传，点 **恢复** 下载并增量合并
4. 适合多设备同步或换机迁移
5. 备份统一使用 `.xxt` v2 容器（含配图与四态标记、SHA-256 校验）；云端仅有旧版 `xiaoxin_quiz_backup.json` 时自动回退读取
6. 可开启 **定期自动同步**（1 / 6 / 12 / 24 小时），由 WorkManager 后台调度，仅联网时执行、失败自动重试

---

## 🛠 技术栈

| 领域 | 选型 |
|---|---|
| 语言 | Kotlin 2.2 |
| UI | Jetpack Compose · Material 3 |
| 本地数据库 | Room 2.7 |
| 网络 | OkHttp · Moshi |
| 二维码 | ZXing |
| 本地 OCR | ML Kit 中文识别 + PaddleOCR PP-OCRv6（ONNX Runtime + OpenCV） |
| 图像处理 | Android PdfRenderer · Bitmap |
| 后台任务 | WorkManager (`androidx.work:work-runtime-ktx`) — 后台定时 WebDAV 同步与重试队列 |
| AI 扩展能力 | SSE `reasoning_content` 流式思考回调、DeepSeek 官方 `/user/balance` 余额查询与费用核对辅助、前缀缓存友好系统提示词工具 |
| 最小 SDK | 26（Android 8.0） |
| 目标 SDK | 36 |

### 项目结构

```
xiaoxintiku/
├── app/src/main/java/com/example/
│   ├── MainActivity.kt              # 入口 + NFC 处理
│   ├── data/                        # Room 数据库、实体、QuizCodec
│   ├── model/                       # 题目模型（QuizQuestion / QuizResponse）
│   ├── ocr/                         # 本地 OCR 抽象层（ML Kit / PP-OCRv6）
│   ├── ui/
│   │   ├── MainAppScreen.kt         # 主骨架（悬浮 tab 栏）
│   │   ├── screen/                  # 各页面（导入/题库/详情/练习/错题/学习/设置）
│   │   ├── components/              # iOS 风格组件库（Liquid Glass / 卡片 / 弹窗等）
│   │   ├── theme/                   # 设计令牌（颜色/字体/间距/动效）
│   │   └── QuizViewModel.kt         # 状态与业务逻辑
│   ├── util/                        # AI 客户端、设置、PDF、备份、WebDAV
│   └── paddle/ocr/                  # PaddleOCR Android SDK 源码
├── app/src/main/assets/models/      # PP-OCRv6 模型（det/rec）
├── app/proguard-rules.pro           # R8 混淆规则
├── gradle/libs.versions.toml        # 依赖版本目录
└── app/build.gradle.kts
```

### 应用体积说明

由于内置了 OCR 运行时（ONNX Runtime + OpenCV）与 PP-OCRv6 模型，Release APK 约 **63 MB**（仅 arm64-v8a）。其中：

- ONNX Runtime 17 MB
- OpenCV 23 MB
- ML Kit 识别管线 10 MB
- PP-OCRv6 模型 6 MB
- 其余为业务代码与资源

---

## 🔐 隐私与数据安全

- ✅ API Key、题库数据、学习记录 **全部保存在本机**
- ✅ 拍照/选图导入时，图片 **在本机 OCR 识别，不上传原图**
- ✅ 除调用你配置的 AI API 外，应用不会向任何服务器发送数据
- ⚠️ 仅 **WebDAV 云同步** 会按你的配置上传备份文件到你自己指定的云服务
- ⚠️ 请勿在公开场合分享包含 API Key 的截图或配置

---

## 🏗 开发指引

### 本地构建

```bash
# Debug
./gradlew :app:assembleDebug

# Release（需要上传密钥）
# 通过环境变量注入签名信息：
#   KEYSTORE_PATH=path/to/my-upload-key.jks
#   STORE_PASSWORD=你的store密码
#   KEY_PASSWORD=你的key密码
./gradlew :app:assembleRelease

# 运行单元测试
./gradlew test
```

> 未提供上传密钥时，Release 构建会自动回退到 debug 签名，便于本地安装验证；正式发布请使用真实上传密钥。

### 发布说明

正式发布需准备 Android 上传密钥（`my-upload-key.jks`），并在 GitHub Releases 中附上 APK 与版本说明。版本号位于 `app/build.gradle.kts` 的 `versionCode` / `versionName`。

---

## 📄 开源许可

本项目基于开源社区的力量构建，使用以下开源组件：

- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) — Apache-2.0（PP-OCRv6 Android SDK 与模型）
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) — MIT
- [OpenCV](https://opencv.org/) — Apache-2.0
- [Google ML Kit](https://developers.google.com/ml-kit) — Google API 条款
- [Haze](https://github.com/chrisbanes/haze) — Apache-2.0（Liquid Glass 背景模糊）
- [ZXing](https://github.com/zxing/zxing) — Apache-2.0
- AndroidX / Jetpack Compose / Room / OkHttp / Moshi — Apache-2.0

本项目代码以 [MIT License](LICENSE) 开源；上文所列第三方组件仍适用其各自许可证。请遵守所接入 AI 服务的各自使用条款。

---

## 💬 反馈与贡献

- 发现 Bug 或有建议 → 提 [Issue](https://github.com/xiaoxinproject/xiaoxintiku/issues)
- 欢迎 Fork、PR 与 Star ⭐

