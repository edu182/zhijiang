package cn.paperforge.lite

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.github.hzkitty.RapidOCR
import java.io.File

/**
 * OCR 入口。仅在 -PwithOcr=true 时编译进来。
 * 识别全程在本机进行：模型随 APK 打包，不联网、不上传图片。
 */
object OcrFeature {
    fun bindButton(activity: AppCompatActivity) {
        val button = activity.findViewById<Button>(R.id.btnOcr) ?: return
        button.setOnClickListener { start(activity) }
    }

    private fun start(activity: AppCompatActivity) {
        val docId = activity.intent.getStringExtra("doc_id").orEmpty()
        val doc = DocumentStore(activity).find(docId)
        val paths = doc?.pagePaths?.filter { File(it).exists() }.orEmpty()
        if (paths.isEmpty()) {
            Toast.makeText(activity, "文档没有可识别的页面", Toast.LENGTH_SHORT).show()
            return
        }

        val resultView = TextView(activity).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setPadding(24, 16, 24, 16)
            text = "正在识别，请稍候…"
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("文字识别（本地）")
            .setView(resultView)
            .setPositiveButton("复制全文", null)
            .setNegativeButton("关闭", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text = resultView.text.toString()
                if (text.isNotBlank() && text != "正在识别，请稍候…") {
                    val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("净扫 OCR", text))
                    Toast.makeText(activity, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
                }
            }
        }
        dialog.show()

        Thread {
            val sb = StringBuilder()
            try {
                val engine = RapidOCR.create(activity)
                paths.forEachIndexed { index, path ->
                    val bitmap = ImageProcessor.load(File(path), 2000)
                    val result = engine.run(bitmap)
                    sb.append("—— 第 ${index + 1} 页 ——\n")
                    sb.append(result.strRes.orEmpty()).append("\n\n")
                }
                if (sb.isBlank()) sb.append("未识别到文字")
            } catch (e: Exception) {
                sb.append("识别失败：").append(e.message ?: "未知错误")
            }
            Handler(Looper.getMainLooper()).post { resultView.text = sb.toString() }
        }.start()
    }
}
