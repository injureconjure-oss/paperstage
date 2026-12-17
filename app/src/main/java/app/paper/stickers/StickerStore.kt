package app.paper.stickers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/** Стикер в общей библиотеке. Файл лежит в filesDir/stickers и никогда не изменяется. */
data class Sticker(
    val id: String, val name: String, val file: String, val category: String,
    val tags: List<String>, val fav: Boolean = false, val usedAt: Long = 0L,
    val hash: String = "", val addedAt: Long = 0L
)

/** Результат импорта: сколько добавлено, сколько пропущено (дубли / не картинки). */
data class ImportResult(val added: Int, val skipped: Int)

object StickerCats {
    const val OTHER = "Другое"
    val all = listOf("Еда", "Напитки", "Кофе", "Чай", "Канцелярия", "Пуговицы", "Скрепки", "Глаза", "Буквы", "Фигуры",
        "Печати", "Бумага", "Растения", "Украшения", "Слова", "Коллаж", "Животные", "Предметы", "Часы", OTHER)

    private class Rule(val cat: String, val tag: String, val keys: List<String>)
    private val rules = listOf(
        Rule("Кофе", "кофе", listOf("кофе", "coffee", "latte", "латте", "espresso", "эспрессо", "cappuccino", "капучино", "mocha")),
        Rule("Чай", "чай", listOf("чай", "чашк", "tea", "teapot", "чайник", "matcha", "матча")),
        Rule("Напитки", "напитки", listOf("напит", "drink", "juice", "сок", "water", "вода", "cocktail", "коктейл", "wine", "вино", "beer", "пиво", "soda", "лимонад")),
        Rule("Еда", "еда", listOf("еда", "food", "pizza", "пицц", "cake", "торт", "пирог", "apple", "яблок", "bread", "хлеб", "fruit", "фрукт", "burger", "бургер", "cookie", "печень", "sushi", "суши", "cheese", "сыр", "berry", "ягод", "dessert", "десерт", "donut", "пончик")),
        Rule("Пуговицы", "пуговица", listOf("button", "пуговиц")),
        Rule("Скрепки", "скрепка", listOf("clip", "скреп")),
        Rule("Канцелярия", "канцелярия", listOf("pen", "ручк", "карандаш", "pencil", "ластик", "eraser", "stationery", "канцел", "ruler", "линейк", "notebook", "блокнот", "marker", "маркер", "stapler", "степлер", "scissors", "ножниц")),
        Rule("Глаза", "глаз", listOf("eye", "глаз", "взгляд")),
        Rule("Буквы", "буквы", listOf("letter", "букв", "alphabet", "алфавит", "abc", "font", "шрифт", "digit", "цифр", "number")),
        Rule("Печати", "печать", listOf("seal", "печат", "stamp", "штамп", "wax", "сургуч")),
        Rule("Бумага", "бумага", listOf("paper", "бумаг", "tape", "скотч", "лент", "note", "записк", "torn", "рван", "card", "открытк")),
        Rule("Растения", "растения", listOf("flower", "цвет", "leaf", "лист", "plant", "растен", "fern", "папорот", "tree", "дерев", "branch", "ветк", "herb")),
        Rule("Фигуры", "фигуры", listOf("star", "звезд", "heart", "сердц", "circle", "круг", "shape", "фигур", "arrow", "стрел", "sun", "солнц", "moon", "луна", "square", "квадрат", "triangle", "треуг")),
        Rule("Животные", "животные", listOf("animal", "животн", "кот", "кошк", "dog", "собак", "bird", "птиц", "fish", "рыб", "bees", "пчел", "butterfly", "бабочк", "insect", "насеком")),
        Rule("Часы", "часы", listOf("clock", "watch", "часы", "время")),
        Rule("Слова", "слова", listOf("word", "слово", "label", "ярлык", "надпис", "quote", "цитат")),
        Rule("Украшения", "украшение", listOf("ring", "кольц", "brooch", "брошь", "jewel", "украшен", "pin", "булавк", "gold", "золот", "silver", "серебр", "pearl", "жемчуг", "key", "ключ")),
    )

