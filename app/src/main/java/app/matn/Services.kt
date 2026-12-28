package app.matn

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.TileService
import android.view.Display
import android.view.accessibility.AccessibilityEvent

class CaptureService : AccessibilityService() {

    companion object {
        var instance: CaptureService? = null
        var shot: Bitmap? = null
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun capture() {
        // Dismiss notification shade first so it doesn't appear in the screenshot
        performGlobalAction(
            if (android.os.Build.VERSION.SDK_INT >= 31)
                GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE
            else
                GLOBAL_ACTION_BACK
        )

        Handler(Looper.getMainLooper()).postDelayed({
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        try {
                            val hardware = Bitmap.wrapHardwareBuffer(
                                result.hardwareBuffer,
                                result.colorSpace
                            ) ?: return
                            shot = hardware.copy(Bitmap.Config.ARGB_8888, false)
                            hardware.recycle()
                            result.hardwareBuffer.close()

                            startActivity(
                                Intent(this@CaptureService, ScanActivity::class.java)
                                    .putExtra("screen", true)
                                    .addFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    )
                            )
                        } catch (e: Exception) {
                            toast("خطا در پردازش تصویر صفحه")
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        toast("گرفتن تصویر صفحه ممکن نشد")
                    }
                }
            )
        }, 480)
    }
}

class CopyTile : TileService() {
    override fun onClick() {
        val service = CaptureService.instance
        if (service != null) {
            service.capture()
        } else {
            toast("اول سرویس «متن‌گیر» را در تنظیمات دسترسی‌پذیری روشن کنید")
        }
    }
}
