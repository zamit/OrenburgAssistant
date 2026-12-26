package ru.orenburg.assistant.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Распознавание показаний счётчика по фото.
 *
 * Используется офлайн-OCR ML Kit (модель встроена в APK, работает без интернета).
 * [API] Для сложных табло (блики, наклон, механические ролики) можно
 * дополнительно отправлять фото на серверную VLM и брать лучший результат.
 */
object MeterOcr {

    data class Result(
        val value: Double?,
        val confidence: Double,
        val raw: String
    )

    private val digitRun = Regex("\\d[\\d\\s]{2,}\\d")

    /** Распознаёт весь текст на фото. Вызывать из корутины на Dispatchers.IO. */
    suspend fun recognizeText(context: Context, uri: Uri): String =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val image = InputImage.fromFilePath(context, uri)
                recognizer.process(image)
                    .addOnSuccessListener { text ->
                        recognizer.close()
                        cont.resume(text.text)
                    }
                    .addOnFailureListener {
                        recognizer.close()
                        cont.resume("")
                    }
            } catch (e: Exception) {
                recognizer.close()
                cont.resume("")
            }
        }

    /**
     * Русскоязычное OCR (Tesseract 5, модель rus из assets/tessdata/rus.traineddata).
     * Используется для квитанций ЖКХ: ML Kit Text Recognition v2 кириллицу не читает.
     * Первый вызов распаковывает модель (~3,9 МБ) в filesDir/tessdata.
     */
    suspend fun recognizeRu(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val bmp = loadBitmap(context, uri) ?: return@withContext ""
        if (!prepareRusData(context)) return@withContext ""
        val tess = try {
            TessBaseAPI()
        } catch (e: Throwable) {
            return@withContext ""
        }
        try {
            if (!tess.init(context.filesDir.absolutePath, "rus")) return@withContext ""
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            tess.setImage(bmp)
            tess.getUTF8Text().orEmpty()
        } catch (e: Throwable) {
            ""
        } finally {
            try {
                tess.recycle()
            } catch (_: Throwable) {
            }
        }
    }

    /** Модель rus.traineddata: assets/tessdata → filesDir/tessdata (Tesseract ищет её только там). */
    private fun prepareRusData(context: Context): Boolean {
        val dir = File(context.filesDir, "tessdata")
        val file = File(dir, "rus.traineddata")
        if (file.exists() && file.length() > 500_000) return true
        return try {
            if (!dir.exists()) dir.mkdirs()
            context.assets.open("tessdata/rus.traineddata").use { input ->
                FileOutputStream(file).use { out -> input.copyTo(out, 64 * 1024) }
            }
            file.exists() && file.length() > 500_000
        } catch (e: Throwable) {
            false
        }
    }

    /** Загружает фото с учётом EXIF-поворота, уменьшая до ~2200 px по длинной стороне. */
    private fun loadBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth > 0 && (bounds.outWidth / sample > 2200 || bounds.outHeight / sample > 2200)) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            val orientation = context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees != 0f) {
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)
            } else bmp
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * Разбирает распознанный текст и возвращает показание.
     * @param decimals число знаков после запятой (для воды — 3, для электро — 0 и т.д.)
     */
    fun parse(raw: String, decimals: Int): Result {
        if (raw.isBlank()) return Result(null, 0.0, raw)
        val candidates = digitRun.findAll(raw)
            .map { it.value.replace(" ", "") }
            .filter { it.length in 4..9 }
            .toList()
            .sortedByDescending { it.length }

        val digits = candidates.firstOrNull()
            ?: raw.filter { it.isDigit() }.takeIf { it.length >= 4 }
            ?: return Result(null, 0.0, raw)

        val d = digits.takeLast(9).toDoubleOrNull() ?: return Result(null, 0.0, raw)
        val value = d / Math.pow(10.0, decimals.toDouble())
        val confidence = when {
            digits.length in 7..9 && candidates.size == 1 -> 0.97
            digits.length in 6..9 -> 0.88
            else -> 0.75
        }
        return Result(value, confidence, raw)
    }
}
