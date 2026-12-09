package app.paper.database

import androidx.room.*

/** Content lives in [BlockEntity] rows; Note holds metadata + a plain-text preview for fast list/search. */
@Entity(tableName = "notes", indices = [Index("updatedAt"), Index("folderId")])
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String = "",
    val preview: String = "",
    val searchText: String = "",
    val backgroundId: String? = null,
    val textColor: Long? = null,
    val folderId: String? = null,
    val pinned: Boolean = false,
    val favorite: Boolean = false,
    val archived: Boolean = false,
    val trashedAt: Long? = null,
    val hasImages: Boolean = false,
    val hasVideo: Boolean = false,
    val hasAudio: Boolean = false,
    val hasChecklist: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val styleJson: String? = null,
    val locked: Boolean = false,
    val labelColor: Long? = null,
    val openTasks: Int = 0,
    val hidden: Boolean = false,
    /** "" = обычная заметка, "score" = личная партитура. */
    val kind: String = "",
)

/** Structured document block. type: PARAGRAPH, HEADING, CHECK, BULLET, NUMBER, QUOTE, DIVIDER, IMAGE, VIDEO, AUDIO, FILE, TABLE */
@Entity(tableName = "blocks", foreignKeys = [ForeignKey(entity = NoteEntity::class, parentColumns = ["id"], childColumns = ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId", "position")])
data class BlockEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val position: Int,
    val type: String,
    val text: String = "",
    val spansJson: String = "[]",
    val attachmentId: String? = null,
    val checked: Boolean = false,
)

/** Stable attachment id; file name on disk is derived from id, never from user-facing name. */
@Entity(tableName = "attachments", indices = [Index("noteId")])
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val kind: String,
    val displayName: String,
    val mime: String,
    val relativePath: String,
    val thumbPath: String? = null,
    val sizeBytes: Long = 0,
    val durationMs: Long? = null,
    val createdAt: Long,
)
