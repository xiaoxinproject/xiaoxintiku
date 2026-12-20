package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppTheme
import java.util.Calendar

/**
 * 热力图格子（与日历对应的一天）。
 */
data class HeatmapCell(
    val dateKey: String,
    val dayOfMonth: Int,
    val month: Int,
    val year: Int,
    /** 强度等级 0~3 */
    val level: Int,
    val inFuture: Boolean,
    /** 可选角标文本（如调用次数） */
    val badge: String? = null,
)

/**
 * 与日历对应的热力图：列 = 周一至周日（星期表头），每行一周，每格显示公历日号；
 * 行首在月份/年份发生变化处显示「X月 / XXXX年X月」标签。
 *
 * 所有日期信息都来自 [HeatmapCell] 的 year/month/dayOfMonth（由 Calendar 计算），
 * 因此无论当前处于哪一年、哪一个月份（含跨年、跨月），格子对应的日期都准确。
 */
@Composable
fun CalendarHeatmap(
    rows: List<List<HeatmapCell>>,
    modifier: Modifier = Modifier,
    selectedKey: String? = null,
    onCellClick: ((HeatmapCell) -> Unit)? = null,
    showDayNumbers: Boolean = true,
) {
    if (rows.isEmpty()) return
    val todayYear = rememberTodayYear()
    val weekLabels = listOf("一", "二", "三", "四", "五", "六", "日")

    Column(modifier = modifier.fillMaxWidth()) {
        // 星期表头（与日历列对应）
        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.width(MonthLabelWidth))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(CellGap)
            ) {
                weekLabels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = AppTheme.colors.tertiaryLabel,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))

        var prevFirstMonth = -1
        var prevFirstYear = -1
        rows.forEach { row ->
            val first = row.firstOrNull()
            val monthLabel = if (first == null) "" else {
                val newMonth = first.month != prevFirstMonth || first.year != prevFirstYear
                if (!newMonth) "" else {
                    if (first.year != todayYear) "${first.year}年${first.month}月" else "${first.month}月"
                }
            }
            if (first != null) {
                prevFirstMonth = first.month
                prevFirstYear = first.year
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = monthLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = AppTheme.colors.tertiaryLabel,
                    maxLines = 1,
                    modifier = Modifier.width(MonthLabelWidth)
                )
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(CellGap)
                ) {
                    row.forEach { cell ->
                        val cellColor = when {
                            cell.inFuture -> AppTheme.colors.fillSecondary
                            cell.level <= 0 -> AppTheme.colors.fillSecondary
                            cell.level == 1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                            cell.level == 2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.60f)
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val textColor = when {
                            cell.inFuture -> AppTheme.colors.tertiaryLabel.copy(alpha = 0.5f)
                            cell.level >= 3 -> MaterialTheme.colorScheme.onPrimary
                            cell.level > 0 -> MaterialTheme.colorScheme.onSurface
                            else -> AppTheme.colors.secondaryLabel
                        }
                        val isSelected = selectedKey != null && selectedKey == cell.dateKey
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(3.dp))
                                .background(cellColor)
                                .then(
                                    if (isSelected) Modifier.border(
                                        1.5.dp,
                                        MaterialTheme.colorScheme.onSurface,
                                        RoundedCornerShape(3.dp)
                                    ) else Modifier
                                )
                                .then(
                                    if (onCellClick != null && !cell.inFuture) {
                                        Modifier.clickable { onCellClick(cell) }
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (showDayNumbers) {
                                Text(
                                    text = cell.dayOfMonth.toString(),
                                    fontSize = 8.sp,
                                    lineHeight = 9.sp,
                                    color = textColor,
                                    fontWeight = if (cell.level >= 2) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center
                                )
                            } else if (cell.badge != null && cell.level >= 3) {
                                Text(
                                    text = cell.badge,
                                    fontSize = 9.sp,
                                    color = textColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(CellGap))
        }
    }
}

private val MonthLabelWidth = 34.dp
private val CellGap = 2.dp

/** 当前系统年份（用于判断是否需要在月份标签中带上年份）。 */
@Composable
private fun rememberTodayYear(): Int =
    androidx.compose.runtime.remember { Calendar.getInstance().get(Calendar.YEAR) }

/** 颜色图例：少 → 多。 */
@Composable
fun HeatmapLegend(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(0f, 0.30f, 0.60f, 1f).forEach { alpha ->
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (alpha == 0f) AppTheme.colors.fillSecondary
                        else MaterialTheme.colorScheme.primary.copy(alpha = alpha)
                    )
            )
            Spacer(Modifier.width(3.dp))
        }
        Spacer(Modifier.width(2.dp))
        Text(
            text = "少 → 多",
            style = MaterialTheme.typography.labelSmall,
            color = AppTheme.colors.tertiaryLabel
        )
    }
}
