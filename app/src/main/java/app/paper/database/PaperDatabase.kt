package app.paper.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        NoteEntity::class, BlockEntity::class, AttachmentEntity::class, FolderEntity::class,
        TagEntity::class, NoteTagEntity::class, ReminderEntity::class, VersionEntity::class,
        SourceEntity::class, ThoughtEntity::class, FlagEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class PaperDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun blocks(): BlockDao
    abstract fun attachments(): AttachmentDao
    abstract fun org(): OrgDao
    abstract fun thoughts(): ThoughtDao
}

object DbFactory {
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE notes ADD COLUMN styleJson TEXT")
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val sql = listOf(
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
            )
            for (s in sql) db.execSQL(s)
        }
    }

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `thought_sources` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `kind` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `thoughts` (`id` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `text` TEXT NOT NULL, `timeMs` INTEGER, `label` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_thoughts_sourceId` ON `thoughts` (`sourceId`)")
        }
    }

    /** Мысли: ссылка у источника, картинка и связь с заметкой у стикера. */
    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `thought_sources` ADD COLUMN `url` TEXT")
            db.execSQL("ALTER TABLE `thoughts` ADD COLUMN `photo` TEXT")
            db.execSQL("ALTER TABLE `thoughts` ADD COLUMN `noteId` TEXT")
        }
    }

    /** Скрытые заметки и папки + настройка «показывать скрытые». */
    val MIGRATION_5_6: Migration = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `notes` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `folders` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS `app_flags` (`name` TEXT NOT NULL, `value` INTEGER NOT NULL, PRIMARY KEY(`name`))")
        }
    }

    /** Тип заметки: обычная или «личная партитура». */
    val MIGRATION_6_7: Migration = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `notes` ADD COLUMN `kind` TEXT NOT NULL DEFAULT ''")
        }
    }

    fun create(ctx: Context): PaperDatabase =
        Room.databaseBuilder(ctx, PaperDatabase::class.java, "paper.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
            .build()
}
