package app.matn

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class Line(val text: String, val box: Rect, var selected: Boolean = false)

class PickView(context: Context, val bmp: Bitmap) : View(context) {

    private var shownAt = 0L
    var lines: List<Line> = emptyList()
        set(value) {
            field = value
            shownAt = System.currentTimeMillis()
            invalidate()
        }

    var busy = false
        set(value) {
            field = value
            invalidate()
        }

    var area = Rect(0, 0, bmp.width, bmp.height)
    var onTap: () -> Unit = {}
    var onCrop: (Rect) -> Unit = {}

    private val matrix = Matrix()
    private val inverse = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var downX = 0f
    private var downY = 0f
    private var dragRect: RectF? = null

    override fun onDraw(canvas: Canvas) {
        // Fit image
        matrix.setRectToRect(
            RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()),
            RectF(0f, 0f, width.toFloat(), height.toFloat()),
            Matrix.ScaleToFit.CENTER
        )
        matrix.invert(inverse)
        canvas.drawBitmap(bmp, matrix, null)

        val d = resources.displayMetrics.density
        val age = System.currentTimeMillis() - shownAt

        // Draw detected lines with nice animation
        lines.forEachIndexed { i, line ->
            val progress = ((age - i * 28L) / 220f).coerceIn(0f, 1f)
            val r = RectF(line.box)
            matrix.mapRect(r)
            r.inset(-4 * d * (1.6f - progress), -3 * d * (1.6f - progress))

            // Fill
            paint.style = Paint.Style.FILL
            paint.color = if (line.selected) BLUE else Color.parseColor("#1E88E5")
            paint.alpha = ((if (line.selected) 160 else 55) * progress).toInt()
            canvas.drawRoundRect(r, 8 * d, 8 * d, paint)

            // Stroke
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f * d
            paint.color = SKY
            paint.alpha = (230 * progress).toInt()
            canvas.drawRoundRect(r, 8 * d, 8 * d, paint)
        }

        if (age < 220 + lines.size * 28) postInvalidateOnAnimation()

        // Drag selection rectangle
        dragRect?.let {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f * d
            paint.color = SKY
            paint.alpha = 230
            canvas.drawRoundRect(it, 10 * d, 10 * d, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#4220C6F5")
            canvas.drawRoundRect(it, 10 * d, 10 * d, paint)
        }

        if (busy) {
            drawScanEffect(canvas, d)
            postInvalidateOnAnimation()
        }
    }

    private fun drawScanEffect(canvas: Canvas, d: Float) {
        val r = RectF(area)
        matrix.mapRect(r)

        // Dim overlay
        paint.style = Paint.Style.FILL
        paint.color = 0x99000820.toInt()
        canvas.drawRect(r, paint)

        val t = (System.currentTimeMillis() % 1600) / 1600f
        val reach = hypot(r.width(), r.height()) / 2f

        // Glowing dots wave
        var y = r.top + 14 * d
        while (y < r.bottom) {
            var x = r.left + 14 * d
            while (x < r.right) {
                val dist = abs(hypot(x - r.centerX(), y - r.centerY()) - t * reach)
                val near = (1f - dist / (45 * d)).coerceAtLeast(0f)
                paint.color = SKY
                paint.alpha = (20 + 220 * near).toInt()
                canvas.drawCircle(x, y, (1.2f + 2.8f * near) * d, paint)
                x += 24 * d
            }
            y += 24 * d
        }

        // Breathing corner brackets
        val breath = (5 + 6 * sin(t * 2 * PI).toFloat()) * d
        r.inset(breath, breath)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4.5f * d
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.WHITE
        paint.alpha = 240

        val len = min(32 * d, min(r.width(), r.height()) / 3.2f)
        for ((x, sx) in listOf(r.left to 1f, r.right to -1f)) {
            for ((yy, sy) in listOf(r.top to 1f, r.bottom to -1f)) {
                canvas.drawLine(x, yy, x + len * sx, yy, paint)
                canvas.drawLine(x, yy, x, yy + len * sy, paint)
            }
        }
        paint.strokeCap = Paint.Cap.BUTT
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (busy) return true

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(event.x - downX, event.y - downY) > 28) {
                    dragRect = RectF(
                        min(downX, event.x),
                        min(downY, event.y),
                        max(downX, event.x),
                        max(downY, event.y)
                    )
                }
            }
            MotionEvent.ACTION_UP -> {
                val drag = dragRect
                dragRect = null
                if (drag != null) {
                    inverse.mapRect(drag)
                    val r = Rect()
                    drag.roundOut(r)
                    if (r.intersect(0, 0, bmp.width, bmp.height) &&
                        r.width() > 24 && r.height() > 24
                    ) {
                        onCrop(r)
                    }
                } else {
                    // Tap on a line
                    val pt = floatArrayOf(event.x, event.y)
                    inverse.mapPoints(pt)
                    val hit = lines.firstOrNull {
                        it.box.contains(pt[0].toInt(), pt[1].toInt())
                    }
                    if (hit != null) {
                        hit.selected = !hit.selected
                        onTap()
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> dragRect = null
        }
        invalidate()
        return true
    }
}
