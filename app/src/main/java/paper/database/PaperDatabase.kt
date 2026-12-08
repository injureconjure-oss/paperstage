package app.paper.database

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [NoteEntity::class, BlockEntity::class, AttachmentEntity::class, FolderEntity::class, TagEntity::class, NoteTagEntity::class, ReminderEntity::class, VersionEntity::class], version = 3, exportSchema = false)
abstract class PaperDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun blocks(): BlockDao
    abstract fun attachments(): AttachmentDao
    abstract fun org(): OrgDao
    companion object {
        fun create(ctx: Context) = Room.databaseBuilder(ctx, PaperDatabase::class.java, "paper.db")
            .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "CREATE TABLE IF NOT EXISTS `folders` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `parentId` TEXT, `color` INTEGER, `isPrivate` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `tags` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE TABLE IF NOT EXISTS `note_tags` (`noteId` TEXT NOT NULL, `tagId` TEXT NOT NULL, PRIMARY KEY(`noteId`, `tagId`))",
                    "CREATE INDEX IF NOT EXISTS `index_note_tags_tagId` ON `note_tags` (`tagId`)",
                    "CREATE TABLE IF NOT EXISTS `reminders` (`id` TEXT NOT NULL, `noteId` TEXT NOT NULL, `fireAt` INTEGER NOT NULL, `repeatMode` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_reminders_noteId` ON `reminders` (`noteId`)",
                    "CREATE TABLE IF NOT EXISTS `versions` (`id` TEXT NOT NULL, `noteId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `title` TEXT NOT NULL, `data` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    "CREATE INDEX IF NOT EXISTS `index_versions_noteId` ON `versions` (`noteId`)",
                    "ALTER TABLE `notes` ADD COLUMN `locked` INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE `notes` ADD COLUMN `labelColor` INTEGER",
                    "ALTER TABLE `notes` ADD COLUMN `openTasks` INTEGER NOT NULL DEFAULT 0"
                ).forEach { db.execSQL(it) }
            }
        }
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("ALTER TABLE notes ADD COLUMN styleJson TEXT") }
        }
    }
}
