package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.util.QuestionImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 题干配图展示组件：横向缩略图条，点击任意一张弹出全屏大图查看。
 * 图片从本地 `QuestionImageStore` 按文件名异步加载，不会发起网络请求。
 */
@Composable
fun QuestionImageStrip(
    imageNames: List<String>,
    modifier: Modifier = Modifier,
) {
    if (imageNames.isEmpty()) return
    val context = LocalContext.current
    val bitmaps by produceState<List<Bitmap>>(initialValue = emptyList(), key1 = imageNames) {
        value = withContext(Dispatchers.IO) {
            imageNames.mapNotNull { name -> QuestionImageStore.decode(context, name) }
        }
    }
    if (bitmaps.isEmpty()) return

    var zoomIndex by remember { mutableStateOf<Int?>(null) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        bitmaps.forEachIndexed { idx, bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "题目配图 ${idx + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(110.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .clickable { zoomIndex = idx }
            )
        }
    }

    val zoomed = zoomIndex?.let { bitmaps.getOrNull(it) }
    if (zoomed != null) {
        Dialog(
            onDismissRequest = { zoomIndex = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .clickable { zoomIndex = null },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = zoomed.asImageBitmap(),
                    contentDescription = "放大查看",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                )
            }
        }
    }
}

/** 供调试或预览使用的 Data 包装（非空校验）。 */
@Suppress("unused")
private fun nonEmpty(list: List<Bitmap>): Boolean = list.isNotEmpty()
