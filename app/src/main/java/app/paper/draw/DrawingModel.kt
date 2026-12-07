package app.paper.draw

enum class Tool(val title: String) {
    PENCIL("Карандаш"), PEN("Перьевая ручка"), BALLPOINT("Шариковая"), MARKER("Фломастер"),
    HIGHLIGHTER("Маркер"), BRUSH("Кисть"), CHARCOAL("Уголь"), ERASER("Ластик")
}

/** p < 0 means "no real pressure data" (finger): pressure is derived from speed. */
data class Pt(val x: Float, val y: Float, val p: Float, val t: Long)

/** Strokes are stored as vectors (points + brush) and re-rendered deterministically via [seed]. */
data class Stroke(val tool: Tool, val color: Int, val size: Float, val seed: Long, val pts: List<Pt>)
