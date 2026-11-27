package cn.paperforge.lite

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/**
 * 系统分享：应用 -> 系统面板的单向发送。
 *
 * 安全边界：
 * - 仅在用户主动点击「分享」后执行，不接收任何外部 intent。
 * - 被分享的文件是当前文档的临时副本，写在 cacheDir/share 白名单目录。
 * - 通过 FileProvider 授予一次性读权限，目标应用读完即失效；不授予写权限。
 * - 应用私有文档目录、索引、其他页面均不对外暴露。
 * - 不申请任何新权限，不访问网络。
 */
object ShareHelper {

    private fun shareDir(context: Context): File =
        File(context.cacheDir, "share").apply { mkdirs() }

    private fun safeName(name: String): String =
        name.replace(Regex("[^\\w\\-一-龥]"), "_").ifEmpty { "document" }

    private fun authority(context: Context): String = "${context.packageName}.fileprovider"

    private fun uriFor(context: Context, file: File) =
        FileProvider.getUriForFile(context, authority(context), file)

    /** 弹出分享方式选择：PDF 或图片。 */
    fun choose(context: Context, doc: ScanDocument) {
        val pages = doc.pagePaths.map(::File).filter { it.exists() }
        if (pages.isEmpty()) {
            Toast.makeText(context, R.string.share_no_pages, Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(context)
            .setTitle(R.string.share_title)
            .setItems(arrayOf(context.getString(R.string.share_pdf), context.getString(R.string.share_images))) { _, which ->
                if (which == 0) sharePdf(context, doc, pages) else shareImages(context, doc, pages)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onMain(action: () -> Unit) {
        Handler(Looper.getMainLooper()).post(action)
    }

    private fun sharePdf(context: Context, doc: ScanDocument, pages: List<File>) {
        Thread {
            try {
                val pdf = File(shareDir(context), "${safeName(doc.name)}.pdf")
                PdfExporter.writePdf(pages, pdf)
                onMain { context.startActivity(pdfIntent(context, pdf)) }
            } catch (e: Exception) {
                notifyFailure(context, e)
            }
        }.start()
    }

    private fun pdfIntent(context: Context, file: File): Intent {
        val uri = uriFor(context, file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.let { Intent.createChooser(it, context.getString(R.string.share_title)) }
    }

    private fun shareImages(context: Context, doc: ScanDocument, pages: List<File>) {
        Thread {
            try {
                val dir = shareDir(context)
                val copies = pages.mapIndexed { index, source ->
                    val target = File(dir, "${safeName(doc.name)}_${index + 1}.jpg")
                    source.copyTo(target, overwrite = true)
                    uriFor(context, target)
                }
                val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "image/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(copies))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                onMain { context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_title))) }
            } catch (e: Exception) {
                notifyFailure(context, e)
            }
        }.start()
    }

    private fun notifyFailure(context: Context, e: Exception) {
        onMain {
            Toast.makeText(
                context,
                context.getString(R.string.share_failed, e.message ?: "未知错误"),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
