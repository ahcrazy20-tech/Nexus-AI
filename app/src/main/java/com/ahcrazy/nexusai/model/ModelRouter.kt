package com.ahcrazy.nexusai.model

/** Conservative planning heuristic. Actual compatibility and peak usage require device benchmarks. */
object ModelRouter {
    fun requiredRam(spec: ModelSpec, multimodal: Boolean): Long =
        spec.bytes + (if (multimodal) 2048L else 1536L) * 1024 * 1024

    fun choose(models: List<ModelSpec>, availableRam: Long, thinking: Boolean, multimodal: Boolean): ModelSpec? {
        val eligible = models.filter { requiredRam(it, multimodal) <= availableRam }
        return if (thinking || multimodal) eligible.maxByOrNull { it.bytes }
        else eligible.minByOrNull { it.bytes }
    }
}