    /** Короткие латинские ключи ищем только в начале слова (чтобы "tea" не находился в "steak"). */
    private fun matches(low: String, k: String): Boolean =
        if (k.length <= 4 && k.all { it in 'a'..'z' }) Regex("(?<![a-z])" + Regex.escape(k)).containsMatchIn(low) else low.contains(k)

    /** Категория и теги по названию (и по необязательной подсказке, например имени папки в ZIP). */
    fun classify(name: String, hint: String = ""): Pair<String, List<String>> {
        val low = (name + " " + hint).lowercase()
        val tags = LinkedHashSet<String>()
        var cat: String? = null
        for (r in rules) if (r.keys.any { matches(low, it) }) { if (cat == null) cat = r.cat; tags.add(r.tag) }
        val bare = name.trim().lowercase()
        if (cat == null && Regex("^[a-zа-яё0-9]{1}$").matches(bare)) { cat = "Буквы"; tags.add("буквы"); tags.add(bare) }
        if (cat == null && hint.isNotBlank()) {
            all.firstOrNull { it.lowercase() == hint.trim().lowercase() }?.let { cat = it; tags.add(it.lowercase()) }
        }
        return (cat ?: OTHER) to tags.toList()
    }
}

/** Общая библиотека стикеров. Метаданные — filesDir/stickers/library.json, картинки — рядом, без изменений. */
object StickerStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val _list = MutableStateFlow<List<Sticker>>(emptyList())
    val stickers: StateFlow<List<Sticker>> = _list
    /** Версия встроенного набора стикеров (assets/stickers/pack). Поднимается, когда в набор добавляют новые. */
    private const val PACK_VER = 4
    @Volatile private var packVer = 0
    @Volatile private var ready = false
    @Volatile private var appCtx: Context? = null

    fun dir(ctx: Context) = File(ctx.filesDir, "stickers").apply { mkdirs() }
    fun fileOf(ctx: Context, s: Sticker) = File(dir(ctx), s.file)
    private fun lib(ctx: Context) = File(dir(ctx), "library.json")

    private data class Seed(val file: String, val name: String, val cat: String, val tags: List<String>)
    private val seeds = listOf(
        Seed("fern_seal.png", "Печать с папоротником", "Печати", listOf("печать", "папоротник", "растения", "зелёный")),
        Seed("paper_burgundy.png", "Бордовая бумага со скрепкой", "Бумага", listOf("бумага", "бордовый", "скрепка", "записка")),
        Seed("paper_key.png", "Бумага с ключом", "Бумага", listOf("бумага", "ключ", "лента", "винтаж")),
        Seed("paper_button.png", "Бумага с пуговицей", "Бумага", listOf("бумага", "пуговица", "лента", "винтаж")),
        Seed("paper_seal.png", "Бумага с печатью", "Бумага", listOf("бумага", "печать", "лилия", "верёвка")),
        Seed("eye_heart.png", "Сердце с глазом", "Глаза", listOf("глаз", "сердце", "вышивка", "бисер", "зелёный")),
        Seed("sun_gold.png", "Золотое солнце", "Фигуры", listOf("солнце", "золото", "украшение")),
        Seed("star_silver.png", "Серебряная звезда", "Фигуры", listOf("звезда", "серебро", "украшение")),
        Seed("paperclip.png", "Скрепка", "Скрепки", listOf("скрепка", "канцелярия", "металл")),
    )

    /** Загружает библиотеку (один раз). При первом запуске кладёт в неё встроенные стикеры. */
    fun init(ctx: Context) {
        if (ready) return
        synchronized(lock) {
            if (ready) return
            val c = ctx.applicationContext
            appCtx = c
            var seeded = false
            val out = ArrayList<Sticker>()
            val f = lib(c)
            if (f.exists()) runCatching {
                val j = JSONObject(f.readText())
                seeded = j.optInt("seeded", 0) == 1
                packVer = j.optInt("pack", 0)
                val a = j.optJSONArray("stickers") ?: JSONArray()
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val tg = o.optJSONArray("tags") ?: JSONArray()
                    val s = Sticker(o.getString("id"), o.optString("name"), o.getString("file"), o.optString("category", StickerCats.OTHER),
                        List(tg.length()) { tg.getString(it) }, o.optBoolean("fav", false), o.optLong("usedAt", 0L), o.optString("hash"), o.optLong("addedAt", 0L))
                    if (File(dir(c), s.file).exists()) out.add(s)
                }
            }
            if (!seeded) {
                val now = System.currentTimeMillis()
                seeds.forEachIndexed { i, sd ->
                    val id = "builtin_" + sd.file.substringBeforeLast('.')
                    if (out.none { it.id == id }) runCatching {
                        val dst = File(dir(c), sd.file)
                        val bytes = c.assets.open("stickers/" + sd.file).use { it.readBytes() }
                        dst.writeBytes(bytes)
                        out.add(Sticker(id, sd.name, sd.file, sd.cat, sd.tags, false, 0L, sha1(bytes), now + i))
                    }
                }
            }
            if (packVer < PACK_VER) {
                if (packVer in 1..3) runCatching { relabelPack(c, out) }
                runCatching { seedPack(c, out) }
                packVer = PACK_VER
            }
            _list.value = out
            ready = true
            writeLocked(c, true)
        }
    }

    /** Кладёт в библиотеку встроенный набор из assets/stickers/pack (pack.json). Уже удалённые пользователем стикеры не возвращаются: набор добавляется один раз на версию. */
    private fun seedPack(c: Context, out: MutableList<Sticker>) {
        val txt = c.assets.open("stickers/pack/pack.json").use { String(it.readBytes(), Charsets.UTF_8) }
        val arr = JSONArray(txt)
        val have = HashSet<String>().apply { out.forEach { add(it.id) } }
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val fn = o.getString("file")
            if (o.optInt("since", 1) <= packVer) continue // удалённые из прошлых версий набора не возвращаем
            val id = "pack_" + fn.substringBeforeLast('.')
            if (id in have) continue
            runCatching {
                val bytes = c.assets.open("stickers/pack/$fn").use { it.readBytes() }
                val dst = "p_$fn"
                File(dir(c), dst).writeBytes(bytes)
                val tg = o.optJSONArray("tags") ?: JSONArray()
                out.add(Sticker(id, o.optString("name", "Стикер"), dst, o.optString("cat", StickerCats.OTHER),
                    normTags(List(tg.length()) { tg.getString(it) }), false, 0L, sha1(bytes), now + 1000 + i))
                have.add(id)
            }
        }
    }

    /**
     * В версии 4 весь набор подписан заново. Обновляет подписи уже установленных стикеров,
     * а то, что пользователь менял сам (название, категорию, свои и убранные теги), сохраняет.
     * assets/stickers/pack_v3.json — прежние подписи, нужны, чтобы отличить правки пользователя.
     */
    private fun relabelPack(c: Context, out: MutableList<Sticker>) {
        fun read(path: String): Map<String, JSONObject> {
            val a = JSONArray(c.assets.open(path).use { String(it.readBytes(), Charsets.UTF_8) })
            return (0 until a.length()).map { a.getJSONObject(it) }.associateBy { "pack_" + it.getString("file").substringBeforeLast('.') }
        }
        fun tagsOf(o: JSONObject): List<String> {
            val a = o.optJSONArray("tags") ?: JSONArray()
            return normTags(List(a.length()) { a.getString(it) })
        }
        val before = read("stickers/pack_v3.json")
        val now = read("stickers/pack/pack.json")
        for (i in out.indices) {
            val s = out[i]
            val old = before[s.id] ?: continue
            val new = now[s.id] ?: continue
            val oldTags = tagsOf(old)
            val removed = oldTags - s.tags.toSet()
            val added = s.tags - oldTags.toSet()
            out[i] = s.copy(
                name = if (s.name == old.optString("name")) new.optString("name", s.name) else s.name,
                category = if (s.category == old.optString("cat")) new.optString("cat", s.category) else s.category,
                tags = (tagsOf(new) - removed.toSet() + added).distinct()
            )
        }
    }

    private fun writeLocked(c: Context, seeded: Boolean = true) {
        val a = JSONArray()
        _list.value.forEach { s ->
            a.put(JSONObject().put("id", s.id).put("name", s.name).put("file", s.file).put("category", s.category)
                .put("tags", JSONArray(s.tags)).put("fav", s.fav).put("usedAt", s.usedAt).put("hash", s.hash).put("addedAt", s.addedAt))
        }
        val tmp = File(dir(c), "library.json.tmp")
        tmp.writeText(JSONObject().put("seeded", if (seeded) 1 else 0).put("pack", packVer).put("stickers", a).toString())
        val dst = lib(c)
        if (!tmp.renameTo(dst)) { dst.writeText(tmp.readText()); tmp.delete() }
    }

    private fun mutate(f: (List<Sticker>) -> List<Sticker>) {
        val c = appCtx ?: return
        synchronized(lock) { _list.value = f(_list.value); runCatching { writeLocked(c) } }
    }
    private fun mutateAsync(f: (List<Sticker>) -> List<Sticker>) { scope.launch { mutate(f) } }

    fun get(id: String?): Sticker? = if (id == null) null else _list.value.firstOrNull { it.id == id }

    fun toggleFav(id: String) = mutateAsync { l -> l.map { if (it.id == id) it.copy(fav = !it.fav) else it } }
    fun markUsed(id: String) = mutateAsync { l -> l.map { if (it.id == id) it.copy(usedAt = System.currentTimeMillis()) else it } }
    fun update(id: String, name: String, category: String, tags: List<String>) = mutateAsync { l ->
        l.map { if (it.id == id) it.copy(name = name.trim().ifEmpty { it.name }, category = category, tags = normTags(tags)) else it }
    }
    fun delete(ctx: Context, id: String) {
        val s = get(id) ?: return
        mutateAsync { l -> l.filter { it.id != id } }
        scope.launch { runCatching { fileOf(ctx, s).delete() } }
    }

    fun normTags(t: List<String>): List<String> = t.map { it.trim().lowercase().removePrefix("#") }.filter { it.isNotEmpty() }.distinct()

    // ---------- импорт ----------
    private fun sha1(b: ByteArray): String = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }

    /** Расширение по содержимому. null — не поддерживаемая картинка. Файл копируется как есть, байт в байт. */
    private fun extOf(b: ByteArray): String? {
        fun at(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else -1
        return when {
            at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47 -> "png"
            at(0) == 0xFF && at(1) == 0xD8 -> "jpg"
            at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46 -> "gif"
            at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 && at(8) == 0x57 && at(9) == 0x45 -> "webp"
            else -> null
        }
    }
    private fun isZip(b: ByteArray) = b.size > 3 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte() && (b[2] == 3.toByte() || b[2] == 5.toByte())
    private fun decodable(b: ByteArray): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        return o.outWidth > 0 && o.outHeight > 0
    }
    private fun readLimited(i: InputStream, max: Int = 30_000_000): ByteArray? {
        val bo = ByteArrayOutputStream(); val buf = ByteArray(16384); var total = 0
        while (true) { val n = i.read(buf); if (n < 0) break; total += n; if (total > max) return null; bo.write(buf, 0, n) }
        return bo.toByteArray()
    }
    private fun cleanName(raw: String): String =
        raw.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().ifEmpty { "Стикер" }

    /** Добавляет одну картинку. Возвращает true, если добавлена (не дубль и не битая). */
    private fun addBytes(c: Context, bytes: ByteArray, rawName: String, folderHint: String, existing: MutableList<Sticker>): Boolean {
        val ext = extOf(bytes) ?: return false
        if (!decodable(bytes)) return false
        val h = sha1(bytes)
        if (existing.any { it.hash == h }) return false
        val id = UUID.randomUUID().toString()
        val file = "$id.$ext"
        File(dir(c), file).writeBytes(bytes)
        val name = cleanName(rawName)
        val (cat, tags) = StickerCats.classify(name, folderHint)
        val extra = ArrayList(tags)
        if (folderHint.isNotBlank()) extra.add(folderHint.trim().lowercase())
        existing.add(Sticker(id, name, file, cat, normTags(extra), false, 0L, h, System.currentTimeMillis()))
        return true
    }

    /** Импорт отдельных картинок и ZIP-архивов (определяется по содержимому, а не по имени). */
    suspend fun importUris(ctx: Context, uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        init(ctx)
        val c = ctx.applicationContext
        var skipped = 0
        val known = ArrayList(_list.value)
        val startSize = known.size
        for (u in uris) {
            try {
                val bytes = c.contentResolver.openInputStream(u)?.use { readLimited(it, 200_000_000) }
                if (bytes == null) { skipped++; continue }
                if (isZip(bytes)) {
                    ZipInputStream(bytes.inputStream()).use { z ->
                        var e = z.nextEntry
                        while (e != null) {
                            val n = e.name
                            val base = n.substringAfterLast('/')
                            if (!e.isDirectory && !n.contains("..") && !n.startsWith("__MACOSX") && !base.startsWith(".")) {
                                val data = readLimited(z)
                                val folder = n.substringBeforeLast('/', "").substringAfterLast('/')
                                if (data == null || !addBytes(c, data, base, folder, known)) skipped++
                            }
                            e = z.nextEntry
                        }
                    }
                } else {
                    val raw = c.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                        if (cur.moveToFirst()) cur.getString(0) else null
                    } ?: (u.lastPathSegment ?: "Стикер")
                    if (!addBytes(c, bytes, raw, "", known)) skipped++
                }
            } catch (e: Throwable) { skipped++ }
        }
        val fresh = known.drop(startSize)
        if (fresh.isNotEmpty()) mutate { cur -> cur + fresh }
        ImportResult(fresh.size, skipped)
    }
}

