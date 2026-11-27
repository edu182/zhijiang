package cn.paperforge.lite

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream

/** 使用系统自带 PdfDocument 生成 PDF，不引入任何第三方 PDF 引擎。 */
object PdfExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842

    fun writePdf(pages: List<File>, output: File) {
        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, file ->
                val bitmap = ImageProcessor.load(file, 2000)
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create()
                val page = document.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val scale = minOf(
                    PAGE_WIDTH.toFloat() / bitmap.width,
                    PAGE_HEIGHT.toFloat() / bitmap.height,
                )
                val left = (PAGE_WIDTH - bitmap.width * scale) / 2f
                val top = (PAGE_HEIGHT - bitmap.height * scale) / 2f
                val matrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(left, top)
                }
                canvas.drawBitmap(bitmap, matrix, null)
                document.finishPage(page)
                bitmap.recycle()
            }
            FileOutputStream(output).use { document.writeTo(it) }
        } finally {
            document.close()
        }
    }
}
