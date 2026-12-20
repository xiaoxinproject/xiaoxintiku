package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File

/**
 * 拍照 / 相册图片进入 OCR 前的准备：全分辨率采集 + 按上限采样解码 + EXIF 方向校正。
 *
 * 几个常见坑及处理：
 * 1. `TakePicturePreview` 只返回几百像素的缩略图，10pt 小字会被整行漏掉 → 使用 TakePicture + FileProvider；
 * 2. 部分相机要求 EXTRA_OUTPUT 指向的文件已经存在，否则写入失败/空文件 → createCaptureUri 时先建空文件；
 * 3. `decodeStream` 直接解原图易 OOM，EXIF 旋转不会自动应用 → 采样解码 + EXIF 校正；
 * 4. 有些相机即使成功写入也返回 RESULT_CANCELED → 读取时以「文件存在且非空」为准，而不是只看 success。
 */
object OcrImagePreparer {

    private const val TAG = "OcrImagePreparer"

    /** 解码后的长边上限（像素）。检测模型长边上限 1920，这里留余量。 */
    const val MAX_SIDE = 2200

    private const val CAPTURE_DIR = "ocr_capture"

    /** 生成拍照缓存文件（确保文件已提前创建，部分相机不会自行创建）。 */
    fun createCaptureFile(context: Context): File {
        val dir = File(context.cacheDir, CAPTURE_DIR).apply { mkdirs() }
        return File(dir, "capture_${System.currentTimeMillis()}.jpg").apply {
            runCatching { if (!exists()) createNewFile() }
        }
    }

    /** 生成 FileProvider content:// URI，交给系统相机写入全分辨率照片。 */
    fun createCaptureUri(context: Context): Uri {
        val file = createCaptureFile(context)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /** 把 content:// URI 映射回我们生成的缓存文件（用于读取/删除）。 */
    fun captureFileOf(context: Context, uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        return File(File(context.cacheDir, CAPTURE_DIR), name)
    }

    /** 删除上次拍照留下的缓存文件（content:// URI 的末段即文件名）。 */
    fun deleteCapture(context: Context, uri: Uri) {
        runCatching { captureFileOf(context, uri)?.delete() }
    }

    /**
     * 读取刚拍下的照片：优先按缓存文件直读（不依赖 contentResolver），
     * 失败时退回 content URI 解码。这样可绕过部分 ROM 上 FileProvider 打开流失败的问题。
     */
    fun decodeCapture(context: Context, uri: Uri, maxSide: Int = MAX_SIDE): Bitmap? {
        val file = captureFileOf(context, uri)
        if (file != null && file.isFile && file.length() > 0L) {
            decodeFile(context, file, maxSide)?.let { return it }
        }
        return decodeFromUri(context, uri, maxSide)
    }

    /** 从本地文件采样解码 + EXIF 校正。 */
    fun decodeFile(context: Context, file: File, maxSide: Int = MAX_SIDE): Bitmap? {
        return try {
            if (!file.isFile || file.length() <= 0L) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSide)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            applyOrientation(decoded, orientation)
        } catch (t: Throwable) {
            Log.e(TAG, "解码拍照文件失败: ${t.message}", t)
            null
        }
    }

    /**
     * 按长边上限采样解码，并依据 EXIF 应用旋转。
     * 失败时返回 null，由调用方提示用户，不让导入流程崩溃。
     */
    fun decodeFromUri(context: Context, uri: Uri, maxSide: Int = MAX_SIDE): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // 注意：inJustDecodeBounds=true 时 decodeStream 按设计返回 null（只填充 bounds），
            // 不能用它的返回值判断「流是否打开成功」，否则任何 content:// URI 都会被误判为打不开。
            // 这里用 opened 标记流是否真的打开过。
            var opened = false
            context.contentResolver.openInputStream(uri)?.use { stream ->
                opened = true
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (!opened) {
                // contentResolver 打不开时尝试把 uri 当文件路径解码
                val path = uri.path
                if (!path.isNullOrBlank()) {
                    val f = File(path)
                    if (f.isFile && f.length() > 0L) return decodeFile(context, f, maxSide)
                }
                return null
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSide)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null

            val orientation = readOrientation(context, uri)
            applyOrientation(decoded, orientation)
        } catch (t: Throwable) {
            Log.e(TAG, "解码图片失败: ${t.message}", t)
            null
        }
    }

    /** 计算 2 的幂采样率：保证长边采样后不超过 [maxSide]。纯函数，便于单测。 */
    internal fun computeSampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        val longSide = maxOf(width, height)
        while (longSide / sample > maxSide) sample *= 2
        return sample
    }

    private fun readOrientation(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (t: Throwable) {
        Log.w(TAG, "读取 EXIF 方向失败: ${t.message}")
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (transformed != bitmap) bitmap.recycle()
            transformed
        } catch (t: Throwable) {
            Log.w(TAG, "应用 EXIF 旋转失败: ${t.message}")
            bitmap
        }
    }
}
