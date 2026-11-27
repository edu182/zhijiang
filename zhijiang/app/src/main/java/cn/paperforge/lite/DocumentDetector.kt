package cn.paperforge.lite

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 检测结果：四角坐标 + 可选的左右边缘曲线（均为原图坐标）。
 * curveTop / curveBottom 是曲线采样覆盖的原图纵向范围。
 */
data class DetectedDocument(
    val quad: FloatArray,
    val leftCurve: FloatArray?,
    val rightCurve: FloatArray?,
    val curveTop: Float,
    val curveBottom: Float,
)

/**
 * 纯算法自动找纸边：Otsu 阈值 → 行/列边界统计 → 抗离群直线拟合 → 交点求四角。
 * 不使用任何神经网络、模型文件、native 库或网络请求；检测失败时回退到手动框选。
 */
object DocumentDetector {

    private const val DETECT_MAX = 900
    private const val CURVE_SAMPLES = 24

    fun detect(bitmap: Bitmap): DetectedDocument? {
        val scale = min(1f, DETECT_MAX.toFloat() / max(bitmap.width, bitmap.height))
        val w = max(32, (bitmap.width * scale).roundToInt())
        val h = max(32, (bitmap.height * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)

        val gray = IntArray(w * h)
        val histogram = IntArray(256)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = small.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val v = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)
                gray[y * w + x] = v
                histogram[v]++
            }
        }
        small.recycle()

        val threshold = otsu(histogram, w * h)
        var brightCount = 0
        for (v in gray) if (v > threshold) brightCount++
        val paperIsBright = brightCount * 2 >= w * h
        val mask = BooleanArray(w * h) { i ->
            if (paperIsBright) gray[i] > threshold else gray[i] < threshold
        }

        val left = IntArray(h) { -1 }
        val right = IntArray(h) { -1 }
        val minRowPixels = max(8, (w * 0.25f).roundToInt())
        for (y in 0 until h) {
            var lo = -1
            var hi = -1
            var count = 0
            val row = y * w
            for (x in 0 until w) {
                if (mask[row + x]) {
                    if (lo < 0) lo = x
                    hi = x
                    count++
                }
            }
            if (count >= minRowPixels) {
                left[y] = lo
                right[y] = hi
            }
        }

        val top = IntArray(w) { -1 }
        val bottom = IntArray(w) { -1 }
        val minColPixels = max(8, (h * 0.25f).roundToInt())
        for (x in 0 until w) {
            var lo = -1
            var hi = -1
            var count = 0
            for (y in 0 until h) {
                if (mask[y * w + x]) {
                    if (lo < 0) lo = y
                    hi = y
                    count++
                }
            }
            if (count >= minColPixels) {
                top[x] = lo
                bottom[x] = hi
            }
        }

        // 左/右边界：x = a*y + b；上/下边界：y = c*x + d
        val leftLine = fitLine(left, h, w.toFloat()) ?: return null
        val rightLine = fitLine(right, h, w.toFloat()) ?: return null
        val topLine = fitLine(top, w, h.toFloat()) ?: return null
        val bottomLine = fitLine(bottom, w, h.toFloat()) ?: return null

        val tl = intersect(leftLine, topLine) ?: return null
        val tr = intersect(rightLine, topLine) ?: return null
        val br = intersect(rightLine, bottomLine) ?: return null
        val bl = intersect(leftLine, bottomLine) ?: return null

        val quad = floatArrayOf(
            tl.first / scale, tl.second / scale,
            tr.first / scale, tr.second / scale,
            br.first / scale, br.second / scale,
            bl.first / scale, bl.second / scale,
        )
        if (!isValid(quad, bitmap.width, bitmap.height)) return null

        val curves = buildCurves(left, right, h, w, leftLine, rightLine)
        val scaledLeft = curves.first?.let { values -> FloatArray(values.size) { values[it] / scale } }
        val scaledRight = curves.second?.let { values -> FloatArray(values.size) { values[it] / scale } }

        return DetectedDocument(
            quad = quad,
            leftCurve = scaledLeft,
            rightCurve = scaledRight,
            curveTop = 0f,
            curveBottom = bitmap.height.toFloat(),
        )
    }

    private fun otsu(histogram: IntArray, total: Int): Int {
        var sum = 0
        for (i in 0 until 256) sum += i * histogram[i]
        var sumBackground = 0
        var weightBackground = 0
        var bestVariance = 0f
        var best = 127
        for (t in 0 until 256) {
            weightBackground += histogram[t]
            if (weightBackground == 0) continue
            val weightForeground = total - weightBackground
            if (weightForeground == 0) break
            sumBackground += t * histogram[t]
            val meanBackground = sumBackground.toFloat() / weightBackground
            val meanForeground = (sum - sumBackground).toFloat() / weightForeground
            val delta = meanBackground - meanForeground
            val variance = weightBackground.toFloat() * weightForeground * delta * delta
            if (variance > bestVariance) {
                bestVariance = variance
                best = t
            }
        }
        return best
    }

    /** values 中下标为自变量（y 或 x），值为因变量（x 或 y）；-1 表示无效行/列。 */
    private fun fitLine(values: IntArray, length: Int, maxCoordinate: Float): Pair<Float, Float>? {
        val points = ArrayList<Pair<Float, Float>>()
        for (i in 0 until length) {
            if (values[i] >= 0) points.add(i.toFloat() to values[i].toFloat())
        }
        if (points.size < 8) return null
        if (points.last().first - points.first().first < length * 0.5f) return null

        var line = leastSquares(points)
        val tolerance = maxCoordinate * 0.05f
        val inliers = points.filter { abs(it.second - (line.first * it.first + line.second)) <= tolerance }
        if (inliers.size >= 8) line = leastSquares(inliers)
        return line
    }

    private fun leastSquares(points: List<Pair<Float, Float>>): Pair<Float, Float> {
        var sx = 0f
        var sy = 0f
        var sxx = 0f
        var sxy = 0f
        for (p in points) {
            sx += p.first
            sy += p.second
            sxx += p.first * p.first
            sxy += p.first * p.second
        }
        val n = points.size.toFloat()
        val denominator = n * sxx - sx * sx
        if (abs(denominator) < 1e-6f) return 0f to (sy / n)
        val slope = (n * sxy - sx * sy) / denominator
        return slope to (sy - slope * sx) / n
    }

    /** lineX: x = a*y + b；lineY: y = c*x + d。 */
    private fun intersect(lineX: Pair<Float, Float>, lineY: Pair<Float, Float>): Pair<Float, Float>? {
        val a = lineX.first
        val b = lineX.second
        val c = lineY.first
        val d = lineY.second
        val denominator = 1f - a * c
        if (abs(denominator) < 1e-5f) return null
        val x = (a * d + b) / denominator
        return x to (c * x + d)
    }

    private fun isValid(quad: FloatArray, width: Int, height: Int): Boolean {
        var area = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            area += quad[i * 2] * quad[j * 2 + 1] - quad[j * 2] * quad[i * 2 + 1]
        }
        if (abs(area) / 2f < width * height * 0.12f) return false
        for (i in 0 until 4) {
            val x = quad[i * 2]
            val y = quad[i * 2 + 1]
            if (x < -width * 0.25f || x > width * 1.25f) return false
            if (y < -height * 0.25f || y > height * 1.25f) return false
        }
        var sign = 0
        for (i in 0 until 4) {
            val a = i * 2
            val b = ((i + 1) % 4) * 2
            val c = ((i + 2) % 4) * 2
            val cross = (quad[b] - quad[a]) * (quad[c + 1] - quad[b + 1]) -
                (quad[b + 1] - quad[a + 1]) * (quad[c] - quad[b])
            val current = if (cross > 0) 1 else -1
            if (sign == 0) sign = current else if (current != sign) return false
        }
        return true
    }

    /** 边缘明显偏离拟合直线时才返回曲线，否则返回 null（表示可以用直线展平）。 */
    private fun buildCurves(
        left: IntArray,
        right: IntArray,
        h: Int,
        w: Int,
        leftLine: Pair<Float, Float>,
        rightLine: Pair<Float, Float>,
    ): Pair<FloatArray?, FloatArray?> {
        val validRows = left.indices.filter { left[it] >= 0 && right[it] >= 0 }
        if (validRows.size * 2 < h) return null to null
        val firstY = validRows.first().toFloat()
        val lastY = validRows.last().toFloat()

        fun sample(values: IntArray, line: Pair<Float, Float>): FloatArray? {
            val result = FloatArray(CURVE_SAMPLES)
            var maxDeviation = 0f
            for (i in 0 until CURVE_SAMPLES) {
                val y = firstY + (lastY - firstY) * i / (CURVE_SAMPLES - 1)
                val row = y.roundToInt().coerceIn(0, h - 1)
                val value = values[row].toFloat()
                result[i] = value
                maxDeviation = max(maxDeviation, abs(value - (line.first * y + line.second)))
            }
            return if (maxDeviation < w * 0.02f) null else result
        }

        return sample(left, leftLine) to sample(right, rightLine)
    }
}
