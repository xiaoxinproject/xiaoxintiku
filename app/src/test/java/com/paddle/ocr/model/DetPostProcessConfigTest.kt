package com.paddle.ocr.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetPostProcessConfigTest {

    @Test
    fun parsesOfficialPpOcrV6DetYaml() {
        val yaml = """
            Global:
              model_name: PP-OCRv6_tiny_det
            PostProcess:
              box_thresh: 0.4
              max_candidates: 3000
              name: DBPostProcess
              thresh: 0.2
              unclip_ratio: 1.4
            PreProcess:
              transform_ops:
              - DecodeImage:
                  channel_first: false
                  img_mode: BGR
        """.trimIndent()
        val cfg = DetPostProcessConfig.parse(yaml)!!
        assertEquals(0.2f, cfg.thresh, 1e-5f)
        assertEquals(0.4f, cfg.boxThresh, 1e-5f)
        assertEquals(1.4f, cfg.unclipRatio, 1e-5f)
        assertEquals(3000, cfg.maxCandidates)
    }

    @Test
    fun parsesValuesWithCommentOrQuotes() {
        val yaml = """
            PostProcess:
              thresh: 0.25 # comment
              box_thresh: "0.45"
              unclip_ratio: '1.6'
        """.trimIndent()
        val cfg = DetPostProcessConfig.parse(yaml)!!
        assertEquals(0.25f, cfg.thresh, 1e-5f)
        assertEquals(0.45f, cfg.boxThresh, 1e-5f)
        assertEquals(1.6f, cfg.unclipRatio, 1e-5f)
        // 缺省 max_candidates 保持默认
        assertEquals(DetPostProcessConfig.DEFAULT.maxCandidates, cfg.maxCandidates)
    }

    @Test
    fun missingPostProcess_returnsNull() {
        assertNull(DetPostProcessConfig.parse("Global:\n  model_name: x\n"))
    }

    @Test
    fun missingRequiredField_returnsNull() {
        val yaml = "PostProcess:\n  thresh: 0.2\n  box_thresh: 0.4\n"
        assertNull(DetPostProcessConfig.parse(yaml))
    }

    @Test
    fun stopsAtNextTopLevelSection() {
        val yaml = """
            PostProcess:
              thresh: 0.2
              box_thresh: 0.4
              unclip_ratio: 1.4
            PreProcess:
              thresh: 0.99
        """.trimIndent()
        val cfg = DetPostProcessConfig.parse(yaml)!!
        assertEquals(0.2f, cfg.thresh, 1e-5f)
    }
}
