package com.example.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 单题状态标记（斩题 / 收藏 / 重点 / 已掌握）的持久化。
 *
 * 沿用旧版 `mastered_questions_prefs` 中的 `mastered_keys`，
 * 以便老数据不需要迁移就能直接识别为「已掌握/已斩」。
 *
 * 键格式：`doc_{documentId}_q_{questionIndex}`（与旧版一致）。
 */
object QuestionStateStore {

    private const val PREFS = "mastered_questions_prefs"
    private const val KEY_MASTERED = "mastered_keys"
    private const val KEY_FAVORITE = "favorite_keys"
    private const val KEY_IMPORTANT = "important_keys"
    private const val KEY_SLASHED = "slashed_keys"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun flagKey(documentId: Int, questionIndex: Int): String =
        "doc_${documentId}_q_$questionIndex"

    fun getMastered(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_MASTERED, emptySet()) ?: emptySet()

    fun getFavorite(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVORITE, emptySet()) ?: emptySet()

    fun getImportant(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_IMPORTANT, emptySet()) ?: emptySet()

    fun getSlashed(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_SLASHED, emptySet()) ?: emptySet()

    fun saveMastered(context: Context, keys: Set<String>) {
        prefs(context).edit().putStringSet(KEY_MASTERED, keys.toSet()).apply()
    }

    fun saveFavorite(context: Context, keys: Set<String>) {
        prefs(context).edit().putStringSet(KEY_FAVORITE, keys.toSet()).apply()
    }

    fun saveImportant(context: Context, keys: Set<String>) {
        prefs(context).edit().putStringSet(KEY_IMPORTANT, keys.toSet()).apply()
    }

    fun saveSlashed(context: Context, keys: Set<String>) {
        prefs(context).edit().putStringSet(KEY_SLASHED, keys.toSet()).apply()
    }

    /** 合并外部导入的已掌握键。 */
    fun mergeMastered(context: Context, incoming: Set<String>): Set<String> {
        val merged = getMastered(context) + incoming
        saveMastered(context, merged)
        return merged
    }

    /** 合并外部导入的收藏键。 */
    fun mergeFavorite(context: Context, incoming: Set<String>): Set<String> {
        val merged = getFavorite(context) + incoming
        saveFavorite(context, merged)
        return merged
    }

    /** 合并外部导入的重点键。 */
    fun mergeImportant(context: Context, incoming: Set<String>): Set<String> {
        val merged = getImportant(context) + incoming
        saveImportant(context, merged)
        return merged
    }

    /** 合并外部导入的斩题键。 */
    fun mergeSlashed(context: Context, incoming: Set<String>): Set<String> {
        val merged = getSlashed(context) + incoming
        saveSlashed(context, merged)
        return merged
    }
}
