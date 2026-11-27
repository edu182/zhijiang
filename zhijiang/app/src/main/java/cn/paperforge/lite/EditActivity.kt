package cn.paperforge.lite

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File

/** 手动框选纸张四角、旋转与增强，全部在本机完成。 */
class EditActivity : AppCompatActivity() {

    private lateinit var cropView: CropOverlayView
    private lateinit var pageInfo: TextView
    private lateinit var applyButton: Button
    private val rawPaths: MutableList<String> by lazy {
        (intent.getStringArrayExtra(EXTRA_RAW_PATHS)?.toList() ?: emptyList()).toMutableList()
    }
    private val processed = mutableListOf<String>()
    private var index = 0
    private var rotated: Bitmap? = null
    private var working: Bitmap? = null
    private var gray = false
    private var enhance = false
    private var detected: DetectedDocument? = null
    private var curveCorrect = false

    private val retakeLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val path = result.data?.getStringExtra(CameraActivity.EXTRA_RAW_PATH)
        if (result.resultCode == RESULT_OK && !path.isNullOrBlank()) {
            if (index in rawPaths.indices) {
                rawPaths[index] = path
                loadPage()
                Toast.makeText(this, R.string.retake, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit)
        cropView = findViewById(R.id.cropView)
        pageInfo = findViewById(R.id.tvPageInfo)
        applyButton = findViewById(R.id.btnApply)

        if (rawPaths.isEmpty()) {
            Toast.makeText(this, "没有待处理的图片", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        loadPage()

        findViewById<Button>(R.id.btnRetake).setOnClickListener {
            retakeLauncher.launch(Intent(this, CameraActivity::class.java))
        }
        findViewById<Button>(R.id.btnAutoEdge).setOnClickListener { autoDetect() }
        findViewById<Button>(R.id.btnCurve).setOnClickListener {
            val result = detected
            if (result == null || result.leftCurve == null || result.rightCurve == null) {
                Toast.makeText(this, R.string.curve_need_edge, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            curveCorrect = !curveCorrect
            (it as Button).setText(if (curveCorrect) R.string.curve_on else R.string.curve_off)
        }

        findViewById<Button>(R.id.btnRotate).setOnClickListener {
            rotated?.let {
                rotated = ImageProcessor.rotate(it, 90)
                applyFilters()
                cropView.resetQuad()
            }
        }
        findViewById<Button>(R.id.btnGray).setOnClickListener {
            gray = !gray
            applyFilters()
        }
        findViewById<Button>(R.id.btnEnhance).setOnClickListener {
            enhance = !enhance
            applyFilters()
        }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            gray = false
            enhance = false
            applyFilters()
            cropView.resetQuad()
        }
        findViewById<Button>(R.id.btnCancel).setOnClickListener {
            setResult(RESULT_CANCELED)
            finish()
        }
        applyButton.setOnClickListener { applyAndNext() }
    }

    private fun loadPage() {
        val bitmap = ImageProcessor.load(File(rawPaths[index]))
        rotated = bitmap
        gray = false
        enhance = false
        detected = null
        curveCorrect = false
        findViewById<Button>(R.id.btnCurve).setText(R.string.curve_off)
        applyFilters()
        cropView.resetQuad()
        pageInfo.text = getString(R.string.page_format, index + 1, rawPaths.size)
        applyButton.text = getString(R.string.save_page, index + 1)
    }

    private fun applyFilters() {
        val base = rotated ?: return
        var result = base
        if (gray) result = ImageProcessor.toGrayscale(result)
        if (enhance) result = ImageProcessor.autoContrast(result)
        working = result
        cropView.setBitmap(result, preserveQuad = true)
    }

    private fun autoDetect() {
        val bitmap = working ?: return
        Thread {
            val result = DocumentDetector.detect(bitmap)
            runOnUiThread {
                if (result == null) {
                    Toast.makeText(this, R.string.auto_edge_fail, Toast.LENGTH_SHORT).show()
                } else {
                    detected = result
                    cropView.setQuad(result.quad)
                    Toast.makeText(this, R.string.auto_edge_ok, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun applyAndNext() {
        val bitmap = working ?: return
        val quad = cropView.getQuad()
        val (width, height) = ImageProcessor.suggestedSize(quad)
        val result = detected
        val output = if (curveCorrect && result != null) {
            ImageProcessor.warpCurved(bitmap, quad, result, width, height)
        } else {
            ImageProcessor.warp(bitmap, quad, width, height)
        }
        val file = File(cacheDir, "processed_${System.currentTimeMillis()}_${index}.jpg")
        ImageProcessor.saveJpeg(output, file)
        processed.add(file.absolutePath)

        index++
        if (index < rawPaths.size) {
            loadPage()
        } else {
            setResult(
                RESULT_OK,
                Intent().putStringArrayListExtra(EXTRA_PROCESSED, ArrayList(processed)),
            )
            finish()
        }
    }

    companion object {
        const val EXTRA_RAW_PATHS = "raw_paths"
        const val EXTRA_PROCESSED = "processed"
    }
}
