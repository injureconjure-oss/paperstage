package app.paper.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "folders")
data class FolderEntity(@PrimaryKey val id: String, val name: String, val parentId: String? = null,
                        val color: Long? = null, val isPrivate: Boolean = false, val createdAt: Long,
                        val hidden: Boolean = false)

@Entity(tableName = "tags")
data class TagEntity(@PrimaryKey val id: String, val name: String)

@Entity(tableName = "note_tags", primaryKeys = ["noteId", "tagId"], indices = [Index("tagId")])
data class NoteTagEntity(val noteId: String, val tagId: String)

/** repeatMode: NONE, DAILY, WEEKLY, MONTHLY */
@Entity(tableName = "reminders", indices = [Index("noteId")])
data class ReminderEntity(@PrimaryKey val id: String, val noteId: String, val fireAt: Long, val repeatMode: String = "NONE")

@Entity(tableName = "versions", indices = [Index("noteId")])
data class VersionEntity(@PrimaryKey val id: String, val noteId: String, val createdAt: Long, val title: String, val data: String)

@Dao
interface OrgDao {
    @Query("SELECT * FROM folders f WHERE f.hidden = 0 OR EXISTS (SELECT 1 FROM app_flags WHERE name = 'showHidden' AND value = 1) ORDER BY f.name") fun observeFolders(): Flow<List<FolderEntity>>
    @Query("SELECT * FROM folders") suspend fun folders(): List<FolderEntity>
    @Upsert suspend fun upsertFolder(f: FolderEntity)
    @Query("UPDATE folders SET hidden = :v WHERE id IN (:ids)") suspend fun setFoldersHidden(ids: List<String>, v: Boolean)
    @Query("SELECT value FROM app_flags WHERE name = 'showHidden'") fun observeShowHidden(): Flow<Int?>
    @Upsert suspend fun setFlag(f: FlagEntity)
    @Query("UPDATE folders SET isPrivate = 0") suspend fun publicAllFolders()
    @Query("DELETE FROM folders WHERE id = :id") suspend fun deleteFolder(id: String)
    @Query("UPDATE notes SET folderId = NULL WHERE folderId = :id") suspend fun clearFolder(id: String)
    @Query("UPDATE folders SET parentId = :parent WHERE parentId = :id") suspend fun reparent(id: String, parent: String?)

    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE") fun observeTags(): Flow<List<TagEntity>>
    @Query("SELECT * FROM tags WHERE name = :name COLLATE NOCASE LIMIT 1") suspend fun tagByName(name: String): TagEntity?
    @Upsert suspend fun upsertTag(t: TagEntity)
    @Query("SELECT tagId FROM note_tags WHERE noteId = :noteId") fun observeNoteTagIds(noteId: String): Flow<List<String>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addNoteTag(x: NoteTagEntity)
    @Query("DELETE FROM note_tags WHERE noteId = :n AND tagId = :t") suspend fun removeNoteTag(n: String, t: String)
    @Query("DELETE FROM note_tags WHERE noteId = :n") suspend fun deleteTagsFor(n: String)

    @Upsert suspend fun upsertReminder(r: ReminderEntity)
    @Query("SELECT * FROM reminders WHERE noteId = :n") fun observeReminders(n: String): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM reminders ORDER BY fireAt") fun observeAllReminders(): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM reminders") suspend fun allReminders(): List<ReminderEntity>
    @Query("SELECT * FROM reminders WHERE noteId = :n") suspend fun remindersFor(n: String): List<ReminderEntity>
    @Query("SELECT * FROM reminders WHERE id = :id") suspend fun reminder(id: String): ReminderEntity?
    @Query("DELETE FROM reminders WHERE id = :id") suspend fun deleteReminder(id: String)

    @Insert suspend fun insertVersion(v: VersionEntity)
    @Query("SELECT * FROM versions WHERE noteId = :n ORDER BY createdAt DESC LIMIT 1") suspend fun latestVersion(n: String): VersionEntity?
    @Query("SELECT * FROM versions WHERE noteId = :n ORDER BY createdAt DESC") fun observeVersions(n: String): Flow<List<VersionEntity>>
    @Query("DELETE FROM versions WHERE noteId = :n AND id NOT IN (SELECT id FROM versions WHERE noteId = :n ORDER BY createdAt DESC LIMIT 30)") suspend fun pruneVersions(n: String)
    @Query("DELETE FROM versions WHERE noteId = :n") suspend fun deleteVersionsFor(n: String)
}
