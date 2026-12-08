package app.paper.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Простые настройки в базе (чтобы списки сами обновлялись при переключении). name = "showHidden", value = 0 или 1. */
@Entity(tableName = "app_flags")
data class FlagEntity(@PrimaryKey val name: String, val value: Int)

/** Условие видимости для запросов с заметками `notes n`: скрытая заметка или заметка в скрытой папке видна, только если включён показ скрытых. */
object Vis {
    const val N = "((n.hidden = 0 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE hidden = 1))) OR EXISTS (SELECT 1 FROM app_flags WHERE name = 'showHidden' AND value = 1))"
}
