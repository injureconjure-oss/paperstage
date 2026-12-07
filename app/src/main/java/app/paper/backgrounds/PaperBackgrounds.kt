package app.paper.backgrounds

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import app.paper.R

enum class Collection(val title: String) { BLUE("Blue"), RED("Red"), NATURAL("Natural"), DARK("Dark"), MINIMAL("Minimal"), SKY("Sky") }

/** [isDark] decides the default readable text colour (see [Contrast]). */
data class PaperBackground(
    val id: String, val name: String, val collection: Collection,
    @DrawableRes val res: Int, val isDark: Boolean, val busy: Boolean = false
) {
    val defaultText: Color get() = if (isDark) Color(0xFFF2EEE6) else Color(0xFF211C16)
}

object PaperBackgrounds {
    val all = listOf(
        PaperBackground("blue_light", "Light Blue Watercolor", Collection.BLUE, R.drawable.bg_blue_light, false),
        PaperBackground("blue_navy", "Crumpled Navy Paper", Collection.BLUE, R.drawable.bg_blue_navy, true),
        PaperBackground("blue_cotton", "Pale Blue Cotton Paper", Collection.BLUE, R.drawable.bg_blue_cotton, false),
        PaperBackground("blue_vintage", "Vintage Blue Paper", Collection.BLUE, R.drawable.bg_blue_vintage, false),

        PaperBackground("red_burgundy", "Burgundy Crumpled Paper", Collection.RED, R.drawable.bg_red_burgundy, true),
        PaperBackground("red_wine", "Dark Wine Paper", Collection.RED, R.drawable.bg_red_wine, true),
        PaperBackground("red_vintage", "Vintage Red Paper", Collection.RED, R.drawable.bg_red_vintage, false),

        PaperBackground("nat_ivory", "Ivory Handmade Paper", Collection.NATURAL, R.drawable.bg_nat_ivory, false),
        PaperBackground("nat_beige", "Beige Crumpled Paper", Collection.NATURAL, R.drawable.bg_nat_beige, false),
        PaperBackground("nat_kraft", "Kraft Paper", Collection.NATURAL, R.drawable.bg_nat_kraft, false),
        PaperBackground("nat_manuscript", "Antique Manuscript", Collection.NATURAL, R.drawable.bg_nat_manuscript, false),
        PaperBackground("vint_archive", "Vintage Archive", Collection.NATURAL, R.drawable.bg_vint_archive, false),
        PaperBackground("nat_handmade", "Speckled Handmade", Collection.NATURAL, R.drawable.bg_nat_handmade, false),
        PaperBackground("nat_burlap", "Natural Linen", Collection.NATURAL, R.drawable.bg_nat_burlap, false),
        PaperBackground("nat_ruled", "Ruled Notebook", Collection.NATURAL, R.drawable.bg_nat_ruled, false),
        PaperBackground("nat_spiral", "Spiral Notebook", Collection.NATURAL, R.drawable.bg_nat_spiral, false),
        PaperBackground("vint_typewriter", "Typewriter", Collection.NATURAL, R.drawable.bg_vint_typewriter, false),

        PaperBackground("dark_distressed", "Black Distressed Paper", Collection.DARK, R.drawable.bg_dark_distressed, true),
        PaperBackground("dark_charcoal", "Charcoal Paper", Collection.DARK, R.drawable.bg_dark_charcoal, true),
        PaperBackground("dark_graphite", "Dark Graphite Texture", Collection.DARK, R.drawable.bg_dark_graphite, true),

        PaperBackground("min_warmwhite", "Warm White", Collection.MINIMAL, R.drawable.bg_min_warmwhite, false),
        PaperBackground("min_cream", "Cream", Collection.MINIMAL, R.drawable.bg_min_cream, false),
        PaperBackground("min_softgrey", "Soft Grey", Collection.MINIMAL, R.drawable.bg_min_softgrey, false),
        PaperBackground("min_palebeige", "Pale Beige", Collection.MINIMAL, R.drawable.bg_min_palebeige, false),
        PaperBackground("min_linen", "Grey Linen", Collection.MINIMAL, R.drawable.bg_min_linen, false),
        PaperBackground("red_sunburst", "Red Sunburst", Collection.RED, R.drawable.bg_sunburst_red, false, true),
        PaperBackground("nat_kraft_speck", "Speckled Kraft", Collection.NATURAL, R.drawable.bg_nat_kraft_speck, false),
        PaperBackground("dark_slate", "Slate Handmade", Collection.DARK, R.drawable.bg_dark_slate, true),
        PaperBackground("dark_scratched", "Scratched Graphite", Collection.DARK, R.drawable.bg_dark_scratched, true),
        PaperBackground("dark_noir", "Noir Scratches", Collection.DARK, R.drawable.bg_dark_noir, true),
        PaperBackground("dark_plastic", "Plastic Wrap", Collection.DARK, R.drawable.bg_dark_plastic, true, true),
        PaperBackground("dark_bubble", "Bubble Wrap", Collection.DARK, R.drawable.bg_dark_bubble, true, true),
        PaperBackground("min_lightgrey", "Light Grey Paper", Collection.MINIMAL, R.drawable.bg_min_lightgrey, false),
        PaperBackground("min_halftone", "Halftone", Collection.MINIMAL, R.drawable.bg_min_halftone, false, true),
        PaperBackground("sky_oil", "Oil Clouds", Collection.SKY, R.drawable.bg_sky_oil, true, true),
        PaperBackground("sky_halftone", "Navy Halftone Clouds", Collection.SKY, R.drawable.bg_sky_halftone, true, true),
        PaperBackground("sky_retro", "Retro Sky", Collection.SKY, R.drawable.bg_sky_retro, false, true),
    )
    fun byId(id: String?) = all.firstOrNull { it.id == id }
    fun byCollection() = all.groupBy { it.collection }
}

/** WCAG contrast check used to guarantee readable text on any background. */
object Contrast {
    private fun lin(c: Float) = if (c <= 0.03928f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    fun luminance(c: Color) = 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
    fun ratio(a: Color, b: Color): Float {
        val l1 = luminance(a); val l2 = luminance(b)
        return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
    }
    /** Returns [text] if it reaches 4.5:1 on [bg], otherwise black/white whichever reads better. */
    fun ensure(text: Color, bg: Color): Color {
        if (ratio(text, bg) >= 4.5f) return text
        val dark = Color(0xFF1A1612); val light = Color(0xFFF5F1E8)
        return if (ratio(dark, bg) >= ratio(light, bg)) dark else light
    }
}
