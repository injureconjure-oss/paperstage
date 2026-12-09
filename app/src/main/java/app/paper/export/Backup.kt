package app.paper.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import androidx.work.*
import app.paper.PaperApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

/** Full local backup: a consistent copy of the database plus every attachment, as one ZIP. */
object Backup {
    private const val DB = "paper.db"

    private fun snapshotDb(ctx: Context): File {
        val app = ctx.applicationContext as PaperApp
        val tmp = File(ctx.cacheDir, "backup_$DB").also { it.delete() }
        val sdb = app.db.openHelper.writableDatabase
        try { sdb.execSQL("VACUUM INTO '${tmp.path}'") }
        catch (e: Exception) {
            sdb.query("PRAGMA wal_checkpoint(FULL)").close()
            ctx.getDatabasePath(DB).copyTo(tmp, overwrite = true)
        }
        return tmp
    }

    suspend fun write(ctx: Context, out: OutputStream) = withContext(Dispatchers.IO) {
        val db = snapshotDb(ctx)
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("meta.txt")); z.write("paper-backup-1".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry(DB)); db.inputStream().use { it.copyTo(z) }; z.closeEntry()
            val root = File(ctx.filesDir, "attachments")
            root.walkTopDown().filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry("attachments/" + f.relativeTo(root).path)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            val troot = File(ctx.filesDir, "thoughts")
            troot.walkTopDown().filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry("thoughts/" + f.relativeTo(troot).path)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            val sroot = File(ctx.filesDir, "stickers")
            sroot.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { f ->
                z.putNextEntry(ZipEntry("stickers/" + f.relativeTo(sroot).path)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
        db.delete()
    }

    /** Replaces the database and attachments with the backup, then stops the app so it restarts clean. */
    suspend fun restore(ctx: Context, input: InputStream): Boolean = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext as PaperApp
        val dbTmp = File(ctx.cacheDir, "restore_$DB").also { it.delete() }
        var hasDb = false
        val files = ArrayList<Pair<String, File>>()
        val thoughtFiles = ArrayList<Pair<String, File>>()
        val stickerFiles = ArrayList<Pair<String, File>>()
        ZipInputStream(input).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (e.name == DB) { dbTmp.outputStream().use { z.copyTo(it) }; hasDb = true }
                else if (e.name.startsWith("stickers/") && !e.isDirectory && !e.name.contains("..")) {
                    val t = File(ctx.cacheDir, "restore_att/" + e.name).apply { parentFile?.mkdirs() }
                    t.outputStream().use { z.copyTo(it) }; stickerFiles.add(e.name.removePrefix("stickers/") to t)
                }
                else if (e.name.startsWith("thoughts/") && !e.isDirectory && !e.name.contains("..")) {
                    val t = File(ctx.cacheDir, "restore_att/" + e.name).apply { parentFile?.mkdirs() }
                    t.outputStream().use { z.copyTo(it) }; thoughtFiles.add(e.name.removePrefix("thoughts/") to t)
                }
                else if (e.name.startsWith("attachments/") && !e.isDirectory && !e.name.contains("..")) {
                    val t = File(ctx.cacheDir, "restore_att/" + e.name.removePrefix("attachments/")).apply { parentFile?.mkdirs() }
                    t.outputStream().use { z.copyTo(it) }; files.add(e.name.removePrefix("attachments/") to t)
                }
                e = z.nextEntry
            }
        }
        if (!hasDb) return@withContext false
        app.db.close()
        val dbFile = ctx.getDatabasePath(DB)
        File(dbFile.path + "-wal").delete(); File(dbFile.path + "-shm").delete()
        dbTmp.copyTo(dbFile, overwrite = true)
        val root = File(ctx.filesDir, "attachments")
        files.forEach { (rel, t) -> t.copyTo(File(root, rel).apply { parentFile?.mkdirs() }, overwrite = true) }
        val troot = File(ctx.filesDir, "thoughts")
        thoughtFiles.forEach { (rel, t) -> t.copyTo(File(troot, rel).apply { parentFile?.mkdirs() }, overwrite = true) }
        if (stickerFiles.isNotEmpty()) {
            val sroot = File(ctx.filesDir, "stickers")
            stickerFiles.forEach { (rel, t) -> t.copyTo(File(sroot, rel).apply { parentFile?.mkdirs() }, overwrite = true) }
        }
        File(ctx.cacheDir, "restore_att").deleteRecursively(); dbTmp.delete()
        true
    }

    fun restartApp() { exitProcess(0) }

    // ---- automatic backups into a user-chosen folder ----
    private fun prefs(c: Context) = c.getSharedPreferences("backup", Context.MODE_PRIVATE)
    fun folder(c: Context): Uri? = prefs(c).getString("tree", null)?.let { Uri.parse(it) }
    fun setFolder(c: Context, u: Uri) { prefs(c).edit().putString("tree", u.toString()).apply() }
    fun autoEnabled(c: Context) = prefs(c).getBoolean("auto", false)

    fun setAuto(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("auto", on).apply()
        val wm = WorkManager.getInstance(c)
        if (on) wm.enqueueUniquePeriodicWork("auto_backup", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS).setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build()).build())
        else wm.cancelUniqueWork("auto_backup")
    }

    /** Writes a timestamped ZIP into the chosen folder and keeps the 7 newest. Returns the file name or null. */
    suspend fun writeToFolder(ctx: Context): String? {
        val tree = folder(ctx) ?: return null
        val dir = DocumentFile.fromTreeUri(ctx, tree) ?: return null
        val name = "paper-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".zip"
        val f = dir.createFile("application/zip", name) ?: return null
        ctx.contentResolver.openOutputStream(f.uri)?.use { write(ctx, it) } ?: return null
        dir.listFiles().filter { it.name?.startsWith("paper-backup-") == true }.sortedByDescending { it.name }.drop(7).forEach { it.delete() }
        return name
    }
}

class BackupWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = try { if (Backup.writeToFolder(applicationContext) != null) Result.success() else Result.failure() } catch (e: Exception) { Result.retry() }
}
