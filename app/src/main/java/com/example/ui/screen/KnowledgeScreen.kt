package com.example.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.knowledge.KnowledgeBase
import com.example.knowledge.KnowledgeNode
import com.example.knowledge.KnowledgeService
import com.example.ui.QuizViewModel
import com.example.ui.components.EmptyState
import com.example.ui.components.GlassCard
import com.example.ui.components.LargeTitleScaffold
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import kotlin.math.cos
import kotlin.math.sin

/**
 * C4：知识库页 —— 展示知识库列表，支持提炼（由题库生成）、查看大纲、
 * 神经图谱（力导向布局 + 双指缩放/拖动）、按知识点 AI 定制出题与掌握度报告。
 */
@Composable
fun KnowledgeScreen(viewModel: QuizViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    // 系统返回键：回到「学习」页，而不是直接退出应用
    BackHandler { onClose() }
    val bases by viewModel.knowledgeBases.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val taskMessage by viewModel.aiTaskMessage.collectAsStateWithLifecycle()

    var selectedBaseId by remember { mutableStateOf<String?>(null) }
    val selectedBase = remember(bases, selectedBaseId) {
        selectedBaseId?.let { id -> bases.firstOrNull { it.id == id } }
    }
    var showGraph by remember { mutableStateOf(false) }
    var showGenerateDialog by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.reloadKnowledgeBases() }

    LargeTitleScaffold(
        title = "知识库",
        subtitle = if (bases.isEmpty()) "从题库提炼知识点树" else "共 ${bases.size} 个知识库",
        actions = {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(AppTheme.colors.fillSecondary)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回", modifier = Modifier.size(20.dp))
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.pageHorizontal)
                .padding(bottom = Spacing.floatingTabClearance)
        ) {
            if (taskMessage.isNotBlank()) {
                Text(
                    text = taskMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = Spacing.xs)
                )
            }
            selectedBase?.let { base ->
                baseDetail(
                    base = base,
                    onBack = { selectedBaseId = null },
                    onGraph = { showGraph = true },
                    onGenerate = { showGenerateDialog = true },
                    onDelete = {
                        viewModel.deleteKnowledgeBase(base.id)
                        selectedBaseId = null
                    }
                )
            } ?: run {
                // 从题库提炼入口
                GlassCard(contentPadding = Spacing.md) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "从题库提炼知识库",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(Spacing.xxs))
                        Text(
                            text = "选择已有题库，AI 会将考点提炼为树状知识点",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.secondaryLabel
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        documents.forEach { doc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(Radius.xs))
                                    .background(AppTheme.colors.fillSecondary)
                                    .clickable { viewModel.extractKnowledgeFromDocument(doc) }
                                    .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(Spacing.xxs))
                                Text(
                                    text = doc.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("提炼", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
                if (bases.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.Hub,
                        title = "暂无知识库",
                        description = "从上方选择题库进行 AI 提炼",
                        modifier = Modifier.padding(top = Spacing.lg)
                    )
                } else {
                    bases.forEach { base ->
                        GlassCard(
                            onClick = { selectedBaseId = base.id },
                            contentPadding = Spacing.md,
                            modifier = Modifier.padding(bottom = Spacing.xs)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Hub,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(Spacing.xs))
                                    Text(
                                        text = base.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "掌握度 ${(base.averageMastery * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.height(Spacing.xxs))
                                Text(
                                    text = "${base.nodes.size} 个知识点 · ${base.rootCount} 个一级主题" +
                                        if (base.sourceDocTitle.isNotBlank()) " · 来自《${base.sourceDocTitle}》" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppTheme.colors.secondaryLabel
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedBase?.let { base ->
        if (showGraph) {
            KnowledgeGraphDialog(base = base, onDismiss = { showGraph = false })
        }
        if (showGenerateDialog) {
            KnowledgeGenerateDialog(
                base = base,
                viewModel = viewModel,
                onDismiss = { showGenerateDialog = false },
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.baseDetail(
    base: KnowledgeBase,
    onBack: () -> Unit,
    onGraph: () -> Unit,
    onGenerate: () -> Unit,
    onDelete: () -> Unit,
) {
    GlassCard(contentPadding = Spacing.md) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = base.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "返回列表",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onBack)
                )
            }
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "整体掌握度 ${(base.averageMastery * 100).toInt()}% · ${base.nodes.size} 个知识点",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
            Spacer(Modifier.height(Spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "神经图谱",
                    icon = Icons.Default.Hub,
                    style = PillButtonStyle.Tinted,
                    onClick = onGraph,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "AI 出题",
                    icon = Icons.Default.AutoAwesome,
                    style = PillButtonStyle.Primary,
                    onClick = onGenerate,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "薄弱点报告：\n" + KnowledgeService.masteryReport(base),
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
        }
    }
    Spacer(Modifier.height(Spacing.sm))

    // 树状大纲
    val nodes = base.nodes
    nodes.filter { it.parentId == null }.forEach { root ->
        KnowledgeNodeItem(base = base, node = root, depth = 0, visited = emptySet())
    }

    Spacer(Modifier.height(Spacing.sm))
    PillButton(
        text = "删除该知识库",
        icon = Icons.Default.Delete,
        style = PillButtonStyle.Neutral,
        onClick = onDelete,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun KnowledgeNodeItem(
    base: KnowledgeBase,
    node: KnowledgeNode,
    depth: Int,
    visited: Set<String> = emptySet(),
) {
    if (node.id in visited || depth > 20) return
    val nextVisited = visited + node.id
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (depth * 12).dp, top = 3.dp, bottom = 3.dp)
                .clip(RoundedCornerShape(Radius.xs))
                .background(AppTheme.colors.fillSecondary)
                .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = node.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (node.content.isNotBlank() && depth <= 1) {
                    Text(
                        text = node.content.take(60),
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.tertiaryLabel,
                        maxLines = 2
                    )
                }
            }
            Text(
                text = "${(node.mastery * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (node.mastery >= 0.6f) AppTheme.colors.success else AppTheme.colors.danger
            )
        }
        base.childrenOf(node.id).forEach { child ->
            KnowledgeNodeItem(base = base, node = child, depth = depth + 1, visited = nextVisited)
        }
    }
}

/**
 * 神经图谱：简单力导向（弹簧-斥力）布局，支持双指缩放与拖动。
 */
@Composable
fun KnowledgeGraphDialog(base: KnowledgeBase, onDismiss: () -> Unit) {
    val nodes = base.nodes
    // 预计算布局：根节点在中心，子节点按层级分布在同心圆上（稳定且无需逐帧模拟）
    val positions = remember(base.id, nodes.size) {
        val result = HashMap<String, Offset>()
        val levels = HashMap<String?, List<KnowledgeNode>>()
        nodes.forEach { n -> levels[n.parentId] = (levels[n.parentId] ?: emptyList()) + n }
        val placed = HashSet<String>()
        fun place(children: List<KnowledgeNode>, parentPos: Offset, radius: Float, depth: Int) {
            if (depth > 20) return
            val validChildren = children.filter { it.id !in placed }
            val count = validChildren.size
            validChildren.forEachIndexed { i, n ->
                placed.add(n.id)
                val angle = if (count == 1) 0.0 else (2 * Math.PI * i / count) + depth * 0.4
                val pos = Offset(
                    parentPos.x + (cos(angle) * radius).toFloat(),
                    parentPos.y + (sin(angle) * radius).toFloat()
                )
                result[n.id] = pos
                place(levels[n.id] ?: emptyList(), pos, radius * 0.55f, depth + 1)
            }
        }
        val roots = nodes.filter { it.parentId == null }
        place(roots, Offset(0f, 0f), 260f, 0)
        result
    }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var selectedNode by remember { mutableStateOf<KnowledgeNode?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.md)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "神经图谱 · ${base.name}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "关闭",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onDismiss)
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            val labelColorArgb = MaterialTheme.colorScheme.onSurface.toArgb()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(AppTheme.colors.fillSecondary)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(0.5f, 3f)
                            offset += pan
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f + offset.x
                    val cy = size.height / 2f + offset.y
                    val nodeColor = androidx.compose.ui.graphics.Color(0x4D2A6BF2)
                    // 边
                    for (n in nodes) {
                        val parent = n.parentId ?: continue
                        val a = positions[n.id] ?: continue
                        val b = positions[parent] ?: continue
                        drawLine(
                            color = nodeColor.copy(alpha = 0.35f),
                            start = Offset(cx + a.x * scale, cy + a.y * scale),
                            end = Offset(cx + b.x * scale, cy + b.y * scale),
                            strokeWidth = 2f
                        )
                    }
                    // 节点
                    val paint = android.graphics.Paint().apply {
                        isAntiAlias = true
                        textSize = 26f
                        color = labelColorArgb
                    }
                    for (n in nodes) {
                        val p = positions[n.id] ?: continue
                        val x = cx + p.x * scale
                        val y = cy + p.y * scale
                        val m = n.mastery
                        val radius = 10f + 12f * m
                        drawCircle(
                            color = when {
                                m >= 0.7f -> androidx.compose.ui.graphics.Color(0xFF43A047)
                                m >= 0.4f -> androidx.compose.ui.graphics.Color(0xFFFB8C00)
                                else -> androidx.compose.ui.graphics.Color(0xFFE53935)
                            },
                            radius = radius,
                            center = Offset(x, y)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = radius,
                            center = Offset(x, y),
                            style = Stroke(width = 1.5f)
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            n.title.take(8),
                            x + radius + 4f,
                            y + 8f,
                            paint
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xxs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "双指缩放 · 拖动平移",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.tertiaryLabel,
                    modifier = Modifier.weight(1f)
                )
            }
            nodes.take(6).forEach { n ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(AppTheme.colors.fillSecondary)
                        .clickable { selectedNode = n }
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = n.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(n.mastery * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.secondaryLabel
                    )
                }
            }
            selectedNode?.let { n ->
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = "${n.title}\n${n.content.take(200)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel
                )
            }
        }
    }
}

