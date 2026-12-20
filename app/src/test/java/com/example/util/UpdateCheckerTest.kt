package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun parseManifestReadsVersionFields() {
        val json = """{"versionCode":5,"versionName":"1.4.0","changelog":"修复若干问题","downloadUrl":"https://example.com/a.apk","force":true}"""
        val info = UpdateChecker.parseManifest(json)!!
        assertEquals(5, info.versionCode)
        assertEquals("1.4.0", info.versionName)
        assertEquals("修复若干问题", info.changelog)
        assertEquals("https://example.com/a.apk", info.downloadUrl)
        assertTrue(info.force)
    }

    @Test
    fun parseManifestSupportsAlternativeKeys() {
        val json = """{"versionCode":3,"changes":"更新内容","url":"https://x/y.apk"}"""
        val info = UpdateChecker.parseManifest(json)!!
        assertEquals("更新内容", info.changelog)
        assertEquals("https://x/y.apk", info.downloadUrl)
    }

    @Test
    fun invalidManifestReturnsNull() {
        assertNull(UpdateChecker.parseManifest("not json"))
        assertNull(UpdateChecker.parseManifest("""{"versionCode":0}"""))
    }

    @Test
    fun isNewerComparesVersionCode() {
        assertTrue(UpdateChecker.isNewer(5, 4))
        assertFalse(UpdateChecker.isNewer(4, 4))
        assertFalse(UpdateChecker.isNewer(3, 4))
    }

    @Test
    fun defaultManifestUrlsIncludeMultipleMirrors() {
        assertTrue(UpdateChecker.manifestUrls.size >= 2)
        assertTrue(UpdateChecker.manifestUrls.any { it.contains("jsdelivr") })
        assertTrue(UpdateChecker.manifestUrls.any { it.contains("github") })
    }

    @Test
    fun fetchFirstNewer_fallsBackAcrossFailingAndStaleSources() {
        val urls = listOf("https://mirror-1", "https://mirror-2", "https://mirror-3", "https://mirror-4")
        val visited = mutableListOf<String>()
        val result = UpdateChecker.fetchFirstNewer(urls, currentVersionCode = 2) { url ->
            visited.add(url)
            when (url) {
                "https://mirror-1" -> throw RuntimeException("timeout")
                "https://mirror-2" -> "invalid json"
                "https://mirror-3" -> """{"versionCode":2,"versionName":"1.1.0"}"""
                "https://mirror-4" -> """{"versionCode":4,"versionName":"1.3.0","changelog":"多源更新"}"""
                else -> null
            }
        }
        assertEquals(urls, visited)
        assertEquals(4, result?.versionCode)
        assertEquals("1.3.0", result?.versionName)
    }

    @Test
    fun fetchFirstNewer_returnsNullWhenNoSourceIsNewer() {
        val result = UpdateChecker.fetchFirstNewer(
            urls = listOf("https://a", "https://b"),
            currentVersionCode = 5,
        ) { """{"versionCode":5}""" }
        assertNull(result)
    }
}
