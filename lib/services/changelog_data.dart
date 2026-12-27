class ChangelogEntry {
  final String version;
  final String date;
  final String headline;
  final List<String> changes;

  const ChangelogEntry({
    required this.version,
    required this.date,
    required this.headline,
    required this.changes,
  });
}

/// 更新日志（2.2.0 之后全部更新已整合至 2.3.0）
const List<ChangelogEntry> appChangelog = [
  ChangelogEntry(
    version: '2.5.2',
    date: '2026-12-27',
    headline: '优化蓝牙接收 UI、设备过滤与列表滚动体验',
    changes: [
      '蓝牙接收模式恢复统一的顶部雷达波纹 Hero 卡片视觉，与发送端设计一致',
      '过滤弱信号（RSSI < -82 dBm）及无名称的未知设备，仅无条件保留广播小新题库接收服务的设备',
      '打开接收界面的设备以「接收中」标识置顶并高亮展示；设备列表限制最大高度（260px）并支持区域内上下滑动选择',
    ],
  ),
  ChangelogEntry(
    version: '2.5.1',
    date: '2026-12-27',
    headline: '接入原生 ONNX Runtime 实现端侧 PP-OCRv6（det + rec + CTC）真离线推理',
    changes: [
      '集成 com.microsoft.onnxruntime:onnxruntime-android:1.23.0，新增原生 Kotlin 推理引擎 PpOcrEngine.kt（零 OpenCV 依赖）',
      '完整打通 PP-OCRv6 管线：图像缩放与 ImageNet 归一化、DB 概率图阈值化与 BFS 连通域、unclip 1.4 外扩、按行阅读顺序排序、逐行裁剪 H=48 归一化及 Greedy CTC 解码',
      '自动优先从 ONNX 模型 metadata 读取字符字典，并回退解析 inference.yml character_dict；后台线程推理避免阻塞主界面',
      '模型下载与本地导入同步升级为完整三件套（PP-OCRv6_small_det.onnx、PP-OCRv6_small_rec.onnx、inference.yml），导入或删除后自动释放缓存会话',
    ],
  ),
  ChangelogEntry(
    version: '2.5.0',
    date: '2026-12-27',
    headline: '原生 BLE 双向传题库、PDF 试卷排版升级、全量 AI 质检与 Diff 预览、代码清理',
    changes: [
      'BLE 原生双向传输：新增 Android 原生 BLE 外设广播与 GATT Server（MethodChannel），接收端可被扫描并直接接收分片数据包；发送端支持等待蓝牙状态就绪、动态请求 MTU 分片以及多题库打包（xxtk-bundle）直传',
      'PDF 导出排版升级：支持将题干内嵌图片渲染进 PDF，新增试卷抬头信息栏（姓名/班级/学号/得分）、多题型自动分组与 A4 页脚页码',
      'AI 题库质检升级：取消前 25 题限制改为全量分批复核，新增修改前后 Diff 对比预览并支持应用选项修改',
      'PP-OCRv6 接口预留与回退说明：补充原生 ONNX/RapidOCR MethodChannel 钩子与本地模型完整性校验；当前包未内置 libonnxruntime.so 与检测模型时自动回退至内置 ML Kit 中文识别并记录回退原因',
      '代码清理：移除题库详情页残留的无效字段与死代码块，完成全量静态核查',
    ],
  ),
  ChangelogEntry(
    version: '2.3.0',
    date: '2026-12-27',
    headline: '双入口 AI 制题、本地 OCR 设置、外接键盘与大屏适配、LaTeX 与图片题库全面升级',
    changes: [
      'AI 制题双入口与本地 OCR：制题入口拆分为「拍照生成」（支持连续拍多张与相册多选）和「文档生成」（支持 PDF/TXT/MD/DOC/DOCX/PPT/PPTX）；设置页新增本地 OCR 独立入口，支持直传 AI、内置 ML Kit 中文识别及百度 PP-OCRv6（魔搭国内按需下载、带进度条与取消保护；当前包未接入 ONNX 推理时平滑回退 ML Kit）',
      '图片题库与 .xxt v2 打包：修复题库与编辑界面插入图片失败问题，.xxt 容器支持将题目图片一并打包传输与还原；AI 制题支持引用资料图片并在确有必要时按需检索配图',
      '外接键盘与大屏横屏适配：全局检测物理/蓝牙外接键盘，仅在连接使用时显示浅色键帽提示徽标（支持刷题快捷键 1-4 / A-F / 方向键 / 空格 / F / G / M / R）；自动适配平板横屏与大屏缩放布局',
      'LaTeX 公式渲染全面加固：覆盖题干、选项、解析、挖空文本及已展开胶囊，支持 \\(...\\) / \\[...\\] / \$\$...\$\$ / \$...\$ 与双反斜杠归一化，并修复纯文本兜底误删集合花括号问题',
      '刷题、错题与闪卡体验优化：练习结果 PDF 导出补齐字体超时与回退机制；「高频错题」归入筛选标签栏；错题重练支持弹窗选择 6 种练习模式；背题模式精简为单一遮罩开关；闪卡「AI 解析」升级为「AI 助手」，支持实时提取重点并生成挖空遮罩',
      '界面精简与问题修复：精简各界面冗余功能说明文字；修复制作题库选图后点击下一步闪退、AI 模型不可用/域名解析友好报错与多模型容错切换；修复闪卡 AI 助手按钮键位图标被拉高的问题；补齐异步 mounted 保护、修复 PP-OCRv6 下载取消重复关闭流、移除未使用方法并补充 Android 12+ 蓝牙 neverForLocation 权限标记',
    ],
  ),
  ChangelogEntry(
    version: '2.2.0',
    date: '2026-12-27',
    headline: 'Flutter 安卓正式版大更新：分段出题与断点保护、全弹窗毛玻璃重绘、多模型配置与视觉全面对齐',
    changes: [
      'AI 分段出题与断点保护：长资料按 ~3200 字智能切段、多题量按每批 ≤10 题自动拆批并跨批去重；每完成一批立即写入本地快照，中途取消或异常仍完整保留已生成题目，不再浪费 token',
      'AI 出题提示词与解析增强：将 questions 前置并精简 summaryMarkdown，新增三级解析兜底（剔除 <think> 思考块、自动修复非法 LaTeX 反斜杠/换行/尾随逗号、截断时逐题抢救完整题目）及失败自动重试一次',
      'AI 同供应商多模型与按模型计费：支持同一供应商保存多个模型并单独设置价格，自动拉取模型弹出可搜索、上下滑动、多选的二级底栏；AI 制题支持同供应商多选模型及精确选择主汇总模型；答题 AI 解析栏上方新增模型切换条',
      'AI 生成等待界面重绘：百分比圆环与整张等待卡片支持随「普通 / 磨砂质感 / 液态玻璃」三种材质动态变化，新增极光背景球、渐变进度条、独立指标卡与严格限定在已完成百分比区间内顺时针流淌的白色流线光束',
      '全界面二级/三级弹窗统一重绘：新增统一毛玻璃缩放弹窗、圆角输入弹窗与图标卡片底部选择面板，全面替换原生 AlertDialog/SimpleDialog，修复「静夜砚黑」主题按钮文字对比度与 12 处输入框控制器内存泄漏',
      '题库管理、收藏与传输优化：支持题库集重命名与删除，学情分析支持按指定题库或题库集筛选；修复答题收藏按钮状态不同步问题并将「只练收藏」移入开始练习弹窗；蓝牙传题库改为手动勾选并支持全选/清空，主页长按题库拆分为「蓝牙传输」与「系统分享文件 (.xxt)」；导入中心合并为仅支持 .xxt / .json 的统一入口',
      '设置、关于应用与检查更新：关于应用图标替换为 App Logo，点击自动跳转/分享 GitHub 项目链接；重绘检查更新悬浮窗，支持国内镜像加速拉取并新增「直接下载」按钮；默认提示词卡片新增显式「保存」按钮；修复自带供应商无法删除与第三方提供商测试连通性失败问题',
      '合并小程序 2.1.1beta 与 Flutter 移植增强：1:1 复刻 19 个页面与 WXSS 视觉，整合闪卡挖空遮罩及位置持久化编辑、Word/PDF 文档提取、WebDAV 云同步（.xxt v2）、Gemini 原生协议、DeepSeek 余额查询、增强 Markdown/公式排版及原题/报告 PDF 导出',
    ],
  ),
  ChangelogEntry(
    version: '2.1.0beta',
    date: '2026-12-26',
    headline: '2.1 Beta：200MB 大容量存储、强化闯关、草稿纸、挖空与 FSRS',
    changes: [
      '题库、错题与练习记录升级至大容量本地文件存储，自动兼容旧数据',
      '新增强化闯关模式，答错滞后重答直至掌握，并支持选项乱序与优先选题',
      '做题页新增半透明手写草稿板，支持红/黑/蓝画笔、撤销与清空',
      '新增背诵挖空遮罩 {{c1::答案::提示}}',
      '错题复习升级为 FSRS v4.5 间隔重复调度，支持考前冲刺与顽固题识别',
    ],
  ),
];