/** 按知识点 AI 定制出题弹窗。 */
@Composable
fun KnowledgeGenerateDialog(base: KnowledgeBase, viewModel: QuizViewModel, onDismiss: () -> Unit) {
    var countText by remember { mutableStateOf("10") }
    var style by remember { mutableStateOf("") }
    var rootId by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.md)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "AI 定制出题",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "根据知识库「${base.name}」的知识点生成题目（1–200 题）",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )
            Spacer(Modifier.height(Spacing.xs))
            Text("范围", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
            ) {
                listOf<Pair<String?, String>>(null to "全部").plus(
                    base.nodes.filter { it.parentId == null }.map { it.id to it.title.take(10) }
                ).forEach { (id, label) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(
                                if (rootId == id) MaterialTheme.colorScheme.primary
                                else AppTheme.colors.fillSecondary
                            )
                            .clickable { rootId = id }
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (rootId == id) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xs))
            OutlinedTextField(
                value = countText,
                onValueChange = { countText = it.filter { c -> c.isDigit() } },
                label = { Text("题目数量（1–200）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.sm)
            )
            Spacer(Modifier.height(Spacing.xs))
            OutlinedTextField(
                value = style,
                onValueChange = { style = it },
                label = { Text("自定义出题风格（可空，优先级最高）") },
                placeholder = { Text("例：结合临床病例、难度偏难、每章 5 题…") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.sm)
            )
            Spacer(Modifier.height(Spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "取消",
                    style = PillButtonStyle.Neutral,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "生成题库",
                    style = PillButtonStyle.Primary,
                    onClick = {
                        val count = (countText.toIntOrNull() ?: 10).coerceIn(1, 200)
                        viewModel.generateQuizFromKnowledge(base, rootId, count, style)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}
