package app.paper.core.theme

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val title: String) { PALETTE("Как в теме"), AUTO("Авто"), LIGHT("Светлая"), DARK("Тёмная") }

/** accent == null means "use the theme's own accent". cardStyle: FILLED or OUTLINED. */
data class ThemeSettings(
    val paletteId: String = "paper_white", val mode: ThemeMode = ThemeMode.PALETTE, val accent: Long? = null,
    val radius: Int = 18, val contrast: Int = 0, val cardStyle: String = "FILLED", val homeBg: String? = null
)

private val Context.themeStore by preferencesDataStore("theme")

class ThemeRepository(private val ctx: Context) {
    private object K {
        val palette = stringPreferencesKey("palette"); val mode = stringPreferencesKey("mode")
        val accent = longPreferencesKey("accent"); val radius = intPreferencesKey("radius")
        val contrast = intPreferencesKey("contrast"); val card = stringPreferencesKey("card"); val home = stringPreferencesKey("home")
    }
    val flow: Flow<ThemeSettings> = ctx.themeStore.data.map { p ->
        ThemeSettings(
            p[K.palette] ?: "paper_white",
            runCatching { ThemeMode.valueOf(p[K.mode] ?: "PALETTE") }.getOrDefault(ThemeMode.PALETTE),
            p[K.accent], p[K.radius] ?: 18, p[K.contrast] ?: 0, p[K.card] ?: "FILLED", p[K.home]
        )
    }
    suspend fun save(s: ThemeSettings) {
        ctx.themeStore.edit { p ->
            p[K.palette] = s.paletteId; p[K.mode] = s.mode.name; p[K.radius] = s.radius; p[K.contrast] = s.contrast; p[K.card] = s.cardStyle
            if (s.accent == null) p.remove(K.accent) else p[K.accent] = s.accent
            if (s.homeBg == null) p.remove(K.home) else p[K.home] = s.homeBg
        }
    }
}
