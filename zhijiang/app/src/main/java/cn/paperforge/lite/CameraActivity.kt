package cn.paperforge.lite

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executors

/** 应用内取景拍照。只使用 CAMERA 权限，不录音、不定位、不联网。 */
class CameraActivity : AppCompatActivity() {

    private lateinit var controller: LifecycleCameraController
    private val executor = Executors.newSingleThreadExecutor()
    private var flashOn = false
    private var bound = false

    private val requestCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) bindCamera() else {
            Toast.makeText(this, R.string.camera_denied, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_camera)

        controller = LifecycleCameraController(this).apply {
            // 只启用预览和拍照，不启用 ImageAnalysis / VideoCapture
            enabledUseCases = CameraController.PREVIEW or CameraController.IMAGE_CAPTURE
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            isTapToFocusEnabled = true
        }
        findViewById<PreviewView>(R.id.previewView).controller = controller

        findViewById<Button>(R.id.btnFlash).setOnClickListener {
            flashOn = !flashOn
            controller.imageCaptureFlashMode = if (flashOn) {
                ImageCapture.FLASH_MODE_ON
            } else {
                ImageCapture.FLASH_MODE_OFF
            }
            Toast.makeText(this, if (flashOn) "闪光灯：开" else "闪光灯：关", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnShutter).setOnClickListener { capture() }
        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            bindCamera()
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun bindCamera() {
        if (bound) return
        controller.bindToLifecycle(this)
        bound = true
    }

    private fun capture() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestCamera.launch(Manifest.permission.CAMERA)
            return
        }
        if (!bound) bindCamera()

        val file = File(cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
        controller.takePicture(outputOptions, executor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                runOnUiThread {
                    setResult(RESULT_OK, Intent().putExtra(EXTRA_RAW_PATH, file.absolutePath))
                    finish()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                runOnUiThread {
                    Toast.makeText(this@CameraActivity, "拍照失败：${exception.message}", Toast.LENGTH_LONG).show()
                }
            }
        })
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RAW_PATH = "raw_path"
    }
}
