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

    /** 当前选用的 OCR 引擎，默认 ML Kit（轻量）。 */
    fun getEngine(context: Context): OcrEngineType =
        OcrEngineType.fromName(prefs(context).getString(KEY_ENGINE, OcrEngineType.MLKIT.name))

    fun setEngine(context: Context, type: OcrEngineType) {
        prefs(context).edit().putString(KEY_ENGINE, type.name).apply()
    }

    /** 低于该置信度的识别行会被丢弃，默认 0.5。 */
    fun getMinConfidence(context: Context): Float =
        prefs(context).getFloat(KEY_MIN_CONFIDENCE, 0.5f)

    fun setMinConfidence(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_MIN_CONFIDENCE, value.coerceIn(0f, 1f)).apply()
    }
}