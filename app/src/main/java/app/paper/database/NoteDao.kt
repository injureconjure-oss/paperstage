package app.paper.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("""SELECT * FROM notes n WHERE n.trashedAt IS NULL AND ${Vis.N} AND n.archived = 0 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1))
              AND (:q = '' OR n.title LIKE '%' || :q || '%' OR n.searchText LIKE '%' || :q || '%')
              ORDER BY n.pinned DESC, n.updatedAt DESC""")
    fun observe(q: String): Flow<List<NoteEntity>>

    /** folderId == null shows everything outside private folders; a folder id shows that folder (even a private one). */
    @Query("""SELECT * FROM notes n WHERE n.trashedAt IS NULL AND ${Vis.N} AND n.archived = 0
              AND (:q = '' OR n.title LIKE '%' || :q || '%' OR n.searchText LIKE '%' || :q || '%')
              AND (:folderId IS NULL OR n.folderId = :folderId)
              AND (:folderId IS NOT NULL OR (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1)))
              AND (:tagId IS NULL OR n.id IN (SELECT noteId FROM note_tags WHERE tagId = :tagId))
              ORDER BY n.pinned DESC, n.updatedAt DESC""")
    fun observeFiltered(q: String, folderId: String?, tagId: String?): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id") fun observeOne(id: String): Flow<NoteEntity?>
    @Query("SELECT * FROM notes WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC") fun observeTrashed(): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes n WHERE n.trashedAt IS NULL AND ${Vis.N} AND n.archived = 1 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1)) ORDER BY n.updatedAt DESC") fun observeArchived(): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes n WHERE n.trashedAt IS NULL AND ${Vis.N} AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1)) ORDER BY n.createdAt DESC") fun observeCalendar(): Flow<List<NoteEntity>>
    @Query("SELECT id FROM notes WHERE trashedAt IS NOT NULL AND trashedAt < :cutoff") suspend fun trashedBefore(cutoff: Long): List<String>
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun get(id: String): NoteEntity?
    @Query("SELECT * FROM notes WHERE folderId = :f AND trashedAt IS NULL ORDER BY createdAt") suspend fun inFolder(f: String): List<NoteEntity>

    @Upsert suspend fun upsert(note: NoteEntity)
    @Query("UPDATE notes SET hidden = :v WHERE id = :id") suspend fun setHidden(id: String, v: Boolean)
    @Query("DELETE FROM notes WHERE id = :id") suspend fun delete(id: String)
    @Query("UPDATE notes SET pinned = :v WHERE id = :id") suspend fun setPinned(id: String, v: Boolean)
    @Query("UPDATE notes SET favorite = :v WHERE id = :id") suspend fun setFavorite(id: String, v: Boolean)
    @Query("UPDATE notes SET archived = :v WHERE id = :id") suspend fun setArchived(id: String, v: Boolean)
    @Query("UPDATE notes SET locked = :v, preview = CASE WHEN :v THEN '' ELSE preview END, searchText = CASE WHEN :v THEN '' ELSE searchText END WHERE id = :id") suspend fun setLocked(id: String, v: Boolean)
    @Query("UPDATE notes SET labelColor = :c WHERE id = :id") suspend fun setLabel(id: String, c: Long?)
    @Query("UPDATE notes SET folderId = :f WHERE id = :id") suspend fun setFolder(id: String, f: String?)
    @Query("UPDATE notes SET locked = 0") suspend fun unlockAll()
    @Query("UPDATE notes SET trashedAt = :t WHERE id = :id") suspend fun setTrashed(id: String, t: Long?)
    @Query("UPDATE notes SET updatedAt = :t WHERE id = (SELECT noteId FROM blocks WHERE id = :bid)") suspend fun touchByBlock(bid: String, t: Long)
}