/** Картинка стикера в памяти + её средняя яркость (для читаемого текста). Только уменьшение при декодировании, файл не трогаем. */
class StickerImg(val bmp: ImageBitmap, val dark: Boolean, val aspect: Float)

object StickerImages {
    private val cache = object : LruCache<String, StickerImg>(48) {}
    suspend fun load(ctx: Context, s: Sticker, maxPx: Int = 900): StickerImg? = withContext(Dispatchers.IO) {
        val f = StickerStore.fileOf(ctx, s)
        val key = f.path + ":" + f.lastModified() + ":" + maxPx
        cache.get(key) ?: decode(f, maxPx)?.also { cache.put(key, it) }
    }
    private fun decode(f: File, maxPx: Int): StickerImg? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) null else {
            var s = 1
            while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2
            val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
            if (b == null) null else {
                val small = Bitmap.createScaledBitmap(b, 12, 12, true)
                var sum = 0f; var n = 0
                for (x in 0 until 12) for (y in 0 until 12) {
                    val p = small.getPixel(x, y)
                    if ((p ushr 24) > 100) {
                        val r = ((p shr 16) and 0xFF) / 255f; val g = ((p shr 8) and 0xFF) / 255f; val bl = (p and 0xFF) / 255f
                        sum += 0.2126f * r + 0.7152f * g + 0.0722f * bl; n++
                    }
                }
                val lum = if (n == 0) 0.6f else sum / n
                StickerImg(b.asImageBitmap(), lum < 0.4f, b.width.toFloat() / b.height)
            }
        }
    } catch (e: Throwable) { null }
}
