package app.matn

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import android.view.*
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread

class ScanActivity : Activity() {

    private lateinit var pickView: PickView
    private lateinit var resultEdit: EditText
    private lateinit var resultPanel: LinearLayout
    private lateinit var emptyHint: TextView
    private val langChips = mutableListOf<TextView>()
    private var tts: TtsHelper? = null
    private var currentBitmap: Bitmap? = null

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        tts = TtsHelper(this)

        val isScreen = intent.getBooleanExtra("screen", false)
        val bmp = if (isScreen) {
            CaptureService.shot ?: run {
                toast("تصویر صفحه در دسترس نیست")
                finish()
                return
            }
        } else {
            val uri = intent.data
                ?: intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                ?: run {
                    toast("عکسی انتخاب نشده")
                    finish()
                    return
                }
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val max = maxOf(info.size.width, info.size.height)
                    if (max > 2600) {
                        decoder.setTargetSize(
                            info.size.width * 2600 / max,
                            info.size.height * 2600 / max
                        )
                    }
                }.copy(Bitmap.Config.ARGB_8888, false)
            } catch (e: Exception) {
                toast("باز کردن عکس ممکن نشد")
                finish()
                return
            }
        }

        currentBitmap = bmp
        pickView = PickView(this, bmp)

        // ── Language chips ──
        val topBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(8))
            setBackgroundColor(Color.parseColor("#0B1220"))
        }
        listOf("⚡ English", "فارسی / کوردی", "العربية").forEachIndexed { i, label ->
            val chip = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13.5f
                setPadding(dp(16), dp(9), dp(16), dp(9))
                setOnClickListener {
                    if (!pickView.busy) {
                        Ocr.setMode(this@ScanActivity, i)
                        updateChips()
                        runOcr(bmp, pickView.area)
                    }
                }
                press()
            }
            langChips.add(chip)
            topBar.addView(chip, LinearLayout.LayoutParams(-2, -2).apply {
                setMargins(dp(5), 0, dp(5), 0)
            })
        }

        // ── Result panel ──
        resultEdit = EditText(this).apply {
            hint = "متن استخراج‌شده اینجا ظاهر می‌شود…"
            maxLines = 7
            minLines = 3
            setTextColor(Color.WHITE)
            setHintTextColor(MUTED)
            textSize = 15.5f
            background = round(14, Color.parseColor("#1E293B"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setTextIsSelectable(true)
        }

        emptyHint = TextView(this).apply {
            text = "متنی پیدا نشد\nناحیه را بزرگ‌تر انتخاب کنید یا زبان را عوض کنید"
            setTextColor(MUTED)
            gravity = Gravity.CENTER
            textSize = 14f
            setPadding(0, dp(16), 0, dp(8))
            visibility = View.GONE
        }

        resultPanel = column(16).apply {
            background = round(24, Color.parseColor("#0F172A"))
            visibility = View.GONE
            elevation = dp(12).toFloat()
        }
        resultPanel.addView(resultEdit, LinearLayout.LayoutParams(-1, -2))
        resultPanel.addView(emptyHint)

        // Primary actions row
        val primaryRow = LinearLayout(this)
        fun primaryBtn(label: String, color: Int = BLUE, action: () -> Unit) {
            val b = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(0, dp(14), 0, dp(14))
                background = round(14, color)
                setOnClickListener { action() }
                press()
            }
            primaryRow.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            })
        }
        primaryBtn("📋 کپی", BLUE) { copy(resultEdit.text.toString()) }
        primaryBtn("🔊 خواندن", Color.parseColor("#0EA5E9")) {
            tts?.speak(resultEdit.text.toString())
        }
        primaryBtn("📤 اشتراک", Color.parseColor("#8B5CF6")) {
            val text = resultEdit.text.toString()
            if (text.isBlank()) {
                toast("متنی نیست")
                return@primaryBtn
            }
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text),
                    "اشتراک‌گذاری متن"
                )
            )
        }
        resultPanel.addView(primaryRow, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10)
        })

        // Secondary actions
        val secondaryRow = LinearLayout(this).apply {
            setPadding(0, dp(6), 0, 0)
        }
        fun secondaryBtn(label: String, action: () -> Unit) {
            val b = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(SKY)
                textSize = 13f
                setPadding(0, dp(12), 0, dp(10))
                setOnClickListener { action() }
                press(0.94f)
            }
            secondaryRow.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        secondaryBtn("🔗 هوشمند") { showSmartActions() }
        secondaryBtn("💾 ذخیره") {
            val text = resultEdit.text.toString()
            if (text.isBlank()) {
                toast("متنی نیست")
                return@secondaryBtn
            }
            val title = text.lineSequence().firstOrNull()?.take(40) ?: "بدون عنوان"
            Store.add(this, "notes", title, text)
            toast("در یادداشت‌ها ذخیره شد")
            vibrate()
        }
        secondaryBtn("📄 فایل TXT") { saveAsTxt() }
        secondaryBtn("🌐 ترجمه") {
            val text = resultEdit.text.toString()
            if (text.isBlank()) {
                toast("متنی نیست")
                return@secondaryBtn
            }
            try {
                val uri = Uri.parse("https://translate.google.com/?sl=auto&tl=fa&text=${Uri.encode(text)}")
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: Exception) {
                toast("مرورگر پیدا نشد")
            }
        }
        resultPanel.addView(secondaryRow)

        // ── Root layout ──
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        root.addView(topBar)
        root.addView(pickView, LinearLayout.LayoutParams(-1, 0, 1f))

        val tip = TextView(this).apply {
            text = "دور متن کادر بکشید یا روی خط‌ها بزنید"
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            textSize = 13f
            setPadding(0, dp(8), 0, dp(6))
        }
        root.addView(tip)

        if (isScreen) {
            root.button("خواندن کل صفحه", Color.parseColor("#334155")) {
                if (!pickView.busy) runOcr(bmp, Rect(0, 0, bmp.width, bmp.height))
            }
        }

        root.addView(resultPanel, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)

        updateChips()
        pickView.onTap = {
            val selected = pickView.lines.filter { it.selected }
            showText(if (selected.isNotEmpty()) selected else pickView.lines)
        }
        pickView.onCrop = { rect -> runOcr(bmp, rect) }

        if (!isScreen) {
            // Auto-run on full image for gallery/camera
            runOcr(bmp, pickView.area)
        }
    }

    private fun updateChips() {
        val current = Ocr.mode(this)
        langChips.forEachIndexed { i, chip ->
            chip.background = if (i == current) {
                round(20, SKY, BLUE)
            } else {
                round(20, Color.parseColor("#334155"))
            }
        }
    }

    private fun showText(lines: List<Line>) {
        val text = lines.joinToString("\n") { it.text }
        resultEdit.setText(text)
        emptyHint.visibility = if (text.isBlank()) View.VISIBLE else View.GONE
        if (resultPanel.visibility != View.VISIBLE && text.isNotBlank()) {
            resultPanel.visibility = View.VISIBLE
            resultPanel.translationY = dp(180).toFloat()
            resultPanel.alpha = 0f
            resultPanel.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(320)
                .start()
        }
    }

    private fun runOcr(full: Bitmap, region: Rect) {
        pickView.lines = emptyList()
        pickView.area = region
        pickView.busy = true
        resultEdit.setText("")
        emptyHint.visibility = View.GONE

        thread {
            val part = try {
                Bitmap.createBitmap(full, region.left, region.top, region.width(), region.height())
            } catch (e: Exception) {
                runOnUiThread {
                    pickView.busy = false
                    toast("ناحیه نامعتبر")
                }
                return@thread
            }

            val lines = runCatching { Ocr.read(applicationContext, part) }
                .getOrElse {
                    runOnUiThread {
                        pickView.busy = false
                        toast("خطا در تشخیص: ${it.message ?: "ناشناخته"}")
                    }
                    return@thread
                }

            val qr = Ocr.readQr(part)

            runOnUiThread {
                pickView.busy = false
                lines.forEach { it.box.offset(region.left, region.top) }
                pickView.lines = lines

                var finalText = lines.joinToString("\n") { it.text }
                if (qr != null) {
                    finalText = if (finalText.isBlank()) qr else "$qr\n\n$finalText"
                }
                resultEdit.setText(finalText)
                emptyHint.visibility = if (finalText.isBlank()) View.VISIBLE else View.GONE

                if (finalText.isNotBlank()) {
                    pickView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    if (resultPanel.visibility != View.VISIBLE) {
                        resultPanel.visibility = View.VISIBLE
                        resultPanel.translationY = dp(180).toFloat()
                        resultPanel.alpha = 0f
                        resultPanel.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(320)
                            .start()
                    }
                } else {
                    toast("متنی پیدا نشد")
                }
            }
        }
    }

    private fun showSmartActions() {
        val raw = resultEdit.text.toString()
        if (raw.isBlank()) {
            toast("متنی نیست")
            return
        }

        // Normalize Persian/Arabic digits
        val text = raw.map { c ->
            when (c) {
                in '۰'..'۹' -> '0' + (c - '۰')
                in '٠'..'٩' -> '0' + (c - '٠')
                else -> c
            }
        }.joinToString("")

        val found = mutableListOf<Pair<String, String>>() // display to action

        fun collect(pattern: java.util.regex.Pattern, transform: (String) -> String) {
            val m = pattern.matcher(text)
            while (m.find()) {
                val v = m.group() ?: continue
                found.add(v to transform(v))
            }
        }

        collect(Patterns.EMAIL_ADDRESS) { "mailto:$it" }
        collect(Patterns.WEB_URL) { if (it.startsWith("http")) it else "https://$it" }
        collect(Patterns.PHONE) { "tel:$it" }

        // Also extract pure number sequences that look like phone
        val phoneExtra = Regex("""(?:\+98|0)?9\d{9}""")
        phoneExtra.findAll(text).forEach {
            found.add(it.value to "tel:${it.value}")
        }

        val unique = found.distinctBy { it.first }
            .filter { !it.second.startsWith("tel:") || it.first.count(Char::isDigit) >= 7 }

        if (unique.isEmpty()) {
            toast("شماره، لینک یا ایمیلی پیدا نشد")
            return
        }

        val items = unique.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("موارد پیدا شده")
            .setItems(items) { _, which ->
                val action = unique[which].second
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(action)))
                } catch (_: Exception) {
                    // If can't open, just copy
                    copy(unique[which].first)
                }
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun saveAsTxt() {
        val text = resultEdit.text.toString()
        if (text.isBlank()) {
            toast("متنی نیست")
            return
        }
        try {
            val name = "matn_${System.currentTimeMillis()}.txt"
            val file = File(cacheDir, name)
            FileOutputStream(file).use { it.write(text.toByteArray(Charsets.UTF_8)) }
            val uri = FileProvider.getUriForFile(this, "app.matn.files", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "ذخیره یا اشتراک فایل"))
            toast("فایل آماده شد")
        } catch (e: Exception) {
            toast("خطا در ساخت فایل")
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
