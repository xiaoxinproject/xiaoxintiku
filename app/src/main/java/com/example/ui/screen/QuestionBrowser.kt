package com.example.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.QuizCodec
import com.example.data.QuizDocument
import com.example.model.QuizQuestion
import com.example.ui.QuizViewModel
import com.example.ui.components.EmptyState
import com.example.ui.components.GlassCard
import com.example.ui.components.LargeTitleScaffold
import com.example.ui.components.PillButton
import com.example.ui.components.PillButtonStyle
import com.example.ui.components.QuestionImageStrip
import com.example.ui.theme.AppTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.Visibility

/** 跨题库搜索命中的一道题。 */
data class SearchHit(
    val documentId: Int,
    val documentTitle: String,
    val index: Int,
    val question: QuizQuestion,
)

/** 纯逻辑搜索：题干 / 选项 / 解析 / 章节。 */
object QuestionSearch {
    fun search(documents: List<QuizDocument>, query: String): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val lower = q.lowercase()
        val hits = mutableListOf<SearchHit>()
        for (doc in documents) {
            val questions = runCatching { QuizCodec.decodeQuestions(doc.questionsJson) }
                .getOrDefault(emptyList())
            questions.forEachIndexed { idx, question ->
                val haystack = buildString {
                    append(question.question).append('\n')
                    append(question.chapter).append('\n')
                    append(question.explanation).append('\n')
                    question.options.forEach { append(it).append('\n') }
                    question.correctAnswers.forEach { append(it).append('\n') }
                }.lowercase()
                if (haystack.contains(lower)) {
                    hits.add(SearchHit(doc.id, doc.title, idx, question))
                }
            }
        }
        return hits
    }
}

/**
 * 全库搜索页：跨题库搜索题干 / 选项 / 解析 / 章节，点击结果查看单题详情。
 */
