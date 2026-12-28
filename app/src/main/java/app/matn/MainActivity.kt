package app.matn

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.FileProvider
import java.io.File
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {

    private val photoUri by lazy {
        FileProvider.getUriForFile(this, "app.matn.files", File(cacheDir, "capture.jpg"))
    }

    private val cameraLauncher = registerForActivityResult(TakePicture()) { success ->
        if (success) openScan(photoUri)
    }

    private val galleryLauncher = registerForActivityResult(PickVisualMedia()) { uri ->
        uri?.let { openScan(it) }
    }

    private fun openScan(uri: Uri) {
        startActivity(
            Intent(this, ScanActivity::class.java)
                .setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()

        // Warm up OCR in background
        thread { runCatching { Ocr.warm(applicationContext) } }

        val root = column(24)
        root.setBackgroundColor(Color.parseColor("#020617"))

        // Header
        val header = TextView(this).apply {
            text = "متن‌گیر"
            textSize = 36f
            setTextColor(SKY)
            setPadding(0, dp(12), 0, dp(4))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        root.addView(header)

        val subtitle = TextView(this).apply {
            text = "استخراج متن از عکس و صفحه • نسخه Pro"
            textSize = 13.5f
            setTextColor(MUTED)
            setPadding(0, 0, 0, dp(20))
        }
        root.addView(subtitle)

        // Action cards
        fun addCard(
            icon: String,
            title: String,
            subtitle: String,
            startColor: Int,
            endColor: Int,
            delay: Long = 0,
            onClick: () -> Unit
        ) {
            val card = TextView(this).apply {
                text = "$icon   $title\n$subtitle"
                textSize = 17f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(22), dp(20), dp(22), dp(20))
                background = round(22, startColor, endColor)
                elevation = dp(6).toFloat()
                setOnClickListener { onClick() }
                press()
                alpha = 0f
                translationY = 28f
            }
            root.addView(
                card,
                LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, dp(8), 0, dp(8))
                }
            )
            card.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(380)
                .start()
        }

        addCard("📷", "دوربین", "از نوشته عکس بگیرید", Color.parseColor("#0EA5E9"), BLUE, 40) {
            cameraLauncher.launch(photoUri)
        }
        addCard("🖼", "گالری", "متن یک عکس را استخراج کنید", Color.parseColor("#8B5CF6"), Color.parseColor("#6D28D9"), 100) {
            galleryLauncher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        addCard("📝", "یادداشت‌ها", "متن‌هایی که ذخیره کرده‌اید", Color.parseColor("#14B8A6"), Color.parseColor("#0F766E"), 160) {
            showList("notes")
        }
        addCard("🕘", "تاریخچه", "متن‌های اخیراً کپی‌شده", Color.parseColor("#64748B"), Color.parseColor("#334155"), 220) {
            showList("history")
        }

        // Accessibility section
        val divider = TextView(this).apply {
            setBackgroundColor(Color.parseColor("#1E293B"))
        }
        root.addView(divider, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(20)
            bottomMargin = dp(16)
        })

        val accTitle = TextView(this).apply {
            text = "کپی از صفحه"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(6))
        }
        root.addView(accTitle)

        val accDesc = TextView(this).apply {
            text = "سرویس «متن‌گیر» را در تنظیمات دسترسی‌پذیری روشن کنید، سپس دکمه «کپی متن» را به پنل تنظیمات سریع اضافه کنید."
            textSize = 13f
            setTextColor(MUTED)
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(accDesc)

        root.button("⚙  فعال‌سازی سرویس دسترسی‌پذیری", Color.parseColor("#1E293B")) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // Footer
        val footer = TextView(this).apply {
            text = "نسخه ۳.۰ Pro  •  ساخته‌شده با ❤️"
            textSize = 12f
            setTextColor(Color.parseColor("#475569"))
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, dp(12))
        }
        root.addView(footer)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#020617"))
            addView(root)
        })
    }

    private fun showList(key: String) {
        val items = Store.list(this, key)
        val isNotes = key == "notes"

        if (items.isEmpty()) {
            toast(if (isNotes) "یادداشتی وجود ندارد" else "تاریخچه‌ای وجود ندارد")
            return
        }

        val labels = items.map { item ->
            val title = item.title.ifBlank { item.body.take(50).replace("\n", " ") }
            if (title.length > 55) title.take(52) + "…" else title
        }.toTypedArray()

        val builder = AlertDialog.Builder(this)
            .setTitle(if (isNotes) "یادداشت‌ها" else "تاریخچه")
            .setItems(labels) { _, index ->
                if (isNotes) editNote(index)
                else {
                    copy(items[index].body)
                }
            }
            .setNegativeButton("بستن", null)

        if (isNotes) {
            builder.setPositiveButton("یادداشت جدید") { _, _ -> editNote(-1) }
        } else {
            builder.setNeutralButton("پاک کردن همه") { _, _ ->
                AlertDialog.Builder(this)
                    .setMessage("همه تاریخچه پاک شود؟")
                    .setPositiveButton("بله") { _, _ ->
                        Store.clear(this, "history")
                        toast("تاریخچه پاک شد")
                    }
                    .setNegativeButton("خیر", null)
                    .show()
            }
        }
        builder.show()
    }

    private fun editNote(index: Int) {
        val list = Store.list(this, "notes")
        val titleInput = EditText(this).apply {
            hint = "عنوان"
            setText(if (index >= 0) list[index].title else "")
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val bodyInput = EditText(this).apply {
            hint = "متن یادداشت"
            minLines = 6
            setText(if (index >= 0) list[index].body else "")
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val container = column(8).apply {
            addView(titleInput)
            addView(bodyInput)
            button("📋 کپی متن") { copy(bodyInput.text.toString()) }
        }

        val dialog = AlertDialog.Builder(this)
            .setView(ScrollView(this).apply { addView(container) })
            .setCancelable(true)
            .setPositiveButton("ذخیره") { _, _ ->
                val item = Item(
                    titleInput.text.toString().trim(),
                    bodyInput.text.toString().trim()
                )
                if (item.body.isBlank()) {
                    toast("متن خالی است")
                    return@setPositiveButton
                }
                if (index >= 0) list[index] = item
                else list.add(0, item)
                Store.save(this, "notes", list)
                toast("ذخیره شد")
            }
            .setNegativeButton("انصراف", null)

        if (index >= 0) {
            dialog.setNeutralButton("حذف") { _, _ ->
                list.removeAt(index)
                Store.save(this, "notes", list)
                toast("حذف شد")
            }
        }
        dialog.show()
    }
}
