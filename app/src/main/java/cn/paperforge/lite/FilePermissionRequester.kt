package cn.paperforge.lite

import android.Manifest
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * 只在旧系统申请文件权限：
 * - READ_EXTERNAL_STORAGE：Android 12L（API 32）及以下
 * - WRITE_EXTERNAL_STORAGE：Android 9（API 28）及以下
 * Android 13+ 导入走系统文件选择器，导出走 MediaStore，不申请任何存储权限。
 */
class FilePermissionRequester(
    activity: ComponentActivity,
    private val onDone: () -> Unit,
) {
    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { onDone() }

    fun request() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (permissions.isEmpty()) onDone() else launcher.launch(permissions.toTypedArray())
    }
}
