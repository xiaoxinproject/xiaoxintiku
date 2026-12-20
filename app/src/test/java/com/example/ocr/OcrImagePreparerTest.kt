package com.example.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 贴图采样率的纯 JVM 单元测试。
 */
class OcrImagePreparerTest {

    @Test
    fun smallImage_notSampled() {
        assertEquals(1, OcrImagePreparer.computeSampleSize(1200, 800, 2200))
    }

    @Test
    fun largeImage_sampledDownUnderMaxSide() {
        val sample = OcrImagePreparer.computeSampleSize(4000, 3000, 2200)
        assertEquals(2, sample)
        // 长边 4000 / 2 = 2000 <= 2200
        assert(4000 / sample <= 2200)
    }

    @Test
    fun veryLargeImage_sampledMore() {
        val sample = OcrImagePreparer.computeSampleSize(8000, 6000, 2200)
        assertEquals(4, sample)
    }

    @Test
    fun portraitAndLandscape_useLongSide() {
        assertEquals(OcrImagePreparer.computeSampleSize(3000, 4000, 2200), 2)
        assertEquals(OcrImagePreparer.computeSampleSize(4000, 3000, 2200), 2)
    }
}
