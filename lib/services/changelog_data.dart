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
    version: '3.1.0',
    date: '2027-01-02',
    headline: '全局材质通透增强、极简键帽提示重构与刷题手写草稿板',
    changes: [
      '新增半透明手写草稿板 ScratchpadOverlay（quiz_screen 顶栏笔图标一键开启）：支持 3 色画笔、粗细切换、橡皮擦、撤销、清空与悬浮毛玻璃胶囊工具栏',
      '按极简轮廓键帽规范重构 KeyHintBadge：单键为 20×20 柔和圆角方框（1/2/3/4 垂直居中置于选项最右侧），Space/← 等组合键为轻盈圆角长框',
      '增强 GlassCard 在液态玻璃（blurSigma 36）与磨砂（0.58/0.42）模式下的通透度；新增 glassSurfaceColor() 并覆盖 quiz_screen 与 result_screen 原先纯色 p.card 的顶栏、底栏、题卡、选项与浮层',
    ],
  ),
  ChangelogEntry(
    version: '3.0.4',
    date: '2027-01-02',
    headline: '修复进入多选模式后无法拖拽排序的问题',
    changes: [
      '首页多选模式下重新开启 ReorderableDelayedDragStartListener(enabled: true)，勾选期间仍可长按拖动调整题库顺序',
    ],
  ),
  ChangelogEntry(
    version: '3.0.3',
    date: '2027-01-01',
    headline: '补齐全局边缘渐隐、返回手势退出多选与 SnackBar 队列/错误清洗',
    changes: [
      '首页多选模式接入 PopScope 拦截系统返回手势，侧滑返回优先退出多选而非直接退回桌面',
      '在 mini_components.dart 新增 formatUserError() 与 showQuickSnackBar()；全项目 SnackBar 统一先 clearSnackBars() 再弹出，并清洗原始异常外壳',
      '补齐 ai_source_hub、subscriptions、lan_pk、editor、maker、error_diagnosis、oral_practice、import、paper_sync 9 个页面的顶部/底部平滑边缘渐隐',
    ],
  ),
  ChangelogEntry(
    version: '3.0.2',
    date: '2027-01-01',
    headline: '首页多选改为长按不动触发，移除常驻「多选」按钮',
    changes: [
      '移除首页「我的题库」栏右侧常驻的「多选」按钮，仅在多选态显示「取消」',
      '长按任意题库卡片保持不动（420ms）自动进入多选模式、轻震反馈并在右侧默认勾选该题库；之后点击其他题库即可继续多选',
      '按住并拖动（位移 > 10px）仍保持原有的拖拽排序体验，互不冲突',
    ],
  ),
  ChangelogEntry(
    version: '3.0.1',
    date: '2027-01-01',
    headline: '修复热点连接后下载超时（HOTSPOT_HTTP_ERROR）',
    changes: [
      '接收端 WifiHotspotHelper.kt 改为优先读取当前绑定热点网络的 DHCP 服务器与路由网关 IPv4，自动按顺序探测网关 / 口令地址 / 192.168.43.1 / 192.168.49.1（3.5s 单次超时 + 自动重试 1 次）',
      '发送端开启本地热点后等待 450ms 再探测 IP，并优先识别 ap / softap / swlan / p2p / 非 wlan0 热点网卡，避免误取校园网 wlan0 地址',
      '优化 PlatformException 错误文案提取，提示更清晰',
    ],
  ),
  ChangelogEntry(
    version: '3.0.0',
    date: '2027-01-01',
    headline: '上线桌面「微复习」可交互小组件与通知栏直接答题卡片，版本升级至 3.0.0',
    changes: [
      '新增 4×2 桌面「微复习 · 今日一题」可交互小组件（MicroReviewWidgetProvider），支持直接在桌面点选 A/B/C/D 即时判题与一键换题',
      '新增通知栏直接答题卡片，复用同一套自定义 RemoteViews 布局，展开即可作答并切换下一题；设置页新增「微复习通知卡片 · 发送一条」快捷入口',
      '优先同步 FSRS 错题/到期单选题队列，桌面与通知栏作答写入待回放队列，下次启动 App 自动回放并更新今日打卡、错题本与 FSRS 曲线',
    ],
  ),
  ChangelogEntry(
    version: '2.9.4',
    date: '2027-01-01',
    headline: '全局边缘渐隐统一、刷题计时局部刷新、异常日志清理与单测补全',
    changes: [
      '新增可复用 EdgeFadeOverlay 组件，补齐 stats_screen、detail_screen、wrong_screen、llm_settings_screen、ocr_settings_screen、ai_review_screen 的顶部/底部边缘渐隐',
      '为 ai_review_screen 补齐 maxWidth: 760 平板横屏居中限宽',
      '将 quiz_screen 计时器改为 ValueNotifier<int> + ValueListenableBuilder 局部刷新，避免每秒整页 setState 重建',
      '清理 lib/ 内全部 29 处空 catch {} 为带模块标签的 debugPrint 日志；android/app/build.gradle 支持读取可选 key.properties 正式签名并附 android/key.properties.example 模板',
      '新增 test/hotspot_share_info_test.dart 覆盖 XXTWIFI: 口令编解码与直连 URL 解析',
    ],
  ),
  ChangelogEntry(
    version: '2.9.3',
    date: '2027-01-01',
    headline: '无损安装包瘦身：开启 .so 压缩、中英资源裁剪与 R8 规则收紧',
    changes: [
      '在 android/app/build.gradle 启用 packaging.jniLibs.useLegacyPackaging = true，压缩 APK 内原生 .so 库以降低下载体积，完整保留双离线 OCR 引擎与 PDF 回退',
      '配置 resourceConfigurations 仅保留 zh / zh-rCN / en 语言资源，排除多余 META-INF 与调试元数据',
      '收紧 proguard-rules.pro，移除过于宽泛的 com.google.android.gms.** 全量保留规则',
    ],
  ),
  ChangelogEntry(
    version: '2.9.2',
    date: '2027-01-01',
    headline: '修复 Wi-Fi 热点直连失败，重构快传界面与精简文案',
    changes: [
      '修复 WifiHotspotHelper.kt 在连接 AndroidShare_ 等本地热点时的失败问题：补充 Wi-Fi 开关检测、移除 NET_CAPABILITY_VALIDATED、传入 timeoutMs 并增加 WPA2→WPA3 回退',
      '替换原默认橘色 SegmentedButton 为现代滑动胶囊切换器（AnimatedAlign + AnimatedSwitcher）',
      '题库长复选列表收起为紧凑摘要卡片 + 可搜索/分组筛选的 DraggableScrollableSheet，并新增「已连热点，直接下载」回退按钮',
      '移除多余说明文字与重复页头，补充顶部/底部平滑边缘渐隐并统一按钮高度为 48dp',
    ],
  ),
  ChangelogEntry(
    version: '2.9.1',
    date: '2027-01-01',
    headline: '重构六种模式刷题结算页，同步悬浮胶囊底栏与边缘渐隐',
    changes: [
      '重做 result_screen.dart 六种模式结算视图，采用极简文案、充足留白与顶部/底部平滑边缘渐隐',
      '底栏改为与主页 FloatingCapsuleTabBar 材质同步的悬浮胶囊，并统一 3 个操作按钮高度为 52dp',
    ],
  ),
  ChangelogEntry(
    version: '2.9.0',
    date: '2027-01-01',
    headline: '新增 Android 原生矢量 PDF 导出引擎',
    changes: [
      '新增 NativePdfRenderer.kt（基于 PdfDocument + StaticLayout + Canvas），通过 MethodChannel 接入 pdf_exporter.dart',
      '导出失败时自动回退至 Printing.convertHtml，兼顾清晰度与兼容性',
    ],
  ),
  ChangelogEntry(
    version: '2.8.3',
    date: '2027-01-01',
    headline: '首页分组与多选栏补齐快传入口',
    changes: [
      '在首页分组菜单与多选底栏新增 Wi-Fi 热点快传快捷入口',
    ],
  ),
  ChangelogEntry(
    version: '2.8.2',
    date: '2027-01-01',
    headline: '题库详情与首页卡片菜单补齐快传/PK 入口',
    changes: [
      '在 detail_screen 与 home_screen 单题库更多菜单中新增「Wi-Fi 热点快传」与「局域网实时 PK」入口',
    ],
  ),
  ChangelogEntry(
    version: '2.8.1',
    date: '2027-01-01',
    headline: '修复多页面 UI 审计问题与徽章溢出',
    changes: [
      '修复 subscriptions、lan_transfer、error_diagnosis、oral_practice、paper_sync、lan_pk 六个页面的布局与溢出问题',
      '为 app_theme.dart 中的 PillBadge 补充 Flexible 与省略号保护',
    ],
  ),
  ChangelogEntry(
    version: '2.8.0',
    date: '2027-01-01',
    headline: '上线六大创新学习功能：错题根因图谱、变式题裂变、口述踩点批改、动态预算、纸质卷联动与实时 PK',
    changes: [
      '新增错题根因图谱（概念混淆/公式记错/审题粗心/计算失误）与章节×错因热力图，支持一键生成薄弱错因特训',
      '新增同考点变式题裂变（AI 智能改写数值/干扰项 + 离线选项乱序回退），答题解析区一键插入后续队列',
      '新增口述背诵踩点批改引擎，兼容系统语音听写输入并标出已踩中与遗漏采分点',
      '新增考试倒计时动态复习预算引擎，自动计算今日到期复习/错题巩固/新题推进题量',
      '新增纸质试卷反向联动，支持导出题号映射码与批量输入错题号回流错题本',
      '新增做题犹豫度埋点（自动标记「低信心已对」）与局域网实时 PK / 同步带背模式',
    ],
  ),
  ChangelogEntry(
    version: '2.7.5',
    date: '2027-01-01',
    headline: '修复拖动排序松手回弹闪烁与抬起时卡片变白色差问题',
    changes: [
      'reorderFilteredBanks 改为先同步更新内存列表并 notifyListeners()，再异步落盘保存，消除松手瞬间跳回旧顺序的闪动',
      '拖动代理卡片表面改为匹配当前主题/背景的柔和渐变（不再闪为纯白），并移除与外层重复的内阴影',
    ],
  ),
  ChangelogEntry(
    version: '2.7.4',
    date: '2027-01-01',
    headline: '修复空答案误判为正确、选择题背题标绿缺失与题目图片闪烁跳动问题',
    changes: [
      '修复做题模式下未作答直接点击提交时被误判为正确的问题（选择题与填空/简答均要求非空作答与非空标准答案）',
      '增强 Question.fromJson 兼容解析字母格式答案（如 B / AB）与选项文本匹配，修复背题模式参考答案显示暂无且未标绿的问题',
      '背题/解析态下正确选项的字母圆标同步变为绿色，错选圆标变为红色',
      '缓存题目 base64 图片解码实例并固定单图展示高度与居中对齐，启用 gaplessPlayback 消除刷新闪烁与高度跳动',
    ],
  ),
  ChangelogEntry(
    version: '2.7.3',
    date: '2027-01-01',
    headline: '修复本地热点权限缺失与回退到蜂窝网络 IP 的问题',
    changes: [
      '开启热点与蓝牙握手前自动申请附近设备、位置与蓝牙运行时权限',
      '过滤蜂窝网络接口（rmnet/ccmni 等），避免生成无法访问的 10.x 蜂窝地址',
      '热点启动失败时直接展示具体原因，便于定位权限或系统热点冲突问题',
    ],
  ),
  ChangelogEntry(
    version: '2.7.2',
    date: '2027-01-01',
    headline: '彻底修复首页长按拖动题库卡片时的矩形白边与落位偏移问题',
    changes: [
      '为 GlassCard 新增 enableBlur 控制，拖动代理卡片在 Overlay 中使用同色系无模糊圆角表面，避免 BackdropFilter 溢出产生白色矩形框',
      '将底部间距移出阴影与 Material 裁切层，圆角阴影与卡片严格贴合，落位缩放居中更自然',
    ],
  ),
  ChangelogEntry(
    version: '2.7.1',
    date: '2026-12-31',
    headline: 'Wi-Fi 快传新增蓝牙自动握手，免手动复制热点口令',
    changes: [
      '发送端开启本地热点后自动通过 BLE FFE2 特征值广播 XXTWIFI 热点口令',
      '接收端新增「蓝牙自动发现并接收」按钮，自动扫描读取热点口令并调用系统切网直连下载',
      '保留手动粘贴口令与同一 Wi-Fi 直传地址作为回退方式，兼容不同机型与权限场景',
    ],
  ),
  ChangelogEntry(
    version: '2.7.0',
    date: '2026-12-31',
    headline: '新增安卓桌面小组件、题库订阅增量更新与 Wi-Fi 热点快传',
    changes: [
      '新增安卓桌面学习进度小组件，实时展示今日刷题进度、待复习错题数与题库数量',
      '新增题库订阅与增量更新，支持绑定直链 .xxt / .json 并按 SHA-256 自动去重同步',
      '新增 Wi-Fi 热点快传，发送端自动开启本地临时热点生成口令，接收端自动连接热点并高速接收题库',
      '优化导入中心入口布局，新增热点快传与题库订阅快捷卡片',
    ],
  ),
  ChangelogEntry(
    version: '2.6.2',
    date: '2026-12-31',
    headline: '修复拖动排序图标变色与动画跳动、选项乱序移至题库设置、提示条避让底栏',
    changes: [
      '首页题库图标配色改为基于题库 ID 的稳定哈希，拖动排序时不再随位置跳变颜色',
      '优化长按拖动 proxyDecorator 直接复用传入 child 并移除重复底部留白，落位动画更顺滑',
      '将「选项乱序」开关从题库详情页移至设置页新增的「题库设置」卡片',
      '为全局 SnackBar 增加底部避让间距，修复检查更新等错误提示被悬浮底栏遮挡的问题',
    ],
  ),
  ChangelogEntry(
    version: '2.6.1',
    date: '2026-12-31',
    headline: '蓝牙接收选集、拖动排序动画与白边修复、动态边缘渐隐遮罩',
    changes: [
      '蓝牙接收题库完成后弹出悬浮窗口，支持选择目标题库集或当场新建题库集',
      '多选操作栏按钮精简为「移动」并加 FittedBox 防裁切，不再显示「移...」',
      '修复长按拖动题库卡片时的矩形白边问题，自定义透明缩放阴影过渡并支持多选状态下拖动排序',
      '题库详情右上角「更多」菜单改为与全局一致的圆角与材质弹窗',
      '为首页题库集横滑条、详情页题型/章节/标签横滑条及错题页排序条新增动态边缘渐隐遮罩',
    ],
  ),
  ChangelogEntry(
    version: '2.6.0',
    date: '2026-12-31',
    headline: '修复背题模式弹窗按钮排版、支持题库长按拖动排序与导入/多选移入题库集',
    changes: [
      '修复背题模式弹窗中「开始练习（XX 题）」按钮文字换行与裁切问题（自适应单行显示并优化按钮比例）',
      '首页题库列表支持长按拖动调整排序并自动持久化保存，卡片右侧新增快捷菜单按钮',
      '导入题库（文件或粘贴 JSON）完成后弹出悬浮窗口，可直接选择目标题库集或当场新建题库集',
      '首页多选操作栏新增「移入集」按钮，支持勾选多个题库批量归类到指定题库集',
    ],
  ),
  ChangelogEntry(
    version: '2.5.9',
    date: '2026-12-29',
    headline: '修复双端蓝牙互传、版本号同步与全页面 UI 细节优化',
    changes: [
      '优化安卓端 GATT 服务端：等待服务注册完成再开启广播，补齐设备名广播与实时接收进度回传',
      '修复小程序向安卓端发送题库时选择题答案索引字段（correctOptionIndices）未兼容的问题',
      '优化接收大体积带图题库时的内存性能（消除逐包全量拷贝），发送端改为先发现服务再协商 MTU',
      '优化全站最小字号、圆角进度条、水波纹触控反馈与动画/图表重绘隔离（RepaintBoundary）',
      '统一关于应用与各模块版本号来源为 kCurrentAppVersion（v2.5.9）',
    ],
  ),
  ChangelogEntry(
    version: '2.5.8',
    date: '2026-12-28',
    headline: '蓝牙大题库传输优化、多选同步修复与 PDF 导出提速',
    changes: [
      '修复多选题库与详情菜单进入蓝牙分享页时未同步所选题库的问题',
      '优化 PDF 导出：HTML 构建移至后台 Isolate，精简打印样式并提升渲染速度',
      '优化蓝牙发送 LEN 长度头与 ACK 流控，降低大体积带图题库传输中断概率',
    ],
  ),
  ChangelogEntry(
    version: '2.5.7',
    date: '2026-12-27',
    headline: '悬浮进度窗可拖动跨边液滴动画、修复重复返回键与后台切回消失问题',
    changes: [
      '修复题库生成等待页出现两个返回键且下方圆形返回键无效的问题，仅保留顶部导航栏返回键',
      '升级后台生成悬浮进度窗：进入等待页自动隐藏、退出即重新显示；监听应用生命周期修复切回前台后悬浮窗消失问题',
      '悬浮进度窗支持上下拖动与左右跨边吸附，脱离与接触屏幕边缘时呈现水滴拉丝脱离与回弹吸附动画，位置实时记忆',
      'OCR 设置页已下载 PP-OCRv6 模型时移除冗余「启用 PP-OCRv6」按钮，仅保留「删除模型」按钮（点击卡片即可切换启用）',
    ],
  ),
  ChangelogEntry(
    version: '2.5.6',
    date: '2026-12-27',
    headline: '深色模式色彩自适应修复、极简文案统一与小字号可读性优化',
    changes: [
      '修复做题与闪卡页在深色模式下部分硬编码浅色背景刺眼的问题（收藏标签、答案与解析徽章、正确答案卡片与未配置模型提示横幅统一随主题色自适应）',
      '统一精简各界面残留的括号说明文案（更新源镜像、一键生成挖空遮罩、补充说明或粘贴文本、章节、解析）',
      '将遗忘曲线坐标刻度与做题页 9.5px 微字号统一提升至 10.0px，提升小屏可读性',
    ],
  ),
  ChangelogEntry(
    version: '2.5.5',
    date: '2026-12-27',
    headline: '优化后台生成浮窗、无拖尾圆环、闪卡动画与挖空遮罩体验',
    changes: [
      '题库生成进度圆环改为无拖尾简洁圆弧设计，移除标题右侧三个跳动圆点',
      '新增后台生成与右侧悬浮进度胶囊：中途点击返回不暂停任务，点击浮窗或重新进入生成页可随时恢复进度界面',
      '生成完成后选择「留在当前」将停留在 100% 完成等待页面，并内置「留在当前 / 返回首页」按钮',
      '挖空「点击显隐」遮罩跟随应用主题颜色与材质（纯色/磨砂/液态玻璃）动态变化；翻转闪卡至背面后解析区遮罩自动显示答案',
      '修复点击翻卡/切题按钮时卡片切换动画方向固定不变的问题，左右按钮方向与手势滑动保持一致',
      '精简「个人笔记」标题并移除括号说明，左侧新增等高矢量钢笔图标',
    ],
  ),
  ChangelogEntry(
    version: '2.5.4',
    date: '2026-12-27',
    headline: '增强磨砂与液态玻璃效果、升级蓝牙动效与学情双图表、PDF 与包体积优化',
    changes: [
      '全局增强磨砂质感（frosted）与液态玻璃（liquid）模糊及高光通透度，底部悬浮胶囊导航栏叠加玻璃渐变与外阴影层次',
      '设置页更新源镜像改为单行横向左右滑动切换；「关于应用」副标题精简为仅显示「小新题库 v2.5.4」',
      '蓝牙页精简：移除接收端「接收端在线」「自动接收导入」标签及口令码导入卡片，移除发送端引导副标题；重做多层扩散波纹与旋转雷达扫描动效',
      '学情分析页新增「成绩走势」（最近 10 次折线图）与「近 7 天正确率」（柱状图），并支持随「全部 / 题库集 / 单个题库」筛选实时联动',
      'PDF 导出优化：题目按题型单次 O(n) 分组、常规文本快路径跳过无公式正则解析、增加 CSS 布局隔离与图片同步解码',
      '应用体积优化：Release 构建开启 R8 代码混淆与资源压缩，新增 ProGuard 规则保护 ONNX Runtime / ML Kit，并精简为手机端 arm64-v8a ABI',
    ],
  ),
  ChangelogEntry(
    version: '2.5.3',
    date: '2026-12-27',
    headline: '修复多选题库合并分享、新增 AI 拆分多题库生成与进度光环优化',
    changes: [
      '修复首页多选题库点击分享时仅导出第一个题库的问题，改为打包合并为单个 .xxt v2 文件分享',
      '参考 Apple Activity Ring 与 Material 3 Expressive 规范重构等待界面顺时针光束拖尾，拉长渐变尾迹并在前端补齐实心圆弧端帽，消除直线切边',
      '新增「拆分生成多个题库」功能：支持用户自定义按单元或知识点拆分规则与数量，内容较长时自动分解并逐个生成归入同一题库集',
      '优化题库生成完成流程，不再自动强制跳转至题库详情页，改为弹窗提示返回首页或留在当前页',
      '精简资料选择页与本地 OCR 设置页界面文案，移除冗余按钮及括号说明，已启用模型卡片仅保留「删除模型」按钮',
      '修复底部悬浮胶囊导航栏图标与文字在气泡指示器内偏上未居中的问题',
    ],
  ),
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
