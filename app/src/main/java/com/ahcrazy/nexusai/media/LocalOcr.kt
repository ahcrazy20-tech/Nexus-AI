package com.ahcrazy.nexusai.media

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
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
    private fun luminance(color: Int): Int =
        (((color shr 16) and 255) * 299 + ((color shr 8) and 255) * 587 + (color and 255) * 114) / 1000

    /** Crop generous white margins only when corner colors indicate a light background.
     * A colored or dark photograph keeps its original image. */
    private fun cropLightBackground(bitmap: Bitmap): Bitmap {
        val w = bitmap.width; val h = bitmap.height
        if (w < 16 || h < 16) return bitmap
        if (listOf(bitmap.getPixel(0,0), bitmap.getPixel(w-1,0), bitmap.getPixel(0,h-1), bitmap.getPixel(w-1,h-1)).any { luminance(it) < 210 }) return bitmap
        var left = w; var top = h; var right = -1; var bottom = -1
        val row = IntArray(w)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) if (luminance(row[x]) < 160) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
        if (right - left < 8 || bottom - top < 8) return bitmap
        val margin = (h / 7).coerceIn(12, 40)
        left = (left-margin).coerceAtLeast(0); top = (top-margin).coerceAtLeast(0)
        right = (right+margin).coerceAtMost(w-1); bottom = (bottom+margin).coerceAtMost(h-1)
        return Bitmap.createBitmap(bitmap, left, top, right-left+1, bottom-top+1)
    }

    suspend fun extract(context: Context, image: LocalImage, language: String = "ara+eng", accuracy: Boolean = false): DocumentText = withContext(Dispatchers.IO) {
        val models = ModelFiles(context)
        val root = File(context.cacheDir, "ocr-" + UUID.randomUUID())
        val data = File(root, "tessdata")
        check(data.mkdirs()) { "Cannot create OCR workspace" }
        try {
            require(language in setOf("ara", "eng", "ara+eng")) { "Unsupported OCR language" }
            val wanted = language.split("+").toSet()
            val catalog = (if (accuracy) accuracyOcrCatalog else ocrCatalog).filter { it.id.substringAfterLast("-") in wanted }
            for (spec in catalog) {
                val source = models.complete(spec)
                require(source.isFile && source.length() == spec.bytes && sha256(source).equals(spec.sha256, true)) {
                    "Download the selected ${spec.name} pack in Models first"
                }
                source.copyTo(File(data, spec.id.substringAfterLast("-") + ".traineddata"))
            }
            val bitmap = BitmapFactory.decodeByteArray(image.jpeg, 0, image.jpeg.size)
                ?: error("Cannot decode OCR image")
            try {
                val engine = TessBaseAPI()
                try {
                    check(engine.init(root.absolutePath, language)) { "OCR initialization failed" }
                    engine.setImage(bitmap)
                    var text = engine.getUTF8Text().orEmpty().trim()
                    var rawLineRetry = false
                    if (text.isBlank()) {
                        // Tesseract PSM 13 treats the image as a raw text line. Only use
                        // it after ordinary page recognition returns nothing.
                        val cropped = cropLightBackground(bitmap)
                        try {
                            engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_RAW_LINE)
                            engine.setImage(cropped)
                            text = engine.getUTF8Text().orEmpty().trim()
                            rawLineRetry = text.isNotBlank()
                        } finally { if (cropped !== bitmap) cropped.recycle() }
                    }
                    check(text.isNotBlank()) { "No text detected; use a sharper image or crop to the text" }
                    val mode = if (accuracy) "OCR accuracy" else "OCR fast"
                    val retry = if (rawLineRetry) "; single-line retry" else ""
                    DocumentText(image.name + " ($mode$retry)", text.take(100_000), text.length > 100_000)
                } finally { engine.recycle() }
            } finally { bitmap.recycle() }
        } finally { root.deleteRecursively() }
    }
}
