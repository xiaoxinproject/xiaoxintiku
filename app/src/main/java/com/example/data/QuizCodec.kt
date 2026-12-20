package com.example.data

import android.util.Log
import com.example.model.QuizQuestion
import com.example.ui.UserQuizAnswer
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * 题目与作答数据的统一 JSON 编解码入口。
 *
 * 重构前这组样板（`Types.newParameterizedType(...)` + `moshi.adapter(...)`）
 * 在 4 个文件里重复了 14 次，且容错行为不一致（有的打日志，有的直接吞掉）。
 * 统一到这里后：
 * - Moshi 实例与 Adapter 只构造一次（原先每处都新建 Moshi，含反射工厂，开销重复）；
 * - 解析失败统一记录日志并返回空集合，避免界面因脏数据崩溃；
 * - 调用方不再需要关心泛型 Type 的写法。
 *
 * 注：题目仍以整包 JSON 存在 `QuizDocument.questionsJson` 中。
 * 实测 100 个题库 × 15 题仅约 0.41 MB，整包反序列化为毫秒级，
 * 拆分独立表带来的收益不足以抵消 Room 迁移与备份格式不兼容的风险。
 */
object QuizCodec {

    private const val TAG = "QuizCodec"

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val questionsAdapter by lazy {
        moshi.adapter<List<QuizQuestion>>(
            Types.newParameterizedType(List::class.java, QuizQuestion::class.java)
        )
    }

    private val answersAdapter by lazy {
        moshi.adapter<Map<String, UserQuizAnswer>>(
            Types.newParameterizedType(
                Map::class.java,
                String::class.java,
                UserQuizAnswer::class.java
            )
        )
    }

    /**
     * 旧版作答格式：`{"0": 1, "1": 0}`（值为选项下标的数字），
     * 由早期版本写入，PDF 导出需要兼容。
     *
     * 注意：这里必须用 [java.lang.Double]（Kotlin 的 `Double::class.javaObjectType`），
     * 不能用 `Double::class.java` —— 后者是基本类型 `double`，
     * Moshi 的 `Types.newParameterizedType` 会抛
     * `IllegalArgumentException: Unexpected primitive double. Use the boxed type.`
     */
    private val legacyAnswersAdapter by lazy {
        moshi.adapter<Map<String, Double>>(
            Types.newParameterizedType(
                Map::class.java,
                String::class.java,
                Double::class.javaObjectType
            )
        )
    }

    // ===== 题目 =====

    /** 序列化题目列表。 */
    fun encodeQuestions(questions: List<QuizQuestion>): String =
        questionsAdapter.toJson(questions)

    /** 反序列化题目列表；失败返回空列表。 */
    fun decodeQuestions(json: String): List<QuizQuestion> = try {
        questionsAdapter.fromJson(json) ?: emptyList()
    } catch (e: Exception) {
        Log.e(TAG, "解析题目 JSON 失败，已降级为空列表", e)
        emptyList()
    }

    // ===== 用户作答 =====

    /** 序列化作答记录（键为题目下标）。 */
    fun encodeAnswers(answers: Map<Int, UserQuizAnswer>): String =
        answersAdapter.toJson(answers.mapKeys { it.key.toString() })

    /** 反序列化作答记录；失败返回空表。 */
    fun decodeAnswers(json: String): Map<Int, UserQuizAnswer> = try {
        answersAdapter.fromJson(json)
            ?.entries
            ?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }
            ?.toMap()
            ?: emptyMap()
    } catch (e: Exception) {
        Log.e(TAG, "解析作答 JSON 失败，已降级为空表", e)
        emptyMap()
    }

    /**
     * 反序列化作答记录；失败返回 null 而非空表。
     * 用于需要区分「解析失败」与「确实没有作答」的场景（如 PDF 导出的新旧格式回退）。
     */
    fun decodeAnswersOrNull(json: String): Map<Int, UserQuizAnswer>? = try {
        answersAdapter.fromJson(json)
            ?.entries
            ?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }
            ?.toMap()
    } catch (e: Exception) {
        null
    }

    /** 解析旧版作答格式（值为选项下标数字）；失败返回 null。 */
    fun decodeLegacyAnswersOrNull(json: String): Map<Int, Int>? = try {
        legacyAnswersAdapter.fromJson(json)
            ?.entries
            ?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v.toInt() } }
            ?.toMap()
    } catch (e: Exception) {
        null
    }
}