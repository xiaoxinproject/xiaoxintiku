package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log

/**
 * 把 PDF 页面渲染成位图，供「扫描件 PDF」回退到本地 OCR 使用。
 *
 * 仅在文字提取失败时调用。为避免内存打爆，限制最大页数与每页渲染宽度。
 */
object PdfPageRenderer {

    private const val TAG = "PdfPageRenderer"

    /** 最多渲染的页数，超出部分忽略（避免超大扫描件长时间卡住）。 */
    private const val MAX_PAGES = 10

    /** 渲染宽度（像素）。OCR 检测模型对宽度有上限，2000 左右兼顾清晰度与速度。 */
    private const val TARGET_WIDTH = 2000

    /**
     * 将 PDF 逐页渲染为位图。
     *
     * @return 位图列表；打不开或没有页面时返回空列表。
     */
    fun renderPages(context: Context, uri: Uri): List<Bitmap> {
        val result = mutableListOf<Bitmap>()
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null

        try {
            descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                ?: run {
                    Log.w(TAG, "无法打开 PDF 文件描述符")
                    return emptyList()
                }
            renderer = PdfRenderer(descriptor)

            val pageCount = renderer.pageCount
            if (pageCount <= 0) return emptyList()

            val limit = minOf(pageCount, MAX_PAGES)
            Log.d(TAG, "PDF 共 $pageCount 页，渲染前 $limit 页")

            for (index in 0 until limit) {
                renderer.openPage(index).use { page ->
                    // 页面宽高比决定了渲染高度；宽度不足时按原尺寸渲染，避免放大失真
                    val scale = if (page.width >= TARGET_WIDTH) {
                        TARGET_WIDTH.toFloat() / page.width
                    } else {
                        1f
                    }
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)

                    // 用 ARGB_8888 保证文字边缘清晰（RGB_565 会导致细笔画锯齿影响识别）；
                    // 先铺白底，否则透明区域会被 OCR 当成黑色块
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)

                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    result.add(bitmap)
                }
            }
        } catch (t: Throwable) {
            // 加密 PDF、损坏文件、或 PdfRenderer 不支持的情况
            Log.e(TAG, "PDF 渲染失败：${t.message}", t)
        } finally {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
        }

        return result
    }
}