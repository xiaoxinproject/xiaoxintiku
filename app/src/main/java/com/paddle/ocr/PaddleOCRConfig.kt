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

package com.paddle.ocr

data class PaddleOCRConfig(
    /**
     * 配置全部保持官方 PP-OCRv6_tiny 的 inference.yml 默认值：
     * - detLimitSideLen=64 / min：短边小于 64 才放大，正常大图不缩放（保小字细节）；
     * - detMaxSideLimit=1920：长边封顶在 1920（与 RapidOCR 相同量级）。
     *   旧版 4000 会让一张 3000px 的扫描图直接构建 3000x2250 的检测张量，
     *   CPU 上单页耗时成倍上升，且没有提升小字召回；
     * - 阈值（thresh/boxThresh/unclipRatio）不再硬编码 ——
     *   运行时从 det/inference.yml 读取（见 DetPostProcessConfig）。
     */
    val detImgMode: String = "BGR",
    val detLimitSideLen: Int = 64,
    val detLimitType: String = "min",
    val detMaxSideLimit: Int = 1920,
    val detThresh: Float = 0.2f,
    val detBoxThresh: Float = 0.4f,
    val detUnclipRatio: Float = 1.4f,
    val detMaxCandidates: Int = 3000,
    val detUseDilation: Boolean = true,
    val detScoreMode: String = "fast",
    val detBoxType: String = "quad",
    val recScoreThresh: Float = 0.0f,
    val recBatchSize: Int = 1,
)
