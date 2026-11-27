package cn.paperforge.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * 手动框选纸张四角的视图。只在本地触摸与绘制，不触发任何系统权限。
 */
class CropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var bitmap: Bitmap? = null
    private var quad = FloatArray(8)
    private var dragging = -1

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4CAF50")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFC93C")
        style = Paint.Style.FILL
    }
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun setBitmap(bmp: Bitmap, preserveQuad: Boolean = false) {
        bitmap = bmp
        if (!preserveQuad) resetQuad()
        invalidate()
    }

    fun resetQuad() {
        val bmp = bitmap ?: return
        val inset = 0.08f
        quad = floatArrayOf(
            bmp.width * inset, bmp.height * inset,
            bmp.width * (1 - inset), bmp.height * inset,
            bmp.width * (1 - inset), bmp.height * (1 - inset),
            bmp.width * inset, bmp.height * (1 - inset),
        )
        invalidate()
    }

    fun getQuad(): FloatArray = quad.copyOf()

    /** 用自动检测结果替换四角位置；坐标基于当前位图。 */
    fun setQuad(newQuad: FloatArray) {
        if (newQuad.size != 8) return
        quad = newQuad.copyOf()
        invalidate()
    }

    private fun transform(): Triple<Float, Float, Float>? {
        val bmp = bitmap ?: return null
        val scale = min(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
        val offsetX = (width - bmp.width * scale) / 2f
        val offsetY = (height - bmp.height * scale) / 2f
        return Triple(scale, offsetX, offsetY)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap ?: return
        val (scale, ox, oy) = transform() ?: return

        canvas.drawColor(Color.rgb(16, 17, 20))
        val dst = RectF(ox, oy, ox + bmp.width * scale, oy + bmp.height * scale)
        canvas.drawBitmap(bmp, null, dst, imagePaint)

        val px = FloatArray(4)
        val py = FloatArray(4)
        for (i in 0 until 4) {
            px[i] = ox + quad[i * 2] * scale
            py[i] = oy + quad[i * 2 + 1] * scale
        }
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            canvas.drawLine(px[i], py[i], px[j], py[j], linePaint)
        }
        for (i in 0 until 4) {
            canvas.drawCircle(px[i], py[i], 16f, handlePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val bmp = bitmap ?: return false
        val (scale, ox, oy) = transform() ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = nearestHandle(event.x, event.y, scale, ox, oy)
                if (dragging >= 0) parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging >= 0) {
                    val sx = ((event.x - ox) / scale).coerceIn(0f, bmp.width.toFloat())
                    val sy = ((event.y - oy) / scale).coerceIn(0f, bmp.height.toFloat())
                    quad[dragging * 2] = sx
                    quad[dragging * 2 + 1] = sy
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun nearestHandle(x: Float, y: Float, scale: Float, ox: Float, oy: Float): Int {
        var best = -1
        var bestDistance = 64f * 64f
        for (i in 0 until 4) {
            val hx = ox + quad[i * 2] * scale
            val hy = oy + quad[i * 2 + 1] * scale
            val d = (x - hx) * (x - hx) + (y - hy) * (y - hy)
            if (d < bestDistance) {
                bestDistance = d
                best = i
            }
        }
        return best
    }
}
