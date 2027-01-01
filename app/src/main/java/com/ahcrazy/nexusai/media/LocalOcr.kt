package com.ahcrazy.nexusai.media

import android.content.Context
import android.graphics.BitmapFactory
import com.ahcrazy.nexusai.documents.DocumentText
import com.ahcrazy.nexusai.model.ModelFiles
import com.ahcrazy.nexusai.model.ocrCatalog
import com.ahcrazy.nexusai.model.accuracyOcrCatalog
import com.ahcrazy.nexusai.model.sha256
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object LocalOcr {
    suspend fun extract(context: Context, image: LocalImage): DocumentText = withContext(Dispatchers.IO) {
        val models = ModelFiles(context)
        val root = File(context.cacheDir, "ocr-" + UUID.randomUUID())
        val data = File(root, "tessdata")
        check(data.mkdirs()) { "Cannot create OCR workspace" }
        try {
            val catalog = if (accuracyOcrCatalog.all { models.complete(it).isFile && models.complete(it).length() == it.bytes })
                accuracyOcrCatalog else ocrCatalog
            for (spec in catalog) {
                val source = models.complete(spec)
                require(source.isFile && source.length() == spec.bytes && sha256(source).equals(spec.sha256, true)) {
                    "Download Arabic and English OCR packs in Models first"
                }
                source.copyTo(File(data, spec.id.substringAfterLast("-") + ".traineddata"))
            }
            val bitmap = BitmapFactory.decodeByteArray(image.jpeg, 0, image.jpeg.size)
                ?: error("Cannot decode OCR image")
            try {
                val engine = TessBaseAPI()
                try {
                    check(engine.init(root.absolutePath, "ara+eng")) { "OCR initialization failed" }
                    engine.setImage(bitmap)
                    val text = engine.getUTF8Text().orEmpty().trim()
                    check(text.isNotBlank()) { "No text detected; use a sharper image" }
                    DocumentText(image.name + if (catalog == accuracyOcrCatalog) " (OCR accuracy)" else " (OCR fast)", text.take(100_000), text.length > 100_000)
                } finally { engine.recycle() }
            } finally { bitmap.recycle() }
        } finally { root.deleteRecursively() }
    }
}
