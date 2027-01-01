package com.ahcrazy.nexusai.model

private const val BASE = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/65727574dfcd264acbb0c3e07860e4e9e9b22185"
val ocrCatalog = listOf(
    ModelSpec("ocr-ara", "OCR • Arabic", "$BASE/ara.traineddata", "e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729", 1432056L),
    ModelSpec("ocr-eng", "OCR • English", "$BASE/eng.traineddata", "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2", 4113088L)
)

/** Publisher tessdata_best 4.1.0 exact bytes and SHA-256 checked in CI. */
private const val BEST = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/e2aad9b983032bb1beff9133104a67cdbb87ca4d"
val accuracyOcrCatalog = listOf(
    ModelSpec("ocr-best-ara", "OCR accuracy • Arabic", "$BEST/ara.traineddata", "ab9d157d8e38ca00e7e39c7d5363a5239e053f5b0dbdb3167dde9d8124335896", 12603724L),
    ModelSpec("ocr-best-eng", "OCR accuracy • English", "$BEST/eng.traineddata", "8280aed0782fe27257a68ea10fe7ef324ca0f8d85bd2fd145d1c2b560bcb66ba", 15400601L)
)
