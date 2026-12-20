package com.example.ocr

/**
 * 把 [OcrLine] 的包围盒（[android.graphics.RectF]）适配到纯 Kotlin 的 [OcrGeometry]，
 * 供 [OcrProcessor] 在合并多页结果前重排单页的阅读顺序。
 */
object OcrReadingOrder {

    /**
     * 重排一页内所有识别行的顺序：双栏页先左栏后右栏，单栏页按视觉行从上到下。
     * 包围盒缺失（[OcrLine.box] 为 null）的行保持原顺序追加在末尾。
     */
    fun reorder(lines: List<OcrLine>, pageWidth: Int): List<OcrLine> =
        OcrGeometry.reorderItems(
            items = lines,
            boxOf = { line ->
                line.box?.let { b ->
                    OcrBox.of(
                        x1 = b.left.toInt(),
                        y1 = b.top.toInt(),
                        x2 = b.right.toInt(),
                        y2 = b.bottom.toInt(),
                    )
                }
            },
            pageWidth = pageWidth,
        )
}
