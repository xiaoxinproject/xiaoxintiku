package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavClientTest {

    @Test
    fun normalizeServerBase_addsSchemeAndTrailingSlash() {
        assertEquals("https://dav.example.com/backup/", WebDavClient.normalizeServerBase("dav.example.com/backup"))
        assertEquals("https://dav.example.com/backup/", WebDavClient.normalizeServerBase("https://dav.example.com/backup/"))
        assertEquals("", WebDavClient.normalizeServerBase("   "))
    }

    @Test
    fun normalizeServerBase_stripsPastedBackupFilename() {
        assertEquals(
            "https://dav.example.com/xiaoxintiku/",
            WebDavClient.normalizeServerBase("https://dav.example.com/xiaoxintiku/xiaoxin_quiz_backup.xxt"),
        )
        assertEquals(
            "https://dav.example.com/xiaoxintiku/",
            WebDavClient.normalizeServerBase("https://dav.example.com/xiaoxintiku/xiaoxin_quiz_backup.json"),
        )
    }

    @Test
    fun resolveXxtBackupPaths_routesNutstoreRootIntoSubdir() {
        val (dir, file) = WebDavClient.resolveXxtBackupPaths("https://dav.jianguoyun.com/dav")
        assertEquals("https://dav.jianguoyun.com/dav/xiaoxintiku/", dir)
        assertEquals("https://dav.jianguoyun.com/dav/xiaoxintiku/xiaoxin_quiz_backup.xxt", file)
    }

    @Test
    fun resolveXxtBackupPaths_keepsCustomServerDirectory() {
        val (dir, file) = WebDavClient.resolveXxtBackupPaths("https://nas.local/webdav/quiz/")
        assertEquals("https://nas.local/webdav/quiz/", dir)
        assertEquals("https://nas.local/webdav/quiz/xiaoxin_quiz_backup.xxt", file)
    }

    @Test
    fun statusErrorMessage_formatsKnownCodes() {
        assertTrue(WebDavClient.statusErrorMessage(401, "上传").contains("401"))
        assertTrue(WebDavClient.statusErrorMessage(403, "上传").contains("403"))
        assertTrue(WebDavClient.statusErrorMessage(404, "下载").contains("404"))
        assertTrue(WebDavClient.statusErrorMessage(507, "上传", "Insufficient Storage").contains("507"))
    }
}
