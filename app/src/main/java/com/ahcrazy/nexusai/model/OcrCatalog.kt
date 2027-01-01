package com.ahcrazy.nexusai.model

private const val BASE = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/65727574dfcd264acbb0c3e07860e4e9e9b22185"
val ocrCatalog = listOf(
    ModelSpec("ocr-ara", "OCR • Arabic", "$BASE/ara.traineddata", "e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729", 1432056L),
    ModelSpec("ocr-eng", "OCR • English", "$BASE/eng.traineddata", "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2", 4113088L)
)
