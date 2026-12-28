package app.matn

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

val BLUE = Color.parseColor("#1E88E5")
val SKY = Color.parseColor("#42C6F5")
val DARK = Color.parseColor("#0F172A")
val CARD = Color.parseColor("#1E293B")
val MUTED = Color.parseColor("#64748B")
val SUCCESS = Color.parseColor("#10B981")
val DANGER = Color.parseColor("#EF4444")

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.dpF(v: Float) = v * resources.displayMetrics.density

fun Context.round(r: Int, vararg colors: Int) = GradientDrawable(
    GradientDrawable.Orientation.TL_BR,
    if (colors.size == 1) intArrayOf(colors[0], colors[0]) else colors
).apply {
    cornerRadius = dp(r).toFloat()
}

fun View.press(scale: Float = 0.96f) = setOnTouchListener { v, e ->
    when (e.action) {
        MotionEvent.ACTION_DOWN -> v.animate().scaleX(scale).scaleY(scale).setDuration(100).start()
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
            v.animate().scaleX(1f).scaleY(1f).setDuration(120).setInterpolator(OvershootInterpolator()).start()
    }
    false
}

fun View.fadeIn(delay: Long = 0, duration: Long = 320) {
    alpha = 0f
    translationY = 24f
    animate()
        .alpha(1f)
        .translationY(0f)
        .setStartDelay(delay)
        .setDuration(duration)
        .start()
}
