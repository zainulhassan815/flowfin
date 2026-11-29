package com.flowfin.core.data

import android.content.Context
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.flowfin.core.database.DATABASE_NAME
import com.flowfin.core.database.FlowFinDatabase
import com.flowfin.core.domain.error.BackupError
import com.flowfin.core.model.BackupSummary
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/*
 * A backup is a zip: `manifest.json` and `vessel.db`, a single-file copy of the
 * database. A copy of the file rather than rows written out as JSON, so a restore is
 * exactly what was saved and a new table needs nothing here. Receipt files join the
 * zip when they exist (FLO-88); `format` is what tells an older reader it can't
 * handle what a newer one wrote.
 *
 * Restore files live in `files/backup/`: `incoming.db` is scratch for the file being
 * read and checked, `pending.db` is armed for the next start, and `previous.db` is
 * what the last restore replaced, kept so the restore can be undone.
 */

internal const val DB_ENTRY = "vessel.db"
internal const val MANIFEST_ENTRY = "manifest.json"
internal const val FORMAT = 1
internal const val BACKUP_DIR = "backup"
internal const val INCOMING = "incoming.db"
internal const val PENDING = "pending.db"
internal const val PREVIOUS = "previous.db"
private const val MANIFEST_MAX_BYTES = 4 * 1024

internal data class Manifest(val format: Int, val createdAt: Instant) {

  fun toJson(): String = buildJsonObject {
    put("format", format)
    put("createdAt", createdAt.toString())
  }.toString()

  companion object {
    fun parse(text: String): Manifest {
      val o = Json.parseToJsonElement(text).jsonObject
      return Manifest(
        format = o.getValue("format").jsonPrimitive.int,
        createdAt = Instant.parse(o.getValue("createdAt").jsonPrimitive.content),
      )
    }
  }
}

/**
 * Puts an armed restore in place. Runs at startup before anything opens the
 * database, so the file is closed and nothing races the swap.
 */
fun applyPendingRestore(context: Context) =
  applyPendingRestore(context.getDatabasePath(DATABASE_NAME), File(context.filesDir, BACKUP_DIR))

internal fun applyPendingRestore(dbFile: File, backupDir: File) {
  val pending = File(backupDir, PENDING)
  if (!pending.exists()) return
  // The live file's WAL belongs to the live file: left next to the restored one,
  // SQLite would replay it onto pages it doesn't describe. Deleted first, so a crash
  // between the two steps re-runs the move rather than leaving a stray WAL. What the
  // WAL held is already in `previous.db`.
  File(dbFile.path + "-wal").delete()
  File(dbFile.path + "-shm").delete()
  dbFile.parentFile?.mkdirs()
  move(pending, dbFile)
}

/**
 * A consistent single-file copy of the live database, written to [work].
 *
 * The live file and its WAL are copied as a pair inside a write transaction:
 * holding the write lock keeps every other writer out, and with no commit there's
 * no checkpoint, so neither file changes during the copy. The copy is then opened
 * on its own and folded into one file. `VACUUM INTO` would do this in one statement
 * but needs SQLite 3.27, which Android ships from API 30, and minSdk is 26.
 */
internal fun snapshot(live: FlowFinDatabase, liveFile: File, work: File, open: (File) -> SqlDriver): File {
  work.deleteRecursively()
  work.mkdirs()
  val copy = File(work, DB_ENTRY)
  live.transaction {
    live.schemaMetaQueries.lockForWrite()
    liveFile.copyTo(copy)
    val wal = File(liveFile.path + "-wal")
    if (wal.exists()) wal.copyTo(File(copy.path + "-wal"))
  }
  open(copy).use { driver ->
    driver.first("PRAGMA wal_checkpoint(TRUNCATE)") { }
    driver.first("PRAGMA journal_mode = DELETE") { }
  }
  return copy
}

/** Zips [db] with its [manifest] into [out], and closes it. */
internal fun writeBackup(db: File, manifest: Manifest, out: OutputStream) {
  ZipOutputStream(out.buffered()).use { zip ->
    zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
    zip.write(manifest.toJson().encodeToByteArray())
    zip.closeEntry()
    zip.putNextEntry(ZipEntry(DB_ENTRY))
    db.inputStream().use { it.copyTo(zip) }
    zip.closeEntry()
  }
}

