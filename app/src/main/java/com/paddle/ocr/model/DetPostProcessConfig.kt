// Copyright (c) 2026 PaddlePaddle Authors. All Rights Reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.paddle.ocr.model

import android.content.Context
import com.paddle.ocr.util.YamlUtils

/**
 * 检测模型的阈值配置，来源 `det/inference.yml` 的 PostProcess 段。
 *
 * 官方模型自带一套实测调好的阈值（PP-OCRv6_tiny_det：thresh 0.2 / box_thresh 0.4 /
 * unclip_ratio 1.4），硬编码成别的数值会直接改变「哪些文本行能被检出」：
 * box_thresh 调高会让低对比度、小字号的行被整行丢弃 —— 这正是旧版硬编码
 * 0.6 / 0.3 / 1.5 时弱光拍照漏行、错行的根源。
 */
data class DetPostProcessConfig(
    val thresh: Float,
    val boxThresh: Float,
    val unclipRatio: Float,
    val maxCandidates: Int,
) {
    companion object {
        /** 与官方 PP-OCRv6_tiny_det 的 inference.yml 一致，仅作缺省兜底。 */
        val DEFAULT = DetPostProcessConfig(
            thresh = 0.2f,
            boxThresh = 0.4f,
            unclipRatio = 1.4f,
            maxCandidates = 3000,
        )

        fun parse(context: Context, assetPath: String): DetPostProcessConfig {
            val content = try {
                context.assets.open(assetPath).bufferedReader().use { it.readText() }
            } catch (t: Throwable) {
                return DEFAULT
            }
            return parse(content) ?: DEFAULT
        }

        /** 解析 YAML 文本（不依赖 Robolectric，便于纯 JVM 单测）。 */
        internal fun parse(content: String): DetPostProcessConfig? {
            val lines = content.replace("\r\n", "\n").replace('\r', '\n').lines()
            val postLine = lines.indexOfFirst { it.trim() == "PostProcess:" }
            if (postLine < 0) return null
            val postIndent = YamlUtils.leadingSpaces(lines[postLine])
            var thresh: Float? = null
            var boxThresh: Float? = null
            var unclipRatio: Float? = null
            var maxCandidates: Int? = null
            var i = postLine + 1
            while (i < lines.size) {
                val line = lines[i]
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    i++
                    continue
                }
                val indent = YamlUtils.leadingSpaces(line)
                if (indent <= postIndent) break
                val colon = trimmed.indexOf(':')
                if (colon > 0) {
                    val key = trimmed.substring(0, colon).trim()
                    val value = parseFloatOrNull(trimmed.substring(colon + 1).trim())
                    when (key) {
                        "thresh" -> thresh = value
                        "box_thresh" -> boxThresh = value
                        "unclip_ratio" -> unclipRatio = value
                        "max_candidates" -> maxCandidates = value?.toInt()
                    }
                }
                i++
            }
            if (thresh == null || boxThresh == null || unclipRatio == null) return null
            return DetPostProcessConfig(
                thresh = thresh,
                boxThresh = boxThresh,
                unclipRatio = unclipRatio,
                maxCandidates = (maxCandidates ?: DEFAULT.maxCandidates).coerceAtLeast(1),
            )
        }

        /** YAML 数值可能带引号或行尾注释，如 `0.2 # xxx` 或 "0.4"。 */
        private fun parseFloatOrNull(raw: String): Float? {
            val cleaned = raw.substringBefore('#').trim().trim('"', '\'')
            return cleaned.toFloatOrNull()
        }
    }
}
