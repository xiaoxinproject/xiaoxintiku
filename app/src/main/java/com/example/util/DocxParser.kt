package com.example.util

import android.util.Log
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.zip.ZipInputStream

object DocxParser {
    private const val TAG = "DocxParser"

    fun extractText(inputStream: InputStream): String {
        try {
            val zipInputStream = ZipInputStream(inputStream)
            var entry = zipInputStream.nextEntry
            var extractedText = ""
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val content = zipInputStream.bufferedReader(Charsets.UTF_8).readText()
                    extractedText = parseXmlText(content)
                    break
                }
                entry = zipInputStream.nextEntry
            }
            zipInputStream.close()
            return extractedText
        } catch (e: Exception) {
            Log.e(TAG, "Error extracting text from docx", e)
            throw e
        }
    }

    private fun parseXmlText(xmlContent: String): String {
        val builder = StringBuilder()
        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val parser = factory.newPullParser()
            parser.setInput(xmlContent.reader())
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                val name = parser.name
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        // Check for standard w:t tag (often just "t" with namespace awareness on)
                        if (name == "t" || name == "w:t") {
                            builder.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        // Check for paragraph block closing to introduce double line breaks
                        if (name == "p" || name == "w:p") {
                            builder.append("\n\n")
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing document XML", e)
            // Fallback: If XML pull parser fails, use regex-based tag extraction as an ultra-robust safety net
            return extractTextUsingRegex(xmlContent)
        }
        return builder.toString().trim()
    }

    private fun extractTextUsingRegex(xmlContent: String): String {
        val cleanedText = StringBuilder()
        // Simple regex matching all paragraph tags and extracting w:t content
        val pPattern = java.util.regex.Pattern.compile("<w:p(?: [^>]*)?>(.*?)</w:p>")
        val tPattern = java.util.regex.Pattern.compile("<w:t(?: [^>]*)?>(.*?)</w:t>")
        
        val pMatcher = pPattern.matcher(xmlContent)
        while (pMatcher.find()) {
            val pContent = pMatcher.group(1) ?: ""
            val tMatcher = tPattern.matcher(pContent)
            while (tMatcher.find()) {
                val text = tMatcher.group(1) ?: ""
                // Decode XML entities manually for the fallback path
                val decoded = text
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&apos;", "'")
                cleanedText.append(decoded)
            }
            cleanedText.append("\n\n")
        }
        
        if (cleanedText.isEmpty()) {
            // Ultimate fallback: strip all XML tags
            val tagPattern = java.util.regex.Pattern.compile("<[^>]+>")
            val stripped = tagPattern.matcher(xmlContent).replaceAll("")
            return stripped.trim()
        }
        return cleanedText.toString().trim()
    }
}
