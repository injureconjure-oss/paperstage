package app.paper.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Something the person listens to / watches / reads: a song, a film, a book... kind: SONG, MOVIE, BOOK, OTHER. */
@Entity(tableName = "thought_sources")
data class SourceEntity(@PrimaryKey val id: String, val title: String, val kind: String, val createdAt: Long, val updatedAt: Long, val url: String? = null)

/** A "sticker": a short thought tied to a moment (timeMs) or a place (label, e.g. "стр. 42"). */
@Entity(tableName = "thoughts", indices = [Index("sourceId")])
data class ThoughtEntity(
    @PrimaryKey val id: String, val sourceId: String, val text: String,
    val timeMs: Long? = null, val label: String = "", val createdAt: Long,
    /** имя файла картинки в filesDir/thoughts (скриншот, фото страницы) */
    val photo: String? = null,
    /** связь с обычной заметкой */
    val noteId: String? = null
)

data class SourceRow(val id: String, val title: String, val kind: String, val updatedAt: Long, val cnt: Int, val url: String?)

@Dao
interface ThoughtDao {
    @Query("""SELECT s.id AS id, s.title AS title, s.kind AS kind, s.updatedAt AS updatedAt,
              (SELECT COUNT(*) FROM thoughts t WHERE t.sourceId = s.id) AS cnt, s.url AS url
              FROM thought_sources s ORDER BY s.updatedAt DESC""")
    fun observeSources(): Flow<List<SourceRow>>

    @Query("SELECT * FROM thought_sources WHERE id = :id") fun observeSource(id: String): Flow<SourceEntity?>

    @Query("SELECT * FROM thoughts WHERE sourceId = :sid ORDER BY CASE WHEN timeMs IS NULL THEN 1 ELSE 0 END, timeMs, createdAt")
    fun observeThoughts(sid: String): Flow<List<ThoughtEntity>>

    @Query("SELECT * FROM thoughts ORDER BY createdAt DESC") fun observeAll(): Flow<List<ThoughtEntity>>

    @Upsert suspend fun upsertSource(s: SourceEntity)
    @Upsert suspend fun upsertThought(t: ThoughtEntity)
    @Query("DELETE FROM thoughts WHERE id = :id") suspend fun deleteThought(id: String)
    @Query("DELETE FROM thoughts WHERE sourceId = :sid") suspend fun deleteThoughtsOf(sid: String)
    @Query("DELETE FROM thought_sources WHERE id = :id") suspend fun deleteSource(id: String)
    @Query("UPDATE thought_sources SET updatedAt = :t WHERE id = :id") suspend fun touchSource(id: String, t: Long)
    @Query("SELECT * FROM thought_sources WHERE title = :t COLLATE NOCASE LIMIT 1") suspend fun sourceByTitle(t: String): SourceEntity?
    @Query("SELECT * FROM thought_sources ORDER BY updatedAt DESC LIMIT :n") suspend fun recentSources(n: Int): List<SourceEntity>
    @Query("SELECT photo FROM thoughts WHERE sourceId = :sid AND photo IS NOT NULL") suspend fun photosOf(sid: String): List<String>
    @Query("SELECT photo FROM thoughts WHERE id = :id") suspend fun photoOf(id: String): String?
    @Query("SELECT * FROM thoughts WHERE id = :id") suspend fun thoughtById(id: String): ThoughtEntity?
    @Query("SELECT * FROM thought_sources WHERE id = :id") suspend fun sourceById(id: String): SourceEntity?
}
