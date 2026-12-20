package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.example.util.QuizBackupHelper
import com.example.util.WebDavClient
import com.example.util.WebDavSyncSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.FloatingGlassTabBar
import com.example.ui.components.TabItem
import com.example.ui.components.glassBackground
import com.example.ui.screen.DocsScreen
import com.example.ui.screen.ImportScreen
import com.example.ui.screen.QuizPlayScreen
import com.example.ui.screen.QuizResultScreen
import com.example.ui.screen.SettingsScreen
import com.example.ui.screen.StudyScreen
import com.example.ui.screen.WrongQuestionsScreen
import com.example.ui.theme.Motion
import dev.chrisbanes.haze.HazeState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 应用主骨架。
 *
 * 关键约束：
 * - 答题页出现时，**不再渲染**下面的标签页内容与底部 Tab 栏。
 *   之前答题页与内容层同时挂载在一个 Box 里，答题页未消费点击的区域会把点击事件
 *   透传给下层页面（例如右上角空白处的可点击区域），出现莫名的二级弹窗。
 * - 处于二级页面（题库详情 / 全库搜索 / 知识库）时隐藏底部悬浮 Tab 栏。
 */
@Composable
fun MainAppScreen(viewModel: QuizViewModel) {
    var currentTab by remember { mutableStateOf(AppTab.IMPORT) }
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val inSubScreen by viewModel.inSubScreen.collectAsStateWithLifecycle()
    val showQuizResult by viewModel.showQuizResult.collectAsStateWithLifecycle()

    val tabBarVisible = activeSession == null && !inSubScreen

    val context = LocalContext.current

    // 定期自动同步 WebDAV（前台运行期间按间隔检查，到期且配置完整时自动备份上传）
    LaunchedEffect(Unit) {
        delay(5_000L)
        while (true) {
            val cfg = WebDavSyncSettings.load(context)
            val currentDocs = viewModel.documents.value
            if (WebDavSyncSettings.isSyncDue(cfg) && currentDocs.isNotEmpty()) {
                val currentAttempts = viewModel.attempts.value
                val currentMastered = viewModel.masteredQuestions.value
                val payload = withContext(Dispatchers.Default) {
                    QuizBackupHelper.serializeBackup(currentDocs, currentAttempts, currentMastered)
                }
                val result = WebDavClient.uploadBackupSuspend(
                    serverUrl = cfg.url,
                    username = cfg.user,
                    password = cfg.pass,
                    jsonContent = payload
                )
                result.fold(
                    onSuccess = {
                        WebDavSyncSettings.recordSyncResult(context, true, "已自动备份 ${currentDocs.size} 个题库")
                    },
                    onFailure = { err ->
                        WebDavSyncSettings.recordSyncResult(context, false, err.message ?: "网络异常")
                    }
                )
            }
            // 每 15 分钟检查一次是否到达同步周期
            delay(15L * 60L * 1000L)
        }
    }

    val hazeState = remember { HazeState() }
    val tabs = remember { AppTab.entries.map { TabItem(it.displayName, it.icon) } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (activeSession == null) {
            // 内容层：标记为玻璃模糊的来源
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassBackground(hazeState)
            ) {
                when (currentTab) {
                    AppTab.IMPORT -> ImportScreen(viewModel)
                    AppTab.DOCS -> DocsScreen(viewModel)
                    AppTab.WRONG_QUESTIONS -> WrongQuestionsScreen(viewModel)
                    AppTab.STUDY -> StudyScreen(viewModel)
                    AppTab.SETTINGS -> SettingsScreen(viewModel)
                }
            }
        }

        // 悬浮胶囊 tab 栏
        AnimatedVisibility(
            visible = tabBarVisible,
            enter = fadeIn(Motion.quick()) + slideInVertically(Motion.emphasized()) { it / 2 },
            exit = fadeOut(Motion.quick()) + slideOutVertically(Motion.quick()) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            FloatingGlassTabBar(
                items = tabs,
                selectedIndex = AppTab.entries.indexOf(currentTab),
                onSelect = { index ->
                    viewModel.exitQuiz()
                    currentTab = AppTab.entries[index]
                },
                hazeState = hazeState
            )
        }

        // 答题界面 / 测验结果界面：全屏独占（不与下层页面叠加，杜绝点击穿透）
        if (activeSession != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                activeSession?.let { session ->
                    if (showQuizResult && session.isSubmitted) {
                        // 交卷后先进入独立的测验结果界面
                        QuizResultScreen(session = session, viewModel = viewModel)
                    } else {
                        QuizPlayScreen(session = session, viewModel = viewModel)
                    }
                }
            }
        }
    }
}
