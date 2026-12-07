package app.paper.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("""SELECT * FROM notes WHERE trashedAt IS NULL AND archived = 0
              AND (:q = '' OR title LIKE '%' || :q || '%' OR searchText LIKE '%' || :q || '%')
              ORDER BY pinned DESC, updatedAt DESC""")
    fun observe(q: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id") suspend fun get(id: String): NoteEntity?
    @Upsert suspend fun upsert(note: NoteEntity)
    @Query("UPDATE notes SET pinned = :pinned WHERE id = :id") suspend fun setPinned(id: String, pinned: Boolean)
    @Query("UPDATE notes SET trashedAt = :t WHERE id = :id") suspend fun setTrashed(id: String, t: Long?)
    @Query("UPDATE notes SET updatedAt = :t WHERE id = (SELECT noteId FROM blocks WHERE id = :bid)") suspend fun touchByBlock(bid: String, t: Long)
}

@Dao
interface BlockDao {
    @Query("SELECT * FROM blocks WHERE noteId = :id ORDER BY position") suspend fun forNote(id: String): List<BlockEntity>
    @Query("DELETE FROM blocks WHERE noteId = :id") suspend fun deleteFor(id: String)
    @Insert suspend fun insertAll(b: List<BlockEntity>)
    @Query("UPDATE blocks SET checked = 1 - checked WHERE id = :id") suspend fun toggle(id: String)
    @Query("""SELECT b.id AS id, b.noteId AS noteId, b.text AS text, b.checked AS checked, n.title AS title
              FROM blocks b JOIN notes n ON n.id = b.noteId
              WHERE b.type = 'CHECK' AND b.text != '' AND n.trashedAt IS NULL AND n.archived = 0
              ORDER BY b.checked ASC, n.updatedAt DESC, b.position ASC LIMIT :limit""")
    suspend fun tasks(limit: Int): List<TaskRow>
    @Query("""SELECT b.id AS id, b.noteId AS noteId, b.text AS text, b.checked AS checked, n.title AS title
              FROM blocks b JOIN notes n ON n.id = b.noteId
              WHERE b.type = 'CHECK' AND b.text != '' AND n.trashedAt IS NULL AND n.archived = 0
              ORDER BY b.checked ASC, n.updatedAt DESC, b.position ASC LIMIT :limit""")
    fun observeTasks(limit: Int): Flow<List<TaskRow>>
}

@Dao
interface AttachmentDao {
    @Upsert suspend fun upsert(a: AttachmentEntity)
    @Query("SELECT * FROM attachments WHERE id = :id") suspend fun get(id: String): AttachmentEntity?
    @Query("""SELECT a.* FROM attachments a JOIN notes n ON n.id = a.noteId
              WHERE n.trashedAt IS NULL AND EXISTS (SELECT 1 FROM blocks b WHERE b.attachmentId = a.id)
              ORDER BY a.createdAt DESC""")
    fun observeAll(): Flow<List<AttachmentEntity>>
}

data class TaskRow(val id: String, val noteId: String, val text: String, val checked: Boolean, val title: String)
