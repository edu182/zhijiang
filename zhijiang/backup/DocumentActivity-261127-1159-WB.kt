package cn.paperforge.lite

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.File

/** 单文档页面预览、追加页与本地导出。 */
class DocumentActivity : AppCompatActivity() {

    private val store by lazy { DocumentStore(this) }
    private var doc: ScanDocument? = null
    private lateinit var pagesContainer: LinearLayout

    private val requestFilePermission = FilePermissionRequester(this) { openImportPicker() }

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val path = result.data?.getStringExtra(CameraActivity.EXTRA_RAW_PATH)
        if (result.resultCode == RESULT_OK && !path.isNullOrBlank()) launchEdit(listOf(path))
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        val paths = uris.mapIndexedNotNull { index, uri -> MediaExport.copyUriToCache(this, uri, index) }
        if (paths.isEmpty()) Toast.makeText(this, "无法读取所选图片", Toast.LENGTH_SHORT).show()
        else launchEdit(paths)
    }

    private val editLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val paths = result.data?.getStringArrayListExtra(EditActivity.EXTRA_PROCESSED)
            if (!paths.isNullOrEmpty()) addPages(paths)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_document)
        pagesContainer = findViewById(R.id.pagesContainer)

        doc = store.find(intent.getStringExtra("doc_id") ?: "")
        if (doc == null) {
            Toast.makeText(this, "文档不存在或已删除", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        title = doc!!.name
        refreshPages()

        findViewById<Button>(R.id.btnAddCapture).setOnClickListener {
            captureLauncher.launch(Intent(this, CameraActivity::class.java))
        }
        findViewById<Button>(R.id.btnAddImport).setOnClickListener {
            requestFilePermission.request()
        }
        findViewById<Button>(R.id.btnExportPdf).setOnClickListener { exportPdf() }
        findViewById<Button>(R.id.btnExportImages).setOnClickListener { exportImages() }
        findViewById<Button>(R.id.btnDelete).setOnClickListener { confirmDelete() }
        OcrFeature.bindButton(this)
    }

    private fun openImportPicker() {
        importLauncher.launch(arrayOf("image/*"))
    }

    private fun launchEdit(paths: List<String>) {
        val intent = Intent(this, EditActivity::class.java)
            .putExtra(EditActivity.EXTRA_RAW_PATHS, paths.toTypedArray())
        editLauncher.launch(intent)
    }

    private fun addPages(paths: List<String>) {
        val current = doc ?: return
        paths.forEach { path ->
            val target = store.newPageFile(current.id)
            File(path).copyTo(target, overwrite = true)
            current.pagePaths.add(target.absolutePath)
        }
        store.save(current)
        refreshPages()
        Toast.makeText(this, "已添加 ${paths.size} 页", Toast.LENGTH_SHORT).show()
    }

    private fun refreshPages() {
        pagesContainer.removeAllViews()
        val current = doc ?: return
        current.pagePaths.forEachIndexed { index, path ->
            val label = TextView(this).apply {
                text = "第 ${index + 1} 页"
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@DocumentActivity, R.color.text_primary))
            }
            pagesContainer.addView(label)

            val image = ImageView(this).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = 8
                    bottomMargin = 16
                }
            }
            try {
                image.setImageBitmap(ImageProcessor.load(File(path), 1400))
            } catch (_: Exception) {
                image.setImageBitmap(null)
            }
            pagesContainer.addView(image)
        }
    }

    private fun exportPdf() {
        val current = doc ?: return
        val pages = current.pagePaths.map(::File).filter { it.exists() }
        if (pages.isEmpty()) {
            Toast.makeText(this, "文档没有可导出的页面", Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            try {
                val pdf = File(cacheDir, "export_${System.currentTimeMillis()}.pdf")
                PdfExporter.writePdf(pages, pdf)
                val saved = MediaExport.saveToDownloads(
                    this,
                    "${current.name}.pdf",
                    "application/pdf",
                    pdf.readBytes(),
                )
                runOnUiThread {
                    if (saved != null) {
                        Toast.makeText(this, getString(R.string.saved_to, saved), Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(
                            this,
                            getString(R.string.export_failed, "写入下载目录失败"),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        getString(R.string.export_failed, e.message ?: "未知错误"),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    private fun exportImages() {
        val current = doc ?: return
        val pages = current.pagePaths.map(::File).filter { it.exists() }
        if (pages.isEmpty()) {
            Toast.makeText(this, "文档没有可导出的页面", Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            var count = 0
            pages.forEachIndexed { index, file ->
                try {
                    if (MediaExport.saveToDownloads(
                            this,
                            "${current.name}_p${index + 1}.jpg",
                            "image/jpeg",
                            file.readBytes(),
                        ) != null
                    ) count++
                } catch (_: Exception) {
                    // 单页失败不影响其余页面
                }
            }
            runOnUiThread {
                Toast.makeText(this, "已导出 $count 张图片到下载目录", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setMessage(R.string.confirm_delete)
            .setPositiveButton(R.string.yes) { _, _ ->
                doc?.let { store.delete(it.id) }
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
