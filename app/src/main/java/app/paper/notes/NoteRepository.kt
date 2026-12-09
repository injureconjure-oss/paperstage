package app.paper.notes

import android.content.Context
import androidx.room.withTransaction
import app.paper.database.*
import app.paper.editor.Snapshot
import app.paper.reminders.Reminders
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.util.UUID

class NoteRepository(private val db: PaperDatabase, private val ctx: Context) {
    private val dao = db.notes()
    private val org = db.org()
    /** Called after any change that widgets may show. */
    var onChanged: (() -> Unit)? = null
    /** Survives ViewModel destruction so the last edit is never lost on close. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private fun changed() { onChanged?.invoke() }
    private fun id() = UUID.randomUUID().toString()

    fun observe(query: String): Flow<List<NoteEntity>> = dao.observe(query.trim())
    fun observeFiltered(q: String, folder: String?, tag: String?) = dao.observeFiltered(q.trim(), folder, tag)

    suspend fun create(): String {
        val now = System.currentTimeMillis(); val nid = id()
        dao.upsert(NoteEntity(id = nid, createdAt = now, updatedAt = now)); return nid
    }
    suspend fun setPinned(id: String, v: Boolean) { dao.setPinned(id, v); changed() }
    suspend fun setFavorite(id: String, v: Boolean) { dao.setFavorite(id, v); changed() }
    suspend fun setArchived(id: String, v: Boolean) { dao.setArchived(id, v); changed() }
    suspend fun setLocked(id: String, v: Boolean) { dao.setLocked(id, v); changed() }
    suspend fun setLabel(id: String, c: Long?) { dao.setLabel(id, c); changed() }
    suspend fun setFolder(id: String, f: String?) { dao.setFolder(id, f); changed() }
    suspend fun trash(id: String) { dao.setTrashed(id, System.currentTimeMillis()); changed() }
    suspend fun restore(id: String) { dao.setTrashed(id, null); dao.setArchived(id, false); changed() }
    fun trashAsync(id: String) { appScope.launch { trash(id) } }

    suspend fun load(id: String): Pair<NoteEntity?, List<BlockEntity>> = Pair(dao.get(id), db.blocks().forNote(id))

    /** Saves content only: organisation fields (folder, tags, pin, lock...) changed elsewhere are never overwritten. */
    suspend fun save(note: NoteEntity, blocks: List<BlockEntity>) {
        db.withTransaction {
            val cur = dao.get(note.id)
            val locked = cur?.locked ?: false
            val merged = (cur ?: note).copy(
                title = note.title, preview = if (locked) "" else note.preview, searchText = if (locked) "" else note.searchText,
                backgroundId = note.backgroundId, hasImages = note.hasImages, hasVideo = note.hasVideo, hasAudio = note.hasAudio,
                hasChecklist = note.hasChecklist, openTasks = note.openTasks, updatedAt = note.updatedAt, styleJson = note.styleJson)
            dao.upsert(merged); db.blocks().deleteFor(note.id); db.blocks().insertAll(blocks)
            val snap = Snapshot.encodeEntities(blocks)
            val hasContent = note.title.isNotBlank() || blocks.any { it.text.isNotBlank() || it.attachmentId != null }
            if (hasContent) {
                val last = org.latestVersion(note.id)
                if (last == null || (note.updatedAt - last.createdAt > 300_000 && last.data != snap)) {
                    org.insertVersion(VersionEntity(id(), note.id, note.updatedAt, note.title, snap)); org.pruneVersions(note.id)
                }
            }
        }
        changed()
    }
    fun saveAsync(note: NoteEntity, blocks: List<BlockEntity>) { appScope.launch { save(note, blocks) } }
    fun addVersionAsync(noteId: String, title: String, data: String) {
        appScope.launch { org.insertVersion(VersionEntity(id(), noteId, System.currentTimeMillis(), title, data)); org.pruneVersions(noteId) }
    }

    suspend fun toggleTask(blockId: String) { db.blocks().toggle(blockId); dao.touchByBlock(blockId, System.currentTimeMillis()); changed() }
    fun addAttachmentAsync(a: AttachmentEntity) { appScope.launch { db.attachments().upsert(a) } }

    // ---- deleting ----
    suspend fun deleteForever(noteId: String) {
        org.remindersFor(noteId).forEach { Reminders.cancel(ctx, it.id); org.deleteReminder(it.id) }
        org.deleteTagsFor(noteId); org.deleteVersionsFor(noteId); db.attachments().deleteForNote(noteId)
        dao.delete(noteId)
        File(ctx.filesDir, "attachments/$noteId").deleteRecursively()
        changed()
    }
    /** Notes stay in the trash for 30 days. */
    suspend fun purgeOldTrash() { dao.trashedBefore(System.currentTimeMillis() - 30L * 86_400_000).forEach { deleteForever(it) } }

    /** Used when the PIN is removed: nothing may stay locked behind a PIN that no longer exists. */
    suspend fun unlockEverything() { dao.unlockAll(); org.publicAllFolders(); changed() }

    // ---- folders ----
    suspend fun saveFolder(f: FolderEntity) {
        val parentHidden = f.parentId?.let { pid -> org.folders().firstOrNull { it.id == pid }?.hidden } == true
        org.upsertFolder(if (parentHidden) f.copy(hidden = true) else f); changed() // подпапка скрытой папки тоже скрыта
    }
    suspend fun setNoteHidden(id: String, v: Boolean) { dao.setHidden(id, v); changed() }
    /** Скрывает или показывает папку вместе со всеми вложенными. */
    suspend fun setFolderHidden(id: String, v: Boolean) {
        val all = org.folders()
        fun sub(x: String): List<String> = listOf(x) + all.filter { it.parentId == x }.flatMap { sub(it.id) }
        org.setFoldersHidden(sub(id), v); changed()
    }
    suspend fun setShowHidden(v: Boolean) { org.setFlag(FlagEntity("showHidden", if (v) 1 else 0)); changed() }
    suspend fun deleteFolder(f: FolderEntity) {
        org.clearFolder(f.id); org.reparent(f.id, f.parentId); org.deleteFolder(f.id); changed()
    }

    // ---- tags ----
    suspend fun toggleTag(noteId: String, tagId: String, on: Boolean) { if (on) org.addNoteTag(NoteTagEntity(noteId, tagId)) else org.removeNoteTag(noteId, tagId) }
    suspend fun addTag(noteId: String, name: String) {
        val n = name.trim().removePrefix("#").take(32); if (n.isEmpty()) return
        val t = org.tagByName(n) ?: TagEntity(id(), n).also { org.upsertTag(it) }
        org.addNoteTag(NoteTagEntity(noteId, t.id))
    }

    // ---- reminders ----
    suspend fun setReminder(noteId: String, at: Long, repeat: String) {
        org.remindersFor(noteId).forEach { Reminders.cancel(ctx, it.id); org.deleteReminder(it.id) }
        val r = ReminderEntity(id(), noteId, at, repeat); org.upsertReminder(r); Reminders.schedule(ctx, r)
    }
    suspend fun clearReminders(noteId: String) { org.remindersFor(noteId).forEach { Reminders.cancel(ctx, it.id); org.deleteReminder(it.id) } }
}
