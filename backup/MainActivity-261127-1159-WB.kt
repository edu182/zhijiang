package cn.paperforge.lite

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val store by lazy { DocumentStore(this) }
    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var captureButton: Button

    private val requestFilePermission = FilePermissionRequester(this) { openImportPicker() }

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val path = result.data?.getStringExtra(CameraActivity.EXTRA_RAW_PATH)
            if (!path.isNullOrBlank()) launchEdit(listOf(path))
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        val paths = uris.mapIndexedNotNull { index, uri -> MediaExport.copyUriToCache(this, uri, index) }
        if (paths.isEmpty()) {
            Toast.makeText(this, "无法读取所选图片", Toast.LENGTH_SHORT).show()
        } else {
            launchEdit(paths)
        }
    }

    private val editLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val paths = result.data?.getStringArrayListExtra(EditActivity.EXTRA_PROCESSED)
            if (!paths.isNullOrEmpty()) createDocument(paths)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        recycler = findViewById(R.id.recycler)
        emptyView = findViewById(R.id.tvEmpty)
        captureButton = findViewById(R.id.btnCapture)
        recycler.layoutManager = LinearLayoutManager(this)

        captureButton.isEnabled = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        captureButton.setOnClickListener {
            if (!captureButton.isEnabled) {
                Toast.makeText(this, R.string.no_camera, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            captureLauncher.launch(Intent(this, CameraActivity::class.java))
        }
        findViewById<Button>(R.id.btnImport).setOnClickListener {
            requestFilePermission.request()
        }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun openImportPicker() {
        importLauncher.launch(arrayOf("image/*"))
    }

    private fun launchEdit(paths: List<String>) {
        val intent = Intent(this, EditActivity::class.java)
            .putExtra(EditActivity.EXTRA_RAW_PATHS, paths.toTypedArray())
        editLauncher.launch(intent)
    }

    private fun createDocument(paths: List<String>) {
        val name = "新扫描 " + SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
        val doc = store.create(name)
        paths.forEach { path ->
            val target = store.newPageFile(doc.id)
            File(path).copyTo(target, overwrite = true)
            doc.pagePaths.add(target.absolutePath)
        }
        store.save(doc)
        refresh()
        Toast.makeText(this, "已保存 ${paths.size} 页，可继续导出 PDF", Toast.LENGTH_SHORT).show()
    }

    private fun refresh() {
        val docs = store.list()
        emptyView.visibility = if (docs.isEmpty()) View.VISIBLE else View.GONE
        recycler.adapter = DocumentAdapter(docs) { doc ->
            startActivity(Intent(this, DocumentActivity::class.java).putExtra("doc_id", doc.id))
        }
    }
}

/** 文档列表适配器，仅显示本地索引。 */
class DocumentAdapter(
    private val items: List<ScanDocument>,
    private val onClick: (ScanDocument) -> Unit,
) : RecyclerView.Adapter<DocumentAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.tvName)
        val meta: TextView = view.findViewById(R.id.tvMeta)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_document, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val doc = items[position]
        holder.name.text = doc.name
        holder.meta.text = holder.itemView.context.getString(
            R.string.doc_meta,
            doc.pagePaths.size,
            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(doc.createdAt)),
        )
        holder.itemView.setOnClickListener { onClick(doc) }
    }

    override fun getItemCount(): Int = items.size
}
