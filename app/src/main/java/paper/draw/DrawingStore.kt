package app.paper.draw

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object DrawingStore {
    class Loaded(val w: Int, val h: Int, val strokes: List<Stroke>)

    fun dir(ctx: Context, noteId: String) = File(ctx.filesDir, "attachments/$noteId").apply { mkdirs() }
    fun pngFile(ctx: Context, noteId: String, id: String) = File(dir(ctx, noteId), "$id.png")
    fun jsonFile(ctx: Context, noteId: String, id: String) = File(dir(ctx, noteId), "$id.json")

    fun save(ctx: Context, noteId: String, id: String, w: Int, h: Int, strokes: List<Stroke>, bitmap: Bitmap) {
        val root = JSONObject().put("w", w).put("h", h)
        val arr = JSONArray()
        strokes.forEach { s ->
            val t0 = s.pts.firstOrNull()?.t ?: 0L
            val pts = JSONArray()
            s.pts.forEach { pts.put(it.x.toDouble()).put(it.y.toDouble()).put(it.p.toDouble()).put(it.t - t0) }
            arr.put(JSONObject().put("tool", s.tool.name).put("color", s.color).put("size", s.size.toDouble())
                .put("seed", s.seed).put("pts", pts))
        }
        root.put("strokes", arr)
        val json = jsonFile(ctx, noteId, id); val tmp = File(json.path + ".tmp")
        tmp.writeText(root.toString()); tmp.renameTo(json)
        val png = pngFile(ctx, noteId, id); val ptmp = File(png.path + ".tmp")
        ptmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        ptmp.renameTo(png)
    }

    fun load(ctx: Context, noteId: String, id: String): Loaded? = try {
        val root = JSONObject(jsonFile(ctx, noteId, id).readText())
        val arr = root.getJSONArray("strokes")
        val strokes = List(arr.length()) { i ->
            val o = arr.getJSONObject(i); val p = o.getJSONArray("pts")
            val pts = ArrayList<Pt>(p.length() / 4)
            var k = 0
            while (k + 3 < p.length()) { pts.add(Pt(p.getDouble(k).toFloat(), p.getDouble(k + 1).toFloat(), p.getDouble(k + 2).toFloat(), p.getLong(k + 3))); k += 4 }
            Stroke(Tool.valueOf(o.getString("tool")), o.getInt("color"), o.getDouble("size").toFloat(), o.getLong("seed"), pts)
        }
        Loaded(root.getInt("w"), root.getInt("h"), strokes)
    } catch (e: Exception) { null }
}
