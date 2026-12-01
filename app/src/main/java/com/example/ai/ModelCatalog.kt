package com.example.ai

import com.example.data.model.ModelSpec

object ModelCatalog {
    val gemma4E2B = ModelSpec(
        id = "gemma-4-e2b",
        displayName = "Gemma 4 E2B",
        family = "Gemma 4 Family",
        fileName = "gemma-4-E2B-it.litertlm",
        huggingFaceRepo = "litert-community/gemma-4-E2B-it-litert-lm",
        approximateSizeBytes = 2_600_000_000L,
        sizeLabel = "2.6 GB",
        supportsVision = true,
        supportsTools = true,
        supportsThinking = true,
        description = "Recommended flagship multimodal Gemma 4 edge model with vision, tool calling, and deep reasoning on CPU & GPU."
    )

    val qwen3Compact = ModelSpec(
        id = "qwen3-0.6b",
        displayName = "Qwen 3 0.6B",
        family = "Qwen 3 Compact",
        fileName = "Qwen3-0.6B.litertlm",
        huggingFaceRepo = "litert-community/Qwen3-0.6B",
        approximateSizeBytes = 610_000_000L,
        sizeLabel = "0.6 GB",
        supportsVision = false,
        supportsTools = true,
        supportsThinking = true,
        description = "Ultra-lightweight 0.6 GB text & reasoning model for rapid offline inference on devices with tighter RAM."
    )

    val builtInModels: List<ModelSpec> = listOf(gemma4E2B, qwen3Compact)

    fun findById(id: String): ModelSpec? = builtInModels.firstOrNull { it.id == id }
}
