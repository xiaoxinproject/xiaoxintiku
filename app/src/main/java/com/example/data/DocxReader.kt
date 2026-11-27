package com.example.data

import android.content.Context
import android.net.Uri
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.zip.ZipInputStream

object DocxReader {
    fun readDocxText(context: Context, uri: Uri): String {
        val inputStream: InputStream = context.contentResolver.openInputStream(uri)
            ?: throw Exception("无法读取选择的文件。")
        val zipInputStream = ZipInputStream(inputStream)
        val textBuilder = StringBuilder()

        try {
            var entry = zipInputStream.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val parserFactory = XmlPullParserFactory.newInstance()
                    parserFactory.isNamespaceAware = true
                    val parser = parserFactory.newPullParser()
                    parser.setInput(zipInputStream, "UTF-8")

                    var eventType = parser.eventType
                    while (eventType != XmlPullParser.END_DOCUMENT) {
                        if (eventType == XmlPullParser.START_TAG) {
                            val name = parser.name
                            if (name == "t") {
                                val text = parser.nextText()
                                textBuilder.append(text)
                            }
                        } else if (eventType == XmlPullParser.END_TAG) {
                            val name = parser.name
                            if (name == "p" || name == "br" || name == "cr") {
                                textBuilder.append("\n")
                            }
                        }
                        eventType = parser.next()
                    }
                    break
                }
                entry = zipInputStream.nextEntry
            }
        } finally {
            zipInputStream.close()
            inputStream.close()
        }

        return textBuilder.toString().trim()
    }
}
