package com.ahcrazy.nexusai.model

enum class PackGroup(val title: String, val description: String) {
    FAST("Fast local AI", "Lower memory conversation and general tasks"),
    POWER("Advanced local AI", "Larger models for more demanding reasoning; test speed on your device"),
    VISION("Multimodal AI", "Image and audio inputs through compatible LiteRT models"),
    OCR("Document OCR", "Fast Arabic and English recognition; download the selected language packs"),
    ACCURACY("Document accuracy", "Experimental larger OCR models; select accuracy mode explicitly in Chat"),
    SPEECH("Speech recognition", "Optional neural offline microphone transcription"),
    VOICE("Neural voice", "Optional Arabic speech generation"),
    CUSTOM("Custom verified sources", "User-supplied artifacts; compatibility is not assumed")
}
data class PackProfile(val group: PackGroup, val ramEstimate: Long?, val extractionReserve: Long = 0)
private const val GiB = 1073741824L
fun packProfile(spec: ModelSpec): PackProfile = when (spec.id) {
    "gemma4-e2b" -> PackProfile(PackGroup.FAST, ModelRouter.requiredRam(spec, false))
    "gemma4-e4b" -> PackProfile(PackGroup.VISION, ModelRouter.requiredRam(spec, true))
    "qwen35-4b-q4", "qwen35-9b-q4" -> PackProfile(PackGroup.POWER, ModelRouter.requiredRam(spec, false))
    "ocr-ara", "ocr-eng" -> PackProfile(PackGroup.OCR, null)
    "ocr-best-ara", "ocr-best-eng" -> PackProfile(PackGroup.ACCURACY, null)
    qwenAsrPack.id -> PackProfile(PackGroup.SPEECH, 3 * GiB, 2 * GiB)
    arabicVoicePack.id -> PackProfile(PackGroup.VOICE, null, GiB / 4)
    else -> PackProfile(PackGroup.CUSTOM, null)
}
fun remainingPackStorage(spec: ModelSpec, downloaded: Long, installed: Boolean, extracted: Boolean): Long {
    val remaining = if (installed) 0 else (spec.bytes - downloaded.coerceIn(0, spec.bytes))
    return remaining + if (extracted) 0 else packProfile(spec).extractionReserve
}
val builtInPacks = verifiedCatalog + ocrCatalog + accuracyOcrCatalog + listOf(qwenAsrPack, arabicVoicePack)