@Composable
fun GlobalSearchScreen(viewModel: QuizViewModel, onClose: () -> Unit) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var selectedHit by remember { mutableStateOf<SearchHit?>(null) }
    val hits = remember(documents, query) { QuestionSearch.search(documents, query) }
    val listState = rememberLazyListState()

    LargeTitleScaffold(
        title = "全库搜索",
        subtitle = if (query.isBlank()) "输入关键词搜索全部题库"
        else "找到 ${hits.size} 道匹配题目",
        listState = listState,
        actions = {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(AppTheme.colors.fillSecondary)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.pageHorizontal)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "清空",
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { query = "" }
                        )
                    }
                },
                placeholder = { Text("搜索题干、选项、解析、章节") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.sm)
            )
            Spacer(Modifier.height(Spacing.xs))

            when {
                query.isBlank() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        EmptyState(
                            icon = Icons.Default.Search,
                            title = "全库搜索",
                            description = "输入关键词，跨题库查题干、选项与解析",
                            modifier = Modifier.padding(top = Spacing.lg)
                        )
                    }
                }
                hits.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        EmptyState(
                            icon = Icons.Default.Search,
                            title = "没有匹配结果",
                            description = "换个关键词试试",
                            modifier = Modifier.padding(top = Spacing.lg)
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        contentPadding = PaddingValues(bottom = Spacing.floatingTabClearance)
                    ) {
                        items(hits.size, key = { "${hits[it].documentId}_${hits[it].index}" }) { i ->
                            val hit = hits[i]
                            GlassCard(
                                onClick = { selectedHit = hit },
                                contentPadding = Spacing.sm
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = hit.documentTitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Q${hit.index + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppTheme.colors.tertiaryLabel
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = hit.question.question,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (hit.question.chapter.isNotBlank()) {
                                        Text(
                                            text = hit.question.chapter,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppTheme.colors.tertiaryLabel
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedHit?.let { hit ->
        QuestionDetailDialog(hit = hit, onDismiss = { selectedHit = null })
    }
}

/**
 * 单题详情页：完整题干、配图、选项（对错标色）、参考答案与解析。
 */
@Composable
fun QuestionDetailDialog(hit: SearchHit, onDismiss: () -> Unit) {
    val q = hit.question
    val success = AppTheme.colors.success
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.md)
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${hit.documentTitle} · Q${hit.index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Default.Close,
                    contentDescription = "关闭",
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(onClick = onDismiss)
                )
            }
            if (q.chapter.isNotBlank()) {
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = q.chapter,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            val typeLabel = when (q.type) {
                "MULTIPLE_CHOICE" -> "多选题"
                "FILL_IN_THE_BLANK" -> "填空题"
                "SHORT_ANSWER" -> "问答题"
                else -> "单选题"
            }
            Text(
                text = "【$typeLabel】${q.question}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            QuestionImageStrip(imageNames = q.images)

            if (q.options.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.xs))
                q.options.forEachIndexed { idx, opt ->
                    val letter = (idx + 65).toChar()
                    val isCorrect = if (q.type == "MULTIPLE_CHOICE") {
                        q.correctOptionIndices.contains(idx)
                    } else {
                        q.correctOptionIndex == idx
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(Radius.xs))
                            .background(
                                if (isCorrect) success.copy(alpha = 0.10f) else AppTheme.colors.fillSecondary
                            )
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$letter. $opt",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isCorrect) success else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isCorrect) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCorrect) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "正确",
                                tint = success,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            val answerText = when (q.type) {
                "MULTIPLE_CHOICE" ->
                    q.correctOptionIndices.sorted().joinToString(",") { "${(it + 65).toChar()}" }
                "FILL_IN_THE_BLANK", "SHORT_ANSWER" -> q.correctAnswers.joinToString(" / ")
                else -> if (q.correctOptionIndex in q.options.indices)
                    "${(q.correctOptionIndex + 65).toChar()}" else "未设置"
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "参考答案：${answerText.ifBlank { "未设置" }}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = success
            )
            if (q.explanation.isNotBlank()) {
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = "解析：${q.explanation}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTheme.colors.secondaryLabel
                )
            }
            Spacer(Modifier.height(Spacing.sm))
            PillButton(
                text = "关闭",
                style = PillButtonStyle.Neutral,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * 章节编辑器：输入章节名并选择题号范围，批量把题目归入该章节。
 */
@Composable
fun ChapterEditorDialog(
    document: QuizDocument,
    viewModel: QuizViewModel,
    onDismiss: () -> Unit,
) {
    val questions = remember(document.questionsJson) {
        QuizCodec.decodeQuestions(document.questionsJson)
    }
    var chapterName by remember { mutableStateOf("") }
    var useRange by remember { mutableStateOf(false) }
    var rangeStart by remember { mutableStateOf("1") }
    var rangeEnd by remember { mutableStateOf(questions.size.toString()) }
    val existingChapters = remember(questions) {
        questions.map { it.chapter }.filter { it.isNotBlank() }.distinct()
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(Spacing.md)
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "章节编辑",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = "共 ${questions.size} 道题 · 按章节批量归档",
                style = MaterialTheme.typography.labelSmall,
                color = AppTheme.colors.secondaryLabel
            )

            if (existingChapters.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = "已有章节",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AppTheme.colors.secondaryLabel
                )
                Spacer(Modifier.height(Spacing.xxs))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
                ) {
                    existingChapters.forEach { ch ->
                        FilterChip(
                            selected = chapterName == ch,
                            onClick = { chapterName = ch },
                            label = { Text(ch.take(12), fontSize = 12.sp, maxLines = 1) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.xs))
            OutlinedTextField(
                value = chapterName,
                onValueChange = { chapterName = it },
                label = { Text("章节名（如：第一章 绪论）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.sm)
            )

            Spacer(Modifier.height(Spacing.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = !useRange,
                    onClick = { useRange = false },
                    label = { Text("全部题目", fontSize = 12.sp) }
                )
                Spacer(Modifier.width(Spacing.xxs))
                FilterChip(
                    selected = useRange,
                    onClick = { useRange = true },
                    label = { Text("按题号范围", fontSize = 12.sp) }
                )
            }
            if (useRange) {
                Spacer(Modifier.height(Spacing.xxs))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    OutlinedTextField(
                        value = rangeStart,
                        onValueChange = { rangeStart = it.filter { c -> c.isDigit() } },
                        label = { Text("起始题号") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(Radius.sm)
                    )
                    OutlinedTextField(
                        value = rangeEnd,
                        onValueChange = { rangeEnd = it.filter { c -> c.isDigit() } },
                        label = { Text("结束题号") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(Radius.sm)
                    )
                }
            }

            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(
                    text = "取消",
                    style = PillButtonStyle.Neutral,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                PillButton(
                    text = "应用到题库",
                    style = PillButtonStyle.Primary,
                    enabled = chapterName.isNotBlank(),
                    onClick = {
                        val range = if (useRange) {
                            val s = (rangeStart.toIntOrNull() ?: 1).coerceAtLeast(1)
                            val e = (rangeEnd.toIntOrNull() ?: questions.size).coerceAtLeast(1)
                            val lo = minOf(s, e) - 1
                            val hi = maxOf(s, e) - 1
                            lo..hi
                        } else null
                        viewModel.assignChapter(document, chapterName, range)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}
