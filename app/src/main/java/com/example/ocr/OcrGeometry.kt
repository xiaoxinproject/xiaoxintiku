package com.example.ocr

/**
 * 纯 Kotlin 的整数矩形（不依赖 android.graphics.RectF），
 * 让分栏/阅读顺序逻辑可以在普通 JVM 单元测试中直接运行。
 */
data class OcrBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2

    companion object {
        /** 从浮点坐标构造，自动纠正颠倒的边界（旋转框投影后偶尔会左 > 右）。 */
        fun of(x1: Int, y1: Int, x2: Int, y2: Int): OcrBox = OcrBox(
            left = minOf(x1, x2),
            top = minOf(y1, y2),
            right = maxOf(x1, x2),
            bottom = maxOf(y1, y2),
        )
    }
}

/**
 * OCR 文本行的阅读顺序重排（纯几何，不依赖额外模型）。
 *
 * 参考「刷了个题」项目的实测结论：扫描版试卷常为左右双栏，若只按 y 坐标排序，
 * 左右两栏的正文会交错串行，题目和选项全部错位。这里做两件事：
 * 1. 对文本行块的 x 轴做垂直投影，在中部找空白走廊当栏缝（`detectGutters`）；
 * 2. 有栏缝时按「跨栏块（标题/大题说明）→ 左栏 → 右栏」逐栏输出，栏内按视觉行排序；
 *    没有栏缝时退化为一栏，按视觉行从上到下排序。
 *
 * 行聚类（`sortByLines`）用于修复同行并排选项（如 `A. 支气管哮喘   B. 高血压`）
 * 因 1~2px 的 top 抖动被排成「B 在前、A 在后」的错乱。
 */
object OcrGeometry {

    /** 低于此宽度的「走廊」不算栏缝（否则正常段落间距也会被当成两栏）。 */
    private const val MIN_GUTTER_RATIO = 0.02f

    /**
     * 横跨超过此比例的块不参与栏缝投影（通栏标题、大题说明会把唯一的中缝填平）。
     * 取 0.72 而不是 0.5：双栏页里单栏正文行常占到 0.45~0.55 页宽，
     * 用 0.5 会把整栏正文当成通栏丢掉，栏缝反而找不出来。
     */
    private const val SPANNING_SKIP_RATIO = 0.72f

    /** 栏缝必须落在页面中部这一段，避免把页边距当成栏缝。 */
    private const val GUTTER_SEARCH_LO = 0.26f
    private const val GUTTER_SEARCH_HI = 0.74f

    /**
     * 对任意带包围盒的元素重排阅读顺序。
     * [boxOf] 返回 null 的元素视为无坐标，保持原顺序追加在末尾。
     */
    fun <T> reorderItems(
        items: List<T>,
        boxOf: (T) -> OcrBox?,
        pageWidth: Int,
    ): List<T> {
        if (items.size <= 1) return items

        val paired = ArrayList<Pair<T, OcrBox>>(items.size)
        val unboxed = ArrayList<T>()
        for (item in items) {
            val box = boxOf(item)
            if (box == null) unboxed.add(item) else paired.add(item to box)
        }
        if (paired.isEmpty()) return items

        val boxes = paired.map { it.second }
        val cuts = detectGutters(boxes, pageWidth)

        val ordered = if (cuts.isNotEmpty()) {
            val spanning = ArrayList<Pair<T, OcrBox>>()
            val columns = Array(cuts.size + 1) { ArrayList<Pair<T, OcrBox>>() }
            for (pair in paired) {
                val box = pair.second
                val startCol = columnAt(box.left, cuts)
                val endCol = columnAt(box.right - 1, cuts)
                if (startCol != endCol) spanning.add(pair) else columns[startCol].add(pair)
            }
            sortByLines(spanning) + columns.flatMap { sortByLines(it) }
        } else {
            sortByLines(paired)
        }
        return ordered.map { it.first } + unboxed
    }

    /**
     * 垂直投影找栏缝：按高度加权把文本块投影到 x 轴，在页面中部找覆盖率接近 0 的
     * 最宽连续区间。切点两侧各需 ≥2 个文本块，且覆盖 80% 以上的块。
     */
    fun detectGutters(boxes: List<OcrBox>, pageWidth: Int): List<Int> {
        if (boxes.size < 4 || pageWidth <= 0) return emptyList()

        val bins = FloatArray(pageWidth)
        for (b in boxes) {
            val x1 = b.left.coerceIn(0, pageWidth)
            val x2 = b.right.coerceIn(0, pageWidth)
            if (x2 <= x1) continue
            if ((x2 - x1) > pageWidth * SPANNING_SKIP_RATIO) continue
            val weight = b.height.toFloat().coerceAtLeast(1f)
            for (x in x1 until x2) bins[x] += weight
        }
        val mean = bins.average().toFloat()
        val threshold = mean * 0.02f

        val lo = (pageWidth * GUTTER_SEARCH_LO).toInt()
        val hi = (pageWidth * GUTTER_SEARCH_HI).toInt()
        var bestWidth = 0
        var bestStart = 0
        var bestEnd = 0
        var i = lo
        while (i < hi) {
            if (bins[i] <= threshold) {
                var j = i
                while (j < hi && bins[j] <= threshold) j++
                if (j - i > bestWidth) {
                    bestWidth = j - i
                    bestStart = i
                    bestEnd = j
                }
                i = j
            } else {
                i++
            }
        }

        if (bestWidth < pageWidth * MIN_GUTTER_RATIO) return emptyList()
        val cut = (bestStart + bestEnd) / 2

        val left = boxes.count { it.right <= cut }
        val right = boxes.count { it.left >= cut }
        val covered = left + right
        if (left < 2 || right < 2 || covered < boxes.size * 0.8f) return emptyList()
        return listOf(cut)
    }

    /** 某个 x 坐标落在第几栏（0 起）。 */
    private fun columnAt(x: Int, cuts: List<Int>): Int {
        var col = 0
        for (cut in cuts) if (x >= cut) col++
        return col
    }

    /**
     * 行聚类排序：先把块聚成「视觉行」，行内按 left 从左到右，行间按 top 从上到下。
     */
    private fun <T> sortByLines(lines: List<Pair<T, OcrBox>>): List<Pair<T, OcrBox>> {
        if (lines.size <= 1) return lines
        val rows = ArrayList<MutableList<Pair<T, OcrBox>>>()
        for (p in lines.sortedBy { it.second.centerY }) {
            val row = rows.firstOrNull { r -> r.any { sameLine(it.second, p.second) } }
            if (row != null) row.add(p) else rows.add(mutableListOf(p))
        }
        return rows.sortedBy { r -> r.minOf { it.second.top } }
            .flatMap { r -> r.sortedBy { it.second.left } }
    }

    /** 两块视为同一行：纵向重叠超过较矮者高度的一半。 */
    private fun sameLine(a: OcrBox, b: OcrBox): Boolean {
        val overlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (overlap <= 0) return false
        return overlap.toFloat() >= minOf(a.height, b.height) * 0.5f
    }
}
