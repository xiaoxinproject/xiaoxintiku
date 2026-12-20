package com.example.importer

import com.example.data.QuizDocument
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class XxtArchiveTest {

    @Test
    fun writeAndRead_preservesMetadataFlagsImagesAndChecksums() {
        val doc = XxtArchive.documentOf(
            QuizDocument(
                title = "生理学第一章",
                fileName = "phys.pdf",
                extractedText = "原文",
                summary = "摘要",
                questionsJson = """[{"question":"Q1","options":["A","B"],"correctAnswers":["A"],"explanation":"解析"}]""",
                createdAt = 123456L,
            )
        )
        val imgBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x01, 0x02)
        val bytes = XxtArchive.write(
            documents = listOf(doc),
            masteredKeys = setOf("doc_1_q_0"),
            favoriteKeys = setOf("doc_1_q_1"),
            importantKeys = setOf("doc_1_q_2"),
            slashedKeys = setOf("doc_1_q_3"),
            images = mapOf("fig1.png" to imgBytes),
            appVersionName = "1.1.0",
            appVersionCode = 2,
            dbVersion = 2,
        )

        val content = XxtArchive.read(bytes)
        assertEquals(XxtArchive.CURRENT_VERSION, content.manifest.version)
        assertEquals("1.1.0", content.manifest.appVersionName)
        assertEquals(2, content.manifest.appVersionCode)
        assertEquals(2, content.manifest.dbVersion)
        assertTrue(content.manifest.dataSha256.length == 64)
        assertEquals(XxtArchive.sha256Hex(imgBytes), content.manifest.imageSha256["fig1.png"])
        assertEquals(listOf("doc_1_q_0"), content.data.masteredKeys)
        assertEquals(listOf("doc_1_q_1"), content.data.favoriteKeys)
        assertEquals(listOf("doc_1_q_2"), content.data.importantKeys)
        assertEquals(listOf("doc_1_q_3"), content.data.slashedKeys)
        assertArrayEquals(imgBytes, content.images["fig1.png"])
    }

    @Test(expected = IllegalArgumentException::class)
    fun read_rejectsTamperedDataJson() {
        val doc = XxtArchive.documentOf(
            QuizDocument(title = "T1", fileName = "t.txt", extractedText = "", summary = "", questionsJson = "[]")
        )
        val original = XxtArchive.write(documents = listOf(doc))
        val tampered = replaceZipEntry(original, "data.json", """{"documents":[]}""".toByteArray(Charsets.UTF_8))
        XxtArchive.read(tampered)
    }

    @Test(expected = IllegalArgumentException::class)
    fun read_rejectsTamperedImage() {
        val doc = XxtArchive.documentOf(
            QuizDocument(title = "T2", fileName = "t.txt", extractedText = "", summary = "", questionsJson = "[]")
        )
        val original = XxtArchive.write(
            documents = listOf(doc),
            images = mapOf("a.png" to byteArrayOf(1, 2, 3)),
        )
        val tampered = replaceZipEntry(original, "images/a.png", byteArrayOf(9, 9, 9))
        XxtArchive.read(tampered)
    }

    @Test
    fun read_supportsLegacyV1ManifestWithoutChecksums() {
        val manifest = """{"app":"xiaoxintiku","format":"xxt","version":1,"documentCount":1}"""
        val data = """{"documents":[{"title":"旧版题库","questionsJson":"[]"}],"attempts":[],"masteredKeys":["k1"],"images":[]}"""
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifest.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("data.json"))
            zos.write(data.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val content = XxtArchive.read(bos.toByteArray())
        assertEquals(1, content.manifest.version)
        assertEquals("", content.manifest.dataSha256)
        assertEquals("旧版题库", content.data.documents.single().title)
        assertEquals(listOf("k1"), content.data.masteredKeys)
        assertTrue(content.data.favoriteKeys.isEmpty())
    }

    private fun replaceZipEntry(zipBytes: ByteArray, targetName: String, newContent: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipInputStream(zipBytes.inputStream()).use { zis ->
            ZipOutputStream(bos).use { zos ->
                var entry = zis.nextEntry
                while (entry != null) {
                    zos.putNextEntry(ZipEntry(entry.name))
                    if (entry.name == targetName) {
                        zos.write(newContent)
                    } else {
                        zos.write(zis.readBytes())
                    }
                    zos.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return bos.toByteArray()
    }
}
