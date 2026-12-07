package app.paper.database

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [NoteEntity::class, BlockEntity::class, AttachmentEntity::class], version = 2, exportSchema = false)
abstract class PaperDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun blocks(): BlockDao
    abstract fun attachments(): AttachmentDao
    companion object {
        fun create(ctx: Context) = Room.databaseBuilder(ctx, PaperDatabase::class.java, "paper.db")
            .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING).addMigrations(MIGRATION_1_2).build()
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("ALTER TABLE notes ADD COLUMN styleJson TEXT") }
        }
    }
}
