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
 * 结构变化（相比旧版）：
 * - 移除 Material Scaffold + TopAppBar + NavigationBar。
 *   大标题由各页面自带的 LargeTitleScaffold 提供，底部导航改为悬浮胶囊，
 *   两者都不在布局流内，内容可以一直延伸到屏幕边缘。
 * - 内容层挂 hazeSource，悬浮 tab 栏用 hazeEffect 取它的快照做模糊，
 *   于是 tab 栏下方透出的是真实的滚动内容，而不是一层固定颜色。
 */
@Composable
fun MainAppScreen(viewModel: QuizViewModel) {
    var currentTab by remember { mutableStateOf(AppTab.IMPORT) }
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()

    // 答题页出现时隐藏 tab 栏，避免遮挡答题操作区
    val tabBarVisible = activeSession == null

    val hazeState = remember { HazeState() }
    val tabs = remember { AppTab.entries.map { TabItem(it.displayName, it.icon) } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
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

        // 答题界面：全屏覆盖，自下而上滑入
        AnimatedVisibility(
            visible = activeSession != null,
            enter = slideInVertically(Motion.softSpring()) { it } + fadeIn(Motion.quick()),
            exit = slideOutVertically(Motion.softSpring()) { it } + fadeOut(Motion.quick())
        ) {
            activeSession?.let { session ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    QuizPlayScreen(session = session, viewModel = viewModel)
                }
            }
        }
    }
}