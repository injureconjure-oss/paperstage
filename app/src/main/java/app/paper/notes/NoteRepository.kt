package app.paper.notes

import androidx.room.withTransaction
import app.paper.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class NoteRepository(private val db: PaperDatabase) {
    private val dao = db.notes()
    /** Called after any change that widgets may show. */
    var onChanged: (() -> Unit)? = null
    /** Survives ViewModel destruction so the last edit is never lost on close. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun observe(query: String): Flow<List<NoteEntity>> = dao.observe(query.trim())

    suspend fun create(): String {
        val now = System.currentTimeMillis(); val id = UUID.randomUUID().toString()
        dao.upsert(NoteEntity(id = id, createdAt = now, updatedAt = now)); return id
    }
    suspend fun setPinned(id: String, pinned: Boolean) { dao.setPinned(id, pinned); onChanged?.invoke() }
    suspend fun trash(id: String) { dao.setTrashed(id, System.currentTimeMillis()); onChanged?.invoke() }
    fun trashAsync(id: String) { appScope.launch { trash(id) } }

    suspend fun load(id: String): Pair<NoteEntity?, List<BlockEntity>> = Pair(dao.get(id), db.blocks().forNote(id))

    suspend fun save(note: NoteEntity, blocks: List<BlockEntity>) = db.withTransaction {
        dao.upsert(note); db.blocks().deleteFor(note.id); db.blocks().insertAll(blocks)
    }.also { onChanged?.invoke() }
    fun saveAsync(note: NoteEntity, blocks: List<BlockEntity>) { appScope.launch { save(note, blocks) } }
    suspend fun toggleTask(blockId: String) {
        db.blocks().toggle(blockId); dao.touchByBlock(blockId, System.currentTimeMillis()); onChanged?.invoke()
    }

    fun addAttachmentAsync(a: AttachmentEntity) { appScope.launch { db.attachments().upsert(a) } }
}
