package app.paper.backgrounds

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import app.paper.R

enum class Collection(val title: String) { BLUE("Blue"), RED("Red"), NATURAL("Natural"), DARK("Dark"), MINIMAL("Minimal"), SKY("Sky"), WINTER("Winter"), SPACE("Space"), COZY("Cozy"), MOTION("Motion"), SCORE("Score") }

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

        PaperBackground("forest_stars", "Green Night Stars", Collection.SPACE, R.drawable.bg_forest_stars, true, true),
        PaperBackground("motion_autumn", "Autumn Blur", Collection.MOTION, R.drawable.bg_motion_autumn, false, true),
        PaperBackground("cozy_plaid_bears", "Plaid Teddy", Collection.COZY, R.drawable.bg_cozy_plaid_bears, true, true),
        PaperBackground("cozy_green_spiral", "Green Spiral", Collection.COZY, R.drawable.bg_cozy_green_spiral, true),
        PaperBackground("winter_snow_blue", "Blue Snow", Collection.WINTER, R.drawable.bg_winter_snow_blue, false),
        PaperBackground("winter_snow_pale", "Pale Snow", Collection.WINTER, R.drawable.bg_winter_snow_pale, false),
        PaperBackground("cozy_plaid_orange", "Blurred Orange Plaid", Collection.COZY, R.drawable.bg_cozy_plaid_orange, false, true),
        PaperBackground("cozy_plaid_burgundy", "Burgundy Plaid", Collection.COZY, R.drawable.bg_cozy_plaid_burgundy, true),
        PaperBackground("winter_snowfall", "Night Snowfall", Collection.WINTER, R.drawable.bg_winter_snowfall, true, true),
        PaperBackground("winter_pine_evening", "Snowy Pine Evening", Collection.WINTER, R.drawable.bg_winter_pine_evening, false),
        PaperBackground("winter_window", "Christmas Window", Collection.WINTER, R.drawable.bg_winter_window, true, true),
        PaperBackground("nat_mountain_paper", "Mountain Paper", Collection.NATURAL, R.drawable.bg_nat_mountain_paper, false),
        PaperBackground("blue_plaster_stars", "Blue Plaster Stars", Collection.BLUE, R.drawable.bg_blue_plaster_stars, false),
        PaperBackground("motion_dune", "Dune Blur", Collection.MOTION, R.drawable.bg_motion_dune, false),
        PaperBackground("cozy_plaid_navy", "Navy Plaid", Collection.COZY, R.drawable.bg_cozy_plaid_navy, true),
        PaperBackground("space_green_stars", "Starry Green", Collection.SPACE, R.drawable.bg_space_green_stars, true, true),
        PaperBackground("cozy_plaid_green", "Green Tartan", Collection.COZY, R.drawable.bg_cozy_plaid_green, true),
        PaperBackground("motion_green_streak", "Green Streak", Collection.MOTION, R.drawable.bg_motion_green_streak, false),
        PaperBackground("space_olive_nebula", "Olive Nebula", Collection.SPACE, R.drawable.bg_space_olive_nebula, true),
        PaperBackground("motion_yellow_meadow", "Yellow Meadow Blur", Collection.MOTION, R.drawable.bg_motion_yellow_meadow, false, true),
        PaperBackground("cozy_xmas_knit", "Christmas Knit", Collection.COZY, R.drawable.bg_cozy_xmas_knit, false, true),
        PaperBackground("blue_cloud_denim", "Blue Cloud Denim", Collection.BLUE, R.drawable.bg_blue_cloud_denim, false),
        PaperBackground("winter_windows", "Windows at Night", Collection.WINTER, R.drawable.bg_winter_windows, true, true),
        PaperBackground("winter_gingerbread", "Gingerbread", Collection.WINTER, R.drawable.bg_winter_gingerbread, true, true),
        PaperBackground("winter_snowflake_paper", "Snowflake Paper", Collection.WINTER, R.drawable.bg_winter_snowflake_paper, false, true),
        PaperBackground("nat_grass_paint", "Grass Paint", Collection.NATURAL, R.drawable.bg_nat_grass_paint, true),
        PaperBackground("sky_film_clouds", "Blue Sky Film", Collection.SKY, R.drawable.bg_sky_film_clouds, false, true),
        PaperBackground("cozy_rainbow_knit", "Rainbow Knit", Collection.COZY, R.drawable.bg_cozy_rainbow_knit, false, true),
        PaperBackground("space_milkyway", "Milky Way", Collection.SPACE, R.drawable.bg_space_milkyway, true, true),
        PaperBackground("motion_warm_forest", "Warm Forest Blur", Collection.MOTION, R.drawable.bg_motion_warm_forest, false, true),
        PaperBackground("winter_snow_glitter", "Snow Glitter", Collection.WINTER, R.drawable.bg_winter_snow_glitter, false, true),
        PaperBackground("motion_golden_grass", "Golden Grass Blur", Collection.MOTION, R.drawable.bg_motion_golden_grass, false),
        PaperBackground("winter_frost", "Frost Crystals", Collection.WINTER, R.drawable.bg_winter_frost, false, true),
        PaperBackground("winter_snowy_pines", "Snowy Pines", Collection.WINTER, R.drawable.bg_winter_snowy_pines, true, true),
        PaperBackground("cozy_patchwork", "Patchwork", Collection.COZY, R.drawable.bg_cozy_patchwork, false, true),
        PaperBackground("space_nebula_star", "Nebula Star", Collection.SPACE, R.drawable.bg_space_nebula_star, true, true),
        PaperBackground("space_blue_nebula", "Blue Nebula", Collection.SPACE, R.drawable.bg_space_blue_nebula, true, true),
        PaperBackground("cozy_stripe_knit", "Striped Knit", Collection.COZY, R.drawable.bg_cozy_stripe_knit, true, true),
        PaperBackground("space_green_sparkle", "Green Sparkles", Collection.SPACE, R.drawable.bg_space_green_sparkle, true, true),
        PaperBackground("cozy_nordic_knit", "Nordic Knit", Collection.COZY, R.drawable.bg_cozy_nordic_knit, false, true),
        PaperBackground("nat_painted_stars", "Painted Stars", Collection.NATURAL, R.drawable.bg_nat_painted_stars, false, true),
        PaperBackground("nat_mountain_frame", "Mountain Frame", Collection.NATURAL, R.drawable.bg_nat_mountain_frame, true, true),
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
