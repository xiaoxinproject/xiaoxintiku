package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * 题目配图存储：所有题干配图以文件形式保存在 `filesDir/question_images/` 下，
 * 题目（[com.example.model.QuizQuestion.images]）中只存文件名，避免 JSON 膨胀。
 */
object QuestionImageStore {

    private const val DIR_NAME = "question_images"

    fun dir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun isSafeName(name: String): Boolean =
        name.isNotBlank() &&
            !name.contains("..") &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains('\u0000')

    fun fileOf(context: Context, name: String): File {
        require(isSafeName(name)) { "非法的配图文件名" }
        val baseDir = dir(context).canonicalFile
        val target = File(baseDir, name).canonicalFile
        require(target.parentFile == baseDir) { "配图路径越界" }
        return target
    }

    fun exists(context: Context, name: String): Boolean =
        isSafeName(name) && runCatching { fileOf(context, name).isFile }.getOrDefault(false)

    fun decode(context: Context, name: String, maxSide: Int = 1600): Bitmap? {
        if (!isSafeName(name)) return null
        val file = runCatching { fileOf(context, name) }.getOrNull() ?: return null
        if (!file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    /** 保存图片字节为新文件，返回文件名（带扩展名）。 */
    fun saveBytes(context: Context, bytes: ByteArray, ext: String = "png", prefix: String = "img"): String {
        val cleanExt = ext.trimStart('.').lowercase().ifBlank { "png" }
        val name = "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$cleanExt"
        val file = File(dir(context), name)
        try {
            FileOutputStream(file).use { it.write(bytes) }
        } catch (t: Throwable) {
            // 写盘失败时返回空名由调用方兜底
            return ""
        }
        return name
    }

    /** 保存位图为 JPEG/PNG（按图像尺寸决定），返回文件名。 */
    fun saveBitmap(context: Context, bitmap: Bitmap, prefix: String = "fig"): String {
        val name = "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg"
        val file = File(dir(context), name)
        return try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            name
        } catch (t: Throwable) {
            ""
        }
    }

    /** 读取全部安全配图文件（文件名 -> 字节），供 .xxt 全量备份与 WebDAV 同步复用。 */
    fun readAll(context: Context): Map<String, ByteArray> {
        val baseDir = dir(context)
        val result = LinkedHashMap<String, ByteArray>()
        baseDir.listFiles()?.forEach { file ->
            if (file.isFile && isSafeName(file.name)) {
                runCatching { result[file.name] = file.readBytes() }
            }
        }
        return result
    }
}