/**
 * Unpacks the database in [input] to [dest] and returns the manifest, or null if
 * this isn't a Vessel backup. Entry names are matched, never used as paths, so a
 * crafted zip can't write anywhere but [dest].
 */
internal fun readBackup(input: InputStream, dest: File): Manifest? {
  var manifest: Manifest? = null
  var hasDb = false
  ZipInputStream(input.buffered()).use { zip ->
    generateSequence { zip.nextEntry }.forEach { entry ->
      when (entry.name) {
        // Read to a cap, never whole: a crafted entry can inflate to any size.
        MANIFEST_ENTRY -> manifest = zip.readAtMost(MANIFEST_MAX_BYTES)
          ?.let { runCatching { Manifest.parse(it.decodeToString()) }.getOrNull() }
        DB_ENTRY -> {
          dest.outputStream().use { zip.copyTo(it) }
          hasDb = true
        }
      }
    }
  }
  return manifest?.takeIf { hasDb }
}

/** The rest of the current entry, or null if it's longer than [limit] bytes.
 *  (`InputStream.readNBytes` would do this but needs API 33.) */
private fun InputStream.readAtMost(limit: Int): ByteArray? {
  val buffer = ByteArray(limit + 1)
  var read = 0
  while (read < buffer.size) {
    val count = read(buffer, read, buffer.size - read)
    if (count < 0) break
    read += count
  }
  return buffer.copyOf(read).takeIf { read <= limit }
}

/**
 * Checks [file] is a sound Vessel database this build can open, and summarises it
 * as a backup made at [createdAt]. The version is read from the file header before SQLite opens it: opening
 * through the app's own helper would migrate an older file (wanted) but refuse a
 * newer one with nothing more useful than an exception.
 */
internal fun checkDatabase(file: File, createdAt: Instant, open: (File) -> SqlDriver): Either<BackupError, BackupSummary> {
  val version = userVersion(file) ?: return BackupError.NotABackup.left()
  if (version < 1) return BackupError.NotABackup.left()
  if (version > FlowFinDatabase.Schema.version) return BackupError.FromNewerVersion.left()
  return try {
    open(file).use { driver ->
      val isOurs = driver.first("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'transactions'") { true }
      when {
        isOurs != true -> BackupError.NotABackup.left()
        driver.first("PRAGMA integrity_check") { it.getString(0) } != "ok" -> BackupError.Damaged.left()
        driver.first("PRAGMA foreign_key_check") { true } != null -> BackupError.Damaged.left()
        else -> BackupSummary(
          createdAt = createdAt,
          accounts = driver.first("SELECT count(*) FROM accounts") { it.getLong(0)!! }!!,
          transactions = driver.first("SELECT count(*) FROM transactions") { it.getLong(0)!! }!!,
        ).right()
      }
    }
  } catch (e: Exception) {
    // The header said SQLite and the version fits, but SQLite couldn't read it through.
    BackupError.Damaged.left()
  }
}

/** `PRAGMA user_version` read straight from the 100-byte header, or null if this isn't SQLite. */
internal fun userVersion(file: File): Long? {
  if (!file.exists() || file.length() < 100) return null
  val header = ByteArray(100)
  RandomAccessFile(file, "r").use { it.readFully(header) }
  if (!header.copyOf(16).contentEquals("SQLite format 3\u0000".encodeToByteArray())) return null
  return ByteBuffer.wrap(header, 60, 4).int.toLong()
}

internal fun move(from: File, to: File) {
  Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/** The first row of [sql] read by [read], or null for no rows. Steps the cursor even
 *  when [read] ignores it — Android runs a query only once its cursor moves. */
private fun <T> SqlDriver.first(sql: String, read: (SqlCursor) -> T): T? =
  executeQuery(null, sql, { cursor -> QueryResult.Value(if (cursor.next().value) read(cursor) else null) }, 0).value
