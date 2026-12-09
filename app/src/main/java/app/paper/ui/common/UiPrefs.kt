package app.paper.ui.common

import android.content.SharedPreferences
import androidx.compose.runtime.*
import app.paper.editor.NoteStyleJson
import app.paper.editor.PlacedSticker
import java.util.UUID

/**
 * Настройки внешнего вида, которые не входят в тему: стартовый экран, что показывать на карточках,
 * положение кнопок, стикеры на странице «Заметки», вид нижнего меню и панелей.
 * Всё лежит в тех же SharedPreferences, что и остальные настройки приложения.
 */
class UiPrefs(private val p: SharedPreferences) {
    // ---- стартовый экран: "dash" (лента), "notes" (заметки), "new" (новая заметка)
    var startPage by mutableStateOf(p.getString("ui_start", "dash") ?: "dash"); private set
    fun setStart(v: String) { startPage = v; p.edit().putString("ui_start", v).apply() }

    // ---- что показывать на карточках: обычных и карточках-стикерах
    var cardTitle by mutableStateOf(p.getBoolean("ui_c_title", true)); private set
    var cardText by mutableStateOf(p.getBoolean("ui_c_text", true)); private set
    var cardDate by mutableStateOf(p.getBoolean("ui_c_date", true)); private set
    var frameTitle by mutableStateOf(p.getBoolean("ui_f_title", false)); private set
    var frameText by mutableStateOf(p.getBoolean("ui_f_text", false)); private set
    var frameDate by mutableStateOf(p.getBoolean("ui_f_date", false)); private set
    fun putCardTitle(v: Boolean) { cardTitle = v; p.edit().putBoolean("ui_c_title", v).apply() }
    fun putCardText(v: Boolean) { cardText = v; p.edit().putBoolean("ui_c_text", v).apply() }
    fun putCardDate(v: Boolean) { cardDate = v; p.edit().putBoolean("ui_c_date", v).apply() }
    fun putFrameTitle(v: Boolean) { frameTitle = v; p.edit().putBoolean("ui_f_title", v).apply() }
    fun putFrameText(v: Boolean) { frameText = v; p.edit().putBoolean("ui_f_text", v).apply() }
    fun putFrameDate(v: Boolean) { frameDate = v; p.edit().putBoolean("ui_f_date", v).apply() }

    // ---- положение двух кнопок на странице «Заметки»: сдвиг от угла по умолчанию, в px
    var fabVer by mutableIntStateOf(0); private set
    fun fabPos(key: String): Pair<Float, Float> = p.getFloat("ui_fab_${key}_x", 0f) to p.getFloat("ui_fab_${key}_y", 0f)
    fun setFabPos(key: String, x: Float, y: Float) { p.edit().putFloat("ui_fab_${key}_x", x).putFloat("ui_fab_${key}_y", y).apply() }
    fun resetFabs() {
        p.edit().remove("ui_fab_score_x").remove("ui_fab_score_y").remove("ui_fab_new_x").remove("ui_fab_new_y").apply()
        fabVer++
    }

    // ---- стикеры на странице «Заметки» (коллаж с булавками)
    var homeStickers by mutableStateOf(NoteStyleJson.decodeStickers(p.getString("ui_home_stickers", null))); private set
    var homeStickersOn by mutableStateOf(p.getBoolean("ui_home_stickers_on", true)); private set
    fun putHomeStickersOn(v: Boolean) { homeStickersOn = v; p.edit().putBoolean("ui_home_stickers_on", v).apply() }
    /** Стикеры двигаются вместе с заметками при прокрутке (по умолчанию выкл: стоят на экране). */
    var homeStickersScroll by mutableStateOf(p.getBoolean("ui_home_stickers_scroll", false)); private set
    fun putHomeStickersScroll(v: Boolean) { homeStickersScroll = v; p.edit().putBoolean("ui_home_stickers_scroll", v).apply() }
    /** Стикеры лежат под карточками заметок (по умолчанию выкл: поверх). В режиме коллажа всегда сверху, чтобы их можно было двигать. */
    var homeStickersBehind by mutableStateOf(p.getBoolean("ui_home_stickers_behind", false)); private set
    fun putHomeStickersBehind(v: Boolean) { homeStickersBehind = v; p.edit().putBoolean("ui_home_stickers_behind", v).apply() }
    fun editHomeStickers(f: (List<PlacedSticker>) -> List<PlacedSticker>) {
        homeStickers = f(homeStickers)
        p.edit().putString("ui_home_stickers", NoteStyleJson.encodeStickers(homeStickers)).apply()
    }
    fun addHomeSticker(stickerId: String, y: Float): String {
        val id = UUID.randomUUID().toString()
        val n = homeStickers.size
        editHomeStickers { it + PlacedSticker(id, stickerId, (0.3f + 0.4f * ((n % 5) / 4f)), y + (n % 6) * 22f, 110f, 0f) }
        return id
    }

    // ---- фон экранов поверх картинки из «Оформления»
    var bgMode by mutableStateOf(p.getString("ui_bg_mode", "normal") ?: "normal"); private set
    var bgDim by mutableFloatStateOf(p.getFloat("ui_bg_dim", 0.55f)); private set
    fun putBgMode(v: String, dim: Float) { bgMode = v; putBgDim(dim); p.edit().putString("ui_bg_mode", v).apply() }
    fun putBgDim(v: Float) { bgDim = v; p.edit().putFloat("ui_bg_dim", v).apply() }

    // ---- нижнее меню и плитки быстрых действий: "solid", "glass", "clear", "color", "texture"
    var panelMode by mutableStateOf(p.getString("ui_panel_mode", "solid") ?: "solid"); private set
    var panelAlpha by mutableFloatStateOf(p.getFloat("ui_panel_alpha", 0.6f)); private set
    var panelColor by mutableLongStateOf(p.getLong("ui_panel_color", 0xFF2A2A2AL)); private set
    /** id фона из каталога бумаги или "file:panel_tex.jpg" для своей картинки. */
    var panelTex by mutableStateOf(p.getString("ui_panel_tex", null)); private set
    var panelTexVer by mutableIntStateOf(0); private set
    fun putPanelMode(v: String) { panelMode = v; p.edit().putString("ui_panel_mode", v).apply() }
    fun putPanelAlpha(v: Float) { panelAlpha = v; p.edit().putFloat("ui_panel_alpha", v).apply() }
    fun putPanelColor(v: Long) { panelColor = v; p.edit().putLong("ui_panel_color", v).apply() }
    fun putPanelTex(v: String?) {
        panelTex = v; panelTexVer++
        p.edit().apply { if (v == null) remove("ui_panel_tex") else putString("ui_panel_tex", v) }.apply()
    }
}