@Dao
interface BlockDao {
    @Query("SELECT * FROM blocks WHERE noteId = :id ORDER BY position") suspend fun forNote(id: String): List<BlockEntity>
    /** Живой список блоков заметки: обновляется, когда в неё добавили аудио или видео. */
    @Query("SELECT * FROM blocks WHERE noteId = :id ORDER BY position") fun observeFor(id: String): Flow<List<BlockEntity>>
    @Query("DELETE FROM blocks WHERE noteId = :id") suspend fun deleteFor(id: String)
    @Insert suspend fun insertAll(b: List<BlockEntity>)
    @Query("UPDATE blocks SET checked = 1 - checked WHERE id = :id") suspend fun toggle(id: String)
    @Query("""SELECT b.id AS id, b.noteId AS noteId, b.text AS text, b.checked AS checked, n.title AS title
              FROM blocks b JOIN notes n ON n.id = b.noteId
              WHERE b.type = 'CHECK' AND b.text != '' AND n.trashedAt IS NULL AND ${Vis.N} AND n.archived = 0 AND n.locked = 0 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1))
              ORDER BY b.checked ASC, n.updatedAt DESC, b.position ASC LIMIT :limit""")
    suspend fun tasks(limit: Int): List<TaskRow>
    @Query("""SELECT b.id AS id, b.noteId AS noteId, b.text AS text, b.checked AS checked, n.title AS title
              FROM blocks b JOIN notes n ON n.id = b.noteId
              WHERE b.type = 'CHECK' AND b.text != '' AND n.trashedAt IS NULL AND ${Vis.N} AND n.archived = 0 AND n.locked = 0 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1))
              ORDER BY b.checked ASC, n.updatedAt DESC, b.position ASC LIMIT :limit""")
    fun observeTasks(limit: Int): Flow<List<TaskRow>>

    @Query("""SELECT b.id AS id, b.noteId AS noteId, b.text AS text, n.title AS title, n.folderId AS folderId, n.updatedAt AS updatedAt
              FROM blocks b JOIN notes n ON n.id = b.noteId
              WHERE b.type = 'LINK' AND b.text != '' AND n.trashedAt IS NULL AND ${Vis.N} AND n.archived = 0 AND n.locked = 0 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1))
              ORDER BY n.updatedAt DESC, b.position ASC""")
    fun observeLinks(): Flow<List<LinkRow>>

    @Query("""SELECT b.id AS id, b.noteId AS noteId, b.text AS text, n.title AS title, n.folderId AS folderId, n.updatedAt AS updatedAt
              FROM blocks b JOIN notes n ON n.id = b.noteId
              WHERE b.type = 'LINK' AND b.text != '' AND n.trashedAt IS NULL AND ${Vis.N} AND n.archived = 0 AND n.locked = 0 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1))
              ORDER BY n.updatedAt DESC, b.position ASC""")
    suspend fun links(): List<LinkRow>
}

/** Ссылка из заметки (блок LINK) вместе с заметкой, где она лежит. */
data class LinkRow(val id: String, val noteId: String, val text: String, val title: String, val folderId: String?, val updatedAt: Long)

@Dao
interface AttachmentDao {
    @Upsert suspend fun upsert(a: AttachmentEntity)
    @Query("SELECT * FROM attachments WHERE id = :id") suspend fun get(id: String): AttachmentEntity?
    @Query("DELETE FROM attachments WHERE noteId = :id") suspend fun deleteForNote(id: String)
    @Query("""SELECT a.* FROM attachments a JOIN notes n ON n.id = a.noteId
              WHERE n.trashedAt IS NULL AND ${Vis.N} AND n.locked = 0 AND (n.folderId IS NULL OR n.folderId NOT IN (SELECT id FROM folders WHERE isPrivate = 1))
              AND EXISTS (SELECT 1 FROM blocks b WHERE b.attachmentId = a.id)
              ORDER BY a.createdAt DESC""")
    fun observeAll(): Flow<List<AttachmentEntity>>
}

data class TaskRow(val id: String, val noteId: String, val text: String, val checked: Boolean, val title: String)
