package cn.paperforge.lite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 文档索引与页面文件管理。
 * 所有数据只写入应用私有目录（filesDir），不上传、不备份、不跨应用共享。
 */
data class ScanDocument(
    val id: String,
    val name: String,
    val createdAt: Long,
    val pagePaths: MutableList<String> = mutableListOf(),
)

class DocumentStore(context: Context) {
    private val root = File(context.filesDir, "documents")
    private val indexFile = File(context.filesDir, "documents.json")

    init {
        root.mkdirs()
    }

    fun list(): List<ScanDocument> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val array = JSONArray(indexFile.readText(Charsets.UTF_8))
            (0 until array.length()).map { i ->
                val obj = array.getJSONObject(i)
                val pages = obj.getJSONArray("pages")
                ScanDocument(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    createdAt = obj.getLong("createdAt"),
                    pagePaths = (0 until pages.length())
                        .map { p -> pages.getString(p) }
                        .toMutableList(),
                )
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun find(id: String): ScanDocument? = list().firstOrNull { it.id == id }

    fun create(name: String): ScanDocument {
        val doc = ScanDocument(
            id = UUID.randomUUID().toString(),
            name = name,
            createdAt = System.currentTimeMillis(),
        )
        File(root, doc.id).mkdirs()
        val all = list().toMutableList()
        all.add(doc)
        writeAll(all)
        return doc
    }

    fun save(doc: ScanDocument) {
        val all = list().filter { it.id != doc.id }.toMutableList()
        all.add(doc)
        writeAll(all)
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
        writeAll(list().filter { it.id != id })
    }

    fun newPageFile(id: String): File {
        val dir = File(root, id)
        dir.mkdirs()
        return File(dir, "page_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
    }

    private fun writeAll(docs: List<ScanDocument>) {
        val array = JSONArray()
        docs.sortedByDescending { it.createdAt }.forEach { doc ->
            val obj = JSONObject().apply {
                put("id", doc.id)
                put("name", doc.name)
                put("createdAt", doc.createdAt)
                put("pages", JSONArray(doc.pagePaths))
            }
            array.put(obj)
        }
        indexFile.writeText(array.toString(), Charsets.UTF_8)
    }
}
