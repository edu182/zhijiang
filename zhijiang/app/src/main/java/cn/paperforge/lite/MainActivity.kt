package cn.paperforge.lite

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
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
        findViewById<Button>(R.id.btnMerge).setOnClickListener { showMergeDialog() }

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
        val name = getString(
            R.string.new_doc,
            SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date()),
        )
        val doc = store.create(name)
        paths.forEach { path ->
            val target = store.newPageFile(doc.id)
            File(path).copyTo(target, overwrite = true)
            doc.pagePaths.add(target.absolutePath)
        }
        store.save(doc)
        refresh()
        Toast.makeText(this, "已存 ${paths.size} 页", Toast.LENGTH_SHORT).show()
    }

    private fun refresh() {
        val docs = store.list()
        emptyView.visibility = if (docs.isEmpty()) View.VISIBLE else View.GONE
        recycler.adapter = DocumentAdapter(
            docs,
            onClick = { doc ->
                startActivity(Intent(this, DocumentActivity::class.java).putExtra("doc_id", doc.id))
            },
            onRename = { doc -> showRenameDialog(doc) },
        )
    }

    private fun showRenameDialog(doc: ScanDocument) {
        val input = EditText(this).apply {
            setText(doc.name)
            setSelection(text.length)
            hint = getString(R.string.doc_name_hint)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.rename_doc)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, R.string.name_empty, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                store.rename(doc.id, name)
                refresh()
                Toast.makeText(this, R.string.renamed, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showMergeDialog() {
        val docs = store.list()
        if (docs.size < 2) {
            Toast.makeText(this, R.string.merge_need_two, Toast.LENGTH_SHORT).show()
            return
        }
        val names: Array<CharSequence> = Array(docs.size) { i ->
            "${docs[i].name}（${docs[i].pagePaths.size} 页）"
        }
        val checked = BooleanArray(docs.size)
        AlertDialog.Builder(this)
            .setTitle(R.string.merge_docs)
            .setMessage(R.string.merge_hint)
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(R.string.merge_docs) { _, _ ->
                val ids = docs.filterIndexed { index, _ -> checked[index] }.map { it.id }
                if (ids.size < 2) {
                    Toast.makeText(this, R.string.merge_need_two, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val defaultName = getString(
                    R.string.merged_name,
                    SimpleDateFormat("MMdd-HHmm", Locale.getDefault()).format(Date()),
                )
                val input = EditText(this).apply {
                    setText(defaultName)
                    setSelection(text.length)
                    hint = getString(R.string.doc_name_hint)
                }
                AlertDialog.Builder(this)
                    .setTitle(R.string.merge_name_title)
                    .setView(input)
                    .setPositiveButton(R.string.merge_docs) { _, _ ->
                        val name = input.text.toString().trim().ifEmpty { getString(R.string.merged_default) }
                        val merged = store.merge(ids, name)
                        refresh()
                        if (merged == null) {
                            Toast.makeText(this, R.string.merge_need_two, Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(
                                this,
                                getString(R.string.merge_done, merged.pagePaths.size),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

/** 文档列表适配器，缩略图取首页，全部来自本机文件。 */
class DocumentAdapter(
    private val items: List<ScanDocument>,
    private val onClick: (ScanDocument) -> Unit,
    private val onRename: (ScanDocument) -> Unit,
) : RecyclerView.Adapter<DocumentAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.tvName)
        val meta: TextView = view.findViewById(R.id.tvMeta)
        val thumb: ImageView = view.findViewById(R.id.ivThumb)
        val rename: ImageButton = view.findViewById(R.id.btnRename)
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
        val first = doc.pagePaths.firstOrNull()
        if (first == null) {
            holder.thumb.setImageBitmap(null)
        } else {
            try {
                holder.thumb.setImageBitmap(ImageProcessor.load(File(first), 200))
            } catch (_: Exception) {
                holder.thumb.setImageBitmap(null)
            }
        }
        holder.itemView.setOnClickListener { onClick(doc) }
        holder.rename.setOnClickListener { onRename(doc) }
    }

    override fun getItemCount(): Int = items.size
}
