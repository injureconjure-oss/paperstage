package app.paper.editor

import app.paper.database.BlockEntity
import org.json.JSONArray
import org.json.JSONObject

/** Serialises a block list (used for version history). */
object Snapshot {
    private fun one(id: String, type: String, text: String, spans: String, checked: Boolean, att: String?) =
        JSONObject().put("id", id).put("type", type).put("text", text).put("spans", spans).put("checked", checked).put("att", att ?: JSONObject.NULL)

    fun encode(blocks: List<EBlock>): String { val a = JSONArray(); blocks.forEach { a.put(one(it.id, it.type, it.text, SpanJson.encode(it.spans), it.checked, it.attachmentId)) }; return a.toString() }
    fun encodeEntities(blocks: List<BlockEntity>): String { val a = JSONArray(); blocks.forEach { a.put(one(it.id, it.type, it.text, it.spansJson, it.checked, it.attachmentId)) }; return a.toString() }

    fun decode(json: String): List<EBlock> = try {
        val a = JSONArray(json)
        List(a.length()) { i -> val o = a.getJSONObject(i)
            EBlock(o.getString("id"), o.getString("type"), o.getString("text"), SpanJson.decode(o.getString("spans")), o.getBoolean("checked"), if (o.isNull("att")) null else o.getString("att")) }
    } catch (e: Exception) { emptyList() }

    fun preview(json: String): String = decode(json).firstOrNull { it.text.isNotBlank() }?.text?.take(80) ?: ""
}
