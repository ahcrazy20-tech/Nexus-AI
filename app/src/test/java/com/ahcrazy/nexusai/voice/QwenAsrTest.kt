package com.ahcrazy.nexusai.voice
import org.junit.Assert.*
import org.junit.Test
class QwenAsrTest {
    @Test fun refusesTraversal() {
        assertThrows(IllegalArgumentException::class.java) { QwenAsr.safeAsset("sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25/tokenizer/../../x") }
    }
    @Test fun permitsOnlyModelAssets() {
        assertEquals("encoder.int8.onnx", QwenAsr.safeAsset("sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25/encoder.int8.onnx"))
        assertNull(QwenAsr.safeAsset("sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25/test_wavs/1.wav"))
    }
}
