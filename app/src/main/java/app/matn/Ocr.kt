package app.matn

import android.content.Context
import android.graphics.*
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

object Ocr {

    private val ALL_LANGS = listOf("fas", "ara", "eng")
    private var api: TessBaseAPI? = null
    private var loadedLangs = ""

    fun mode(c: Context) = c.getSharedPreferences("matn_store", 0).getInt("ocr_mode", 1)
    fun setMode(c: Context, m: Int) =
        c.getSharedPreferences("matn_store", 0).edit().putInt("ocr_mode", m).apply()

    /** Convert Arabic letters to Persian forms */
    private fun fixPersian(s: String) = s
        .replace('ي', 'ی')
        .replace('ك', 'ک')
        .replace('ة', 'ه')
        .trim()

    /** Simple but effective image preprocessing */
    private fun preprocess(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Grayscale + contrast boost via ColorMatrix
        val cm = ColorMatrix(
            floatArrayOf(
                0.3f, 0.59f, 0.11f, 0f, 0f,
                0.3f, 0.59f, 0.11f, 0f, 0f,
                0.3f, 0.59f, 0.11f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        // Increase contrast
        val contrast = 1.35f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun scaleIfNeeded(src: Bitmap, maxSide: Int = 1800): Pair<Bitmap, Float> {
        val big = maxOf(src.width, src.height)
        return if (big > maxSide) {
            val k = maxSide.toFloat() / big
            val scaled = Bitmap.createScaledBitmap(
                src,
                maxOf(1, (src.width * k).toInt()),
                maxOf(1, (src.height * k).toInt()),
                true
            )
            scaled to k
        } else if (big < 500) {
            // Upscale small images a bit
            val k = 1.8f
            val scaled = Bitmap.createScaledBitmap(
                src,
                maxOf(1, (src.width * k).toInt()),
                maxOf(1, (src.height * k).toInt()),
                true
            )
            scaled to k
        } else {
            src to 1f
        }
    }

    private fun engine(c: Context, langs: String): TessBaseAPI {
        api?.let {
            if (loadedLangs == langs) return it
            it.recycle()
        }
        api = null

        val dir = File(c.filesDir, "tessdata").apply { mkdirs() }
        for (lang in ALL_LANGS) {
            val dest = File(dir, "$lang.traineddata")
            if (!dest.exists()) {
                try {
                    val tmp = File(dir, "$lang.tmp")
                    c.assets.open("tessdata/$lang.traineddata").use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    }
                    tmp.renameTo(dest)
                } catch (e: Exception) {
                    // traineddata missing – will fail later with clear message
                }
            }
        }

        val tess = TessBaseAPI()
        if (!tess.init(c.filesDir.absolutePath, langs)) {
            tess.recycle()
            throw IllegalStateException("موتور Tesseract راه‌اندازی نشد. فایل‌های traineddata را بررسی کنید.")
        }
        // Better page segmentation for mixed content
        tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
        api = tess
        loadedLangs = langs
        return tess
    }

    @Synchronized
    fun warm(c: Context) {
        try {
            if (mode(c) != 0) {
                val langs = if (mode(c) == 2) "ara+eng" else "fas+eng"
                engine(c, langs)
            }
        } catch (_: Exception) {}
    }

    @Synchronized
    fun read(c: Context, src: Bitmap): List<Line> {
        val (scaled, scale) = scaleIfNeeded(src)
        val processed = preprocess(scaled)
        val out = mutableListOf<Line>()

        fun add(text: String, box: Rect) {
            val clean = fixPersian(text)
            if (clean.isNotBlank()) {
                val r = Rect(
                    (box.left / scale).toInt(),
                    (box.top / scale).toInt(),
                    (box.right / scale).toInt(),
                    (box.bottom / scale).toInt()
                )
                out.add(Line(clean, r))
            }
        }

        val currentMode = mode(c)

        // Mode 0 → pure ML Kit (fast English)
        if (currentMode == 0) {
            runMlKit(processed, ::add)
            return out
        }

        // For Persian / Arabic: try ML Kit first (sometimes catches Latin parts well),
        // then always run Tesseract for better accuracy on non-Latin scripts.
        try {
            runMlKit(processed) { text, box ->
                // Only keep lines that look mostly Latin (to avoid junk)
                val latinRatio = text.count { it in 'A'..'Z' || it in 'a'..'z' || it.isDigit() }
                    .toFloat() / maxOf(1, text.length)
                if (latinRatio > 0.6f) add(text, box)
            }
        } catch (_: Exception) {}

        // Main Tesseract pass
        val langs = if (currentMode == 2) "ara+eng" else "fas+eng"
        val tess = engine(c, langs)
        tess.setImage(processed)
        tess.getUTF8Text() // force recognition

        val iterator = tess.resultIterator
        if (iterator != null) {
            val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
            iterator.begin()
            do {
                val txt = iterator.getUTF8Text(level) ?: ""
                val box = iterator.getBoundingRect(level)
                add(txt, box)
            } while (iterator.next(level))
            iterator.delete()
        }
        tess.clear()

        // Prefer Tesseract results when both exist (better for Farsi/Arabic)
        // Simple dedup by approximate position
        return out.distinctBy { "${it.box.centerX() / 20}_${it.box.centerY() / 20}_${it.text.take(12)}" }
    }

    private fun runMlKit(bmp: Bitmap, add: (String, Rect) -> Unit) {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val result = Tasks.await(client.process(InputImage.fromBitmap(bmp, 0)))
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    line.boundingBox?.let { add(line.text, it) }
                }
            }
        } finally {
            client.close()
        }
    }

    fun readQr(bitmap: Bitmap): String? = try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        MultiFormatReader().decode(binary).text
    } catch (_: Exception) {
        null
    }
}
