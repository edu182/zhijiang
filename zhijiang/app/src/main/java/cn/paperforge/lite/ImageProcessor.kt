package cn.paperforge.lite

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 纯本地图像处理：解码、旋转、灰度、对比度、透视展平、JPEG 编码。
 * 不依赖任何云端模型、OCR 引擎或第三方 Native 库。
 */
object ImageProcessor {

    fun load(file: File, maxSide: Int = 2200): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight, 1)
        var sample = 1
        while (longest / sample > maxSide) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
            ?: throw IllegalArgumentException("无法解码图片：${file.name}")
    }

    fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    fun toGrayscale(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val y = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)
            pixels[i] = (0xFF000000.toInt()) or (y shl 16) or (y shl 8) or y
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    fun autoContrast(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val count = w * h
        val pixels = IntArray(count)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val histogram = IntArray(256)
        for (c in pixels) {
            val y = luminance(c)
            histogram[y]++
        }

        val threshold = max(1, count / 100)
        var acc = 0
        var low = 0
        for (i in 0 until 256) {
            acc += histogram[i]
            if (acc >= threshold) {
                low = i
                break
            }
        }
        acc = 0
        var high = 255
        for (i in 255 downTo 0) {
            acc += histogram[i]
            if (acc >= threshold) {
                high = i
                break
            }
        }
        if (high - low < 20) return src.copy(Bitmap.Config.ARGB_8888, false)

        val span = (high - low).toFloat()
        val out = IntArray(count)
        for (i in 0 until count) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val y = luminance(c)
            val newY = ((y - low) * 255f / span).roundToInt().coerceIn(0, 255)
            val factor = if (y == 0) 1f else newY.toFloat() / y
            val nr = (r * factor).roundToInt().coerceIn(0, 255)
            val ng = (g * factor).roundToInt().coerceIn(0, 255)
            val nb = (b * factor).roundToInt().coerceIn(0, 255)
            out[i] = (0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return result
    }

    /** quad 顺序：左上、右上、右下、左下，坐标基于 src 位图。 */
    fun warp(src: Bitmap, quad: FloatArray, outW: Int, outH: Int): Bitmap =
        warpWithCurves(src, quad, outW, outH, null)

    /** 在透视展平基础上，按检测到的左右边缘曲线做轻度弯曲校正（纯几何，无模型）。 */
    fun warpCurved(
        src: Bitmap,
        quad: FloatArray,
        doc: DetectedDocument,
        outW: Int,
        outH: Int,
    ): Bitmap = warpWithCurves(src, quad, outW, outH, doc)

    private fun warpWithCurves(
        src: Bitmap,
        quad: FloatArray,
        outW: Int,
        outH: Int,
        doc: DetectedDocument?,
    ): Bitmap {
        if (quadArea(quad) < 400f) return src.copy(Bitmap.Config.ARGB_8888, false)

        val dst = floatArrayOf(
            0f, 0f,
            (outW - 1).toFloat(), 0f,
            (outW - 1).toFloat(), (outH - 1).toFloat(),
            0f, (outH - 1).toFloat(),
        )
        val t = solveHomography(dst, quad)
        val hA = t[0]
        val hB = t[1]
        val hC = t[2]
        val hD = t[3]
        val hE = t[4]
        val hF = t[5]
        val hG = t[6]
        val hH = t[7]

        val sw = src.width
        val sh = src.height
        val srcPixels = IntArray(sw * sh)
        src.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val outPixels = IntArray(outW * outH)

        for (y in 0 until outH) {
            val v = y.toFloat()
            val row = y * outW
            for (x in 0 until outW) {
                val u = x.toFloat()
                val denominator = hG * u + hH * v + 1f
                if (abs(denominator) < 1e-6f) {
                    outPixels[row + x] = Color.WHITE
                    continue
                }
                val baseX = (hA * u + hB * v + hC) / denominator
                val sy = (hD * u + hE * v + hF) / denominator
                var sx = baseX

                val leftCurve = doc?.leftCurve
                val rightCurve = doc?.rightCurve
                if (leftCurve != null && rightCurve != null && leftCurve.size >= 2) {
                    val span = doc!!.curveBottom - doc.curveTop
                    if (span > 1f && rightCurve.size == leftCurve.size) {
                        val t = ((sy - doc.curveTop) / span).coerceIn(0f, 1f)
                        val position = t * (leftCurve.size - 1)
                        val i0 = position.toInt()
                        val i1 = min(leftCurve.size - 1, i0 + 1)
                        val fraction = position - i0
                        val leftX = leftCurve[i0] + (leftCurve[i1] - leftCurve[i0]) * fraction
                        val rightX = rightCurve[i0] + (rightCurve[i1] - rightCurve[i0]) * fraction
                        val straightLeft = xOnEdge(quad[0], quad[1], quad[6], quad[7], sy)
                        val straightRight = xOnEdge(quad[2], quad[3], quad[4], quad[5], sy)
                        val ratio = x.toFloat() / max(1, outW - 1).toFloat()
                        sx = baseX + (leftX - straightLeft) * (1f - ratio) +
                            (rightX - straightRight) * ratio
                    }
                }
                if (sx < 0f || sy < 0f || sx >= sw - 1 || sy >= sh - 1) {
                    outPixels[row + x] = Color.WHITE
                    continue
                }

                val x0 = sx.toInt()
                val y0 = sy.toInt()
                val dx = sx - x0
                val dy = sy - y0
                val i00 = y0 * sw + x0
                val i10 = i00 + 1
                val i01 = i00 + sw
                val i11 = i01 + 1

                val r = bilinear(
                    red(srcPixels[i00]), red(srcPixels[i10]),
                    red(srcPixels[i01]), red(srcPixels[i11]), dx, dy,
                )
                val g = bilinear(
                    green(srcPixels[i00]), green(srcPixels[i10]),
                    green(srcPixels[i01]), green(srcPixels[i11]), dx, dy,
                )
                val b = bilinear(
                    blue(srcPixels[i00]), blue(srcPixels[i10]),
                    blue(srcPixels[i01]), blue(srcPixels[i11]), dx, dy,
                )
                outPixels[row + x] = (0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        out.setPixels(outPixels, 0, outW, 0, 0, outW, outH)
        return out
    }

    fun suggestedSize(quad: FloatArray, maxSide: Int = 2000): Pair<Int, Int> {
        val top = distance(quad[0], quad[1], quad[2], quad[3])
        val bottom = distance(quad[6], quad[7], quad[4], quad[5])
        val left = distance(quad[0], quad[1], quad[6], quad[7])
        val right = distance(quad[2], quad[3], quad[4], quad[5])
        val w = max(1.0, (top + bottom) / 2.0)
        val h = max(1.0, (left + right) / 2.0)
        val scale = min(maxSide / w, maxSide / h)
        return Pair(
            (w * scale).roundToInt().coerceAtLeast(400),
            (h * scale).roundToInt().coerceAtLeast(400),
        )
    }

    fun saveJpeg(bitmap: Bitmap, file: File) {
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    private fun luminance(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)
    }

    private fun red(c: Int) = (c shr 16) and 0xFF
    private fun green(c: Int) = (c shr 8) and 0xFF
    private fun blue(c: Int) = c and 0xFF

    private fun bilinear(a: Int, b: Int, c: Int, d: Int, dx: Float, dy: Float): Int {
        val top = a + (b - a) * dx
        val bottom = c + (d - c) * dx
        return (top + (bottom - top) * dy).roundToInt().coerceIn(0, 255)
    }

    private fun xOnEdge(x1: Float, y1: Float, x2: Float, y2: Float, y: Float): Float {
        val dy = y2 - y1
        if (abs(dy) < 1e-4f) return x1
        return x1 + (x2 - x1) * ((y - y1) / dy)
    }

    private fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Double {
        val dx = (x2 - x1).toDouble()
        val dy = (y2 - y1).toDouble()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    private fun quadArea(q: FloatArray): Float {
        var area = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            area += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]
        }
        return abs(area) / 2f
    }

    /** 求解 8 参数单应性矩阵，把目标矩形坐标映射回源四边形坐标。 */
    private fun solveHomography(dst: FloatArray, src: FloatArray): FloatArray {
        val matrix = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val u = dst[i * 2].toDouble()
            val v = dst[i * 2 + 1].toDouble()
            val x = src[i * 2].toDouble()
            val y = src[i * 2 + 1].toDouble()
            matrix[2 * i][0] = u
            matrix[2 * i][1] = v
            matrix[2 * i][2] = 1.0
            matrix[2 * i][6] = -u * x
            matrix[2 * i][7] = -v * x
            matrix[2 * i][8] = x
            matrix[2 * i + 1][3] = u
            matrix[2 * i + 1][4] = v
            matrix[2 * i + 1][5] = 1.0
            matrix[2 * i + 1][6] = -u * y
            matrix[2 * i + 1][7] = -v * y
            matrix[2 * i + 1][8] = y
        }

        for (col in 0 until 8) {
            var pivot = col
            for (row in col + 1 until 8) {
                if (abs(matrix[row][col]) > abs(matrix[pivot][col])) pivot = row
            }
            if (abs(matrix[pivot][col]) < 1e-12) continue
            if (pivot != col) {
                val temp = matrix[col]
                matrix[col] = matrix[pivot]
                matrix[pivot] = temp
            }
            val divisor = matrix[col][col]
            for (k in col..8) matrix[col][k] /= divisor
            for (row in 0 until 8) {
                if (row == col) continue
                val factor = matrix[row][col]
                if (factor == 0.0) continue
                for (k in col..8) matrix[row][k] -= factor * matrix[col][k]
            }
        }
        return FloatArray(8) { matrix[it][8].toFloat() }
    }
}
