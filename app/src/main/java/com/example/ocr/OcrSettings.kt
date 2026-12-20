package com.example.ocr

import android.content.Context

/**
 * 本地 OCR 的配置持久化：是否启用、选用哪个引擎。
 */
object OcrSettings {

    private const val PREFS_NAME = "ocr_settings_prefs"
    private const val KEY_ENABLED = "ocr_enabled"
    private const val KEY_ENGINE = "ocr_engine"
    private const val KEY_MIN_CONFIDENCE = "ocr_min_confidence"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 是否启用「先本地 OCR，再把文本发给大模型」的流程。默认开启。 */
    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** 当前选用的 OCR 引擎，默认 PP-OCRv6（高精度）。 */
    fun getEngine(context: Context): OcrEngineType =
        OcrEngineType.fromName(prefs(context).getString(KEY_ENGINE, OcrEngineType.PADDLE_OCR.name))

    fun setEngine(context: Context, type: OcrEngineType) {
        prefs(context).edit().putString(KEY_ENGINE, type.name).apply()
    }

    /**
     * 低于该置信度的识别行会被丢弃，默认 0.3。
     *
     * 旧默认 0.5 会把 PP-OCRv6 在弱光/倾斜照片上置信度 ~0.35–0.5 的短行
     * （选项字母、公式符号）整行丢掉；实测 0.3 能在保留噪声抑制的同时减少漏行。
     * ML Kit 行置信度恒为 1.0，不受此值影响。
     */
    fun getMinConfidence(context: Context): Float =
        prefs(context).getFloat(KEY_MIN_CONFIDENCE, 0.3f)

    fun setMinConfidence(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_MIN_CONFIDENCE, value.coerceIn(0f, 1f)).apply()
    }
}