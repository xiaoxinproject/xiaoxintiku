package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.data.QuizAttempt
import com.example.data.QuizDocument
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object QuizBackupHelper {
    private const val TAG = "QuizBackupHelper"

    /**
     * Generates a QR Code Bitmap from the given string.
     */
    fun generateQrCodeBitmap(content: String, size: Int = 512): Bitmap? {
        return try {
            val writer = QRCodeWriter()
            val hints = java.util.HashMap<com.google.zxing.EncodeHintType, Any>()
            hints[com.google.zxing.EncodeHintType.CHARACTER_SET] = "UTF-8"
            val bitMatrix = writer.encode(content, BarcodeFormat.QR_CODE, size, size, hints)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    bitmap.setPixel(x, y, if (bitMatrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
                }
            }
            bitmap
        } catch (e: Exception) {
            Log.e(TAG, "Error generating QR code", e)
            null
        }
    }

    /**
     * Decodes QR Code text from an image URI.
     */
    fun decodeQrFromUri(context: Context, uri: Uri): String? {
        var inputStream: InputStream? = null
        return try {
            inputStream = context.contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(inputStream) ?: return null
            
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            
            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val reader = MultiFormatReader()
            val hints = java.util.HashMap<com.google.zxing.DecodeHintType, Any>()
            hints[com.google.zxing.DecodeHintType.CHARACTER_SET] = "UTF-8"
            val result = reader.decode(binaryBitmap, hints)
            result.text
        } catch (e: Exception) {
            Log.e(TAG, "Error decoding QR from image URI", e)
            null
        } finally {
            try {
                inputStream?.close()
            } catch (ignored: Exception) {}
        }
    }

    /**
     * Compresses a String using GZIP and encodes it into a Base64 URL-safe string.
     */
    fun compressString(str: String): String {
        val bos = ByteArrayOutputStream()
        val gzos = GZIPOutputStream(bos)
        gzos.write(str.toByteArray(Charsets.UTF_8))
        gzos.close()
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
    }

    /**
     * Decodes a Base64 URL-safe string and decompresses it using GZIP.
     */
    fun decompressString(compressedStr: String): String {
        val bytes = Base64.decode(compressedStr.trim(), Base64.NO_WRAP or Base64.URL_SAFE)
        val bis = ByteArrayInputStream(bytes)
        val gzis = GZIPInputStream(bis)
        val result = gzis.readBytes()
        gzis.close()
        return String(result, Charsets.UTF_8)
    }

    /**
     * Serializes all local data to a backup JSON string.
     */
    fun serializeBackup(
        documents: List<QuizDocument>,
        attempts: List<QuizAttempt>,
        masteredKeys: Set<String>
    ): String {
        val root = JSONObject()
        
        // Documents
        val docsArray = JSONArray()
        for (doc in documents) {
            val docObj = JSONObject().apply {
                put("title", doc.title)
                put("fileName", doc.fileName)
                put("extractedText", doc.extractedText)
                put("summary", doc.summary)
                put("questionsJson", doc.questionsJson)
                put("createdAt", doc.createdAt)
            }
            docsArray.put(docObj)
        }
        root.put("documents", docsArray)
        
        // Attempts
        val attsArray = JSONArray()
        for (att in attempts) {
            val attObj = JSONObject().apply {
                put("documentTitle", att.quizTitle) // Use the title as reference rather than dynamic local DB ID
                put("score", att.score)
                put("totalQuestions", att.totalQuestions)
                put("answersJson", att.answersJson)
                put("completedAt", att.completedAt)
            }
            attsArray.put(attObj)
        }
        root.put("attempts", attsArray)
        
        // Mastered keys
        val masteredArray = JSONArray()
        for (key in masteredKeys) {
            masteredArray.put(key)
        }
        root.put("masteredKeys", masteredArray)
        
        return root.toString()
    }

    /**
     * Deserializes and merges backup data. Does NOT overwrite existing documents with the same name.
     * Returns a Triple of (importedDocumentsCount, importedAttemptsCount, importedMasteredCount)
     */
    suspend fun deserializeAndMerge(
        jsonStr: String,
        currentDocuments: List<QuizDocument>,
        insertDoc: suspend (QuizDocument) -> Long,
        insertAttempt: suspend (QuizAttempt) -> Long,
        onMasteredKeysMerged: (Set<String>) -> Unit
    ): Triple<Int, Int, Int> {
        var docsCount = 0
        var attemptsCount = 0
        var masteredCount = 0

        try {
            val root = JSONObject(jsonStr)
            
            // 1. Parse and import Documents
            val docsArray = root.optJSONArray("documents")
            val newDocIdMap = mutableMapOf<String, Int>() // Maps old Title to new inserted dynamic database ID
            
            if (docsArray != null) {
                for (i in 0 until docsArray.length()) {
                    val docObj = docsArray.getJSONObject(i)
                    val title = docObj.getString("title")
                    val fileName = docObj.optString("fileName", "")
                    val extractedText = docObj.optString("extractedText", "")
                    val summary = docObj.optString("summary", "")
                    val questionsJson = docObj.optString("questionsJson", "[]")
                    val createdAt = docObj.optLong("createdAt", System.currentTimeMillis())

                    // Check duplicate: if there is an existing local document with the EXACT same title, do not overwrite it.
                    val existing = currentDocuments.find { it.title == title }
                    val finalId = if (existing == null) {
                        val newDoc = QuizDocument(
                            title = title,
                            fileName = fileName,
                            extractedText = extractedText,
                            summary = summary,
                            questionsJson = questionsJson,
                            createdAt = createdAt
                        )
                        val insertedId = insertDoc(newDoc).toInt()
                        docsCount++
                        insertedId
                    } else {
                        existing.id // Already exists, map to existing ID to associate attempts safely
                    }
                    newDocIdMap[title] = finalId
                }
            }

            // 2. Parse and import Attempts
            val attsArray = root.optJSONArray("attempts")
            if (attsArray != null) {
                for (i in 0 until attsArray.length()) {
                    val attObj = attsArray.getJSONObject(i)
                    val docTitle = attObj.optString("documentTitle", "")
                    val score = attObj.getInt("score")
                    val totalQuestions = attObj.getInt("totalQuestions")
                    val answersJson = attObj.getString("answersJson")
                    val completedAt = attObj.optLong("completedAt", System.currentTimeMillis())

                    val targetDocId = newDocIdMap[docTitle]
                    if (targetDocId != null) {
                        val newAttempt = QuizAttempt(
                            documentId = targetDocId,
                            quizTitle = docTitle,
                            score = score,
                            totalQuestions = totalQuestions,
                            answersJson = answersJson,
                            completedAt = completedAt
                        )
                        insertAttempt(newAttempt)
                        attemptsCount++
                    }
                }
            }

            // 3. Parse and merge Mastered Keys
            val masteredArray = root.optJSONArray("masteredKeys")
            if (masteredArray != null) {
                val newKeys = mutableSetOf<String>()
                for (i in 0 until masteredArray.length()) {
                    newKeys.add(masteredArray.getString(i))
                    masteredCount++
                }
                if (newKeys.isNotEmpty()) {
                    onMasteredKeysMerged(newKeys)
                }
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error merging backup data", e)
            throw e
        }

        return Triple(docsCount, attemptsCount, masteredCount)
    }

    /**
     * Serializes a single document for QR Code Sharing.
     */
    fun serializeSingleDocument(doc: QuizDocument): String {
        val obj = JSONObject().apply {
            put("type", "single_document_share")
            put("title", doc.title)
            put("summary", doc.summary)
            put("questionsJson", doc.questionsJson)
        }
        return compressString(obj.toString())
    }

    /**
     * Parses a single document shared from a scanned QR Code, and inserts it.
     * Prevents overwriting: if the title already exists, appends a counter or skips.
     */
    suspend fun deserializeAndImportSingleDocument(
        jsonStr: String,
        currentDocuments: List<QuizDocument>,
        insertDoc: suspend (QuizDocument) -> Long
    ): QuizDocument? {
        try {
            val trimmed = jsonStr.trim()
            val decodedStr = if (trimmed.startsWith("{")) {
                trimmed
            } else {
                decompressString(trimmed)
            }
            val obj = JSONObject(decodedStr)
            val type = obj.optString("type", "")
            if (type != "single_document_share") {
                throw Exception("不合法的分享二维码，数据类型不匹配")
            }
            
            var title = obj.getString("title")
            val summary = obj.getString("summary")
            val questionsJson = obj.getString("questionsJson")

            // Ensure we don't overwrite! If title exists, rename.
            var suffix = 1
            val baseTitle = title
            while (currentDocuments.any { it.title == title }) {
                title = "$baseTitle (来自分享 $suffix)"
                suffix++
            }

            val newDoc = QuizDocument(
                title = title,
                fileName = "QR分享导入_${System.currentTimeMillis() / 1000}.pdf",
                extractedText = "这是通过扫码导入的题库分享内容。",
                summary = summary,
                questionsJson = questionsJson,
                createdAt = System.currentTimeMillis()
            )
            
            val insertedId = insertDoc(newDoc).toInt()
            return newDoc.copy(id = insertedId)
        } catch (e: Exception) {
            Log.e(TAG, "Error deserializing single document", e)
            throw e
        }
    }
}
