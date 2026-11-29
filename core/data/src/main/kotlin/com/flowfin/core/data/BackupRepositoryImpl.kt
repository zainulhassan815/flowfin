package com.flowfin.core.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import com.flowfin.core.database.DATABASE_NAME
import com.flowfin.core.database.FlowFinDatabase
import com.flowfin.core.domain.error.BackupError
import com.flowfin.core.domain.repository.BackupRepository
import com.flowfin.core.model.BackupSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.File
import java.io.IOException
import java.io.OutputStream

internal class BackupRepositoryImpl(
  private val context: Context,
  private val db: FlowFinDatabase,
  private val clock: Clock,
  private val zone: TimeZone,
  private val io: CoroutineDispatcher,
) : BackupRepository {

  private val lock = Mutex()

  private val resolver get() = context.contentResolver
  private val dir = File(context.filesDir, BACKUP_DIR)
  private val work = File(dir, "work")
  private val open = { file: File -> AndroidSqliteDriver(FlowFinDatabase.Schema, context, file.absolutePath) }

  override suspend fun export(target: String) =
    backupInto { resolver.openOutputStream(Uri.parse(target), "wt") ?: throw IOException("Can't write $target") }

  override suspend fun exportToFolder(folder: String): Either<BackupError, Unit> {
    val tree = Uri.parse(folder)
    val doc = withContext(io) {
      Either.catch {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        DocumentsContract.createDocument(resolver, parent, MIME_ZIP, autoName())
          ?: throw IOException("The backup folder refused a new file")
      }
    }.getOrElse { return BackupError.Unexpected(it).left() }
    // A half-written or empty file in the folder would read as a backup that isn't
    // one — including when the worker is cancelled while waiting for the lock.
    val discard = suspend { withContext(io + NonCancellable) { runCatching { DocumentsContract.deleteDocument(resolver, doc) } } }
    val result = try {
      backupInto { resolver.openOutputStream(doc) ?: throw IOException("Can't write the backup file") }
    } catch (e: CancellationException) {
      discard()
      throw e
    }
    return result
      .onLeft { discard() }
      .onRight { withContext(io) { runCatching { prune(tree) } } }
  }

  override suspend fun inspect(source: String): Either<BackupError, BackupSummary> = locked {
    read(source).also { File(dir, INCOMING).delete() }
  }

  override suspend fun restore(source: String): Either<BackupError, Unit> = locked {
    either {
      read(source).bind()
      // What's here now is kept before anything is armed, so a crash in between
      // leaves the device as it was.
      Either.catch {
        move(snapshot(db, context.getDatabasePath(DATABASE_NAME), work, open), File(dir, PREVIOUS))
        move(File(dir, INCOMING), File(dir, PENDING))
        work.deleteRecursively()
        Unit
      }.mapLeft(BackupError::Unexpected).bind()
    }.onLeft { File(dir, INCOMING).delete() }
  }

  // ponytail: kept until the next restore, so the row stays in Settings; expire it if
  // an undo weeks later turns out to be a footgun.
  override fun lastRestoreAt(): Instant? =
    File(dir, PREVIOUS).takeIf { it.exists() }?.let { Instant.fromEpochMilliseconds(it.lastModified()) }

  override suspend fun undoRestore(): Either<BackupError, Unit> = locked {
    Either.catch { move(File(dir, PREVIOUS), File(dir, PENDING)) }.mapLeft(BackupError::Unexpected)
  }

  /** Unpacks and checks [source] into `incoming.db`, which the caller then uses or deletes. */
  private fun read(source: String): Either<BackupError, BackupSummary> {
    val incoming = File(dir, INCOMING)
    val manifest = try {
      resolver.openInputStream(Uri.parse(source))?.use { readBackup(it, incoming) }
    } catch (e: java.util.zip.ZipException) {
      null
    } catch (e: IOException) {
      return BackupError.Unexpected(e).left()
    }
    return when {
      manifest == null -> BackupError.NotABackup.left()
      manifest.format > FORMAT -> BackupError.FromNewerVersion.left()
      else -> checkDatabase(incoming, manifest.createdAt, open)
    }
  }

  /** Every operation runs off the main thread and one at a time: they share `work/`
   *  and `incoming.db`, and the scheduled backup can start whenever it likes. */
  private suspend fun <T> locked(block: suspend () -> T): T = withContext(io) {
    lock.withLock {
      dir.mkdirs()
      block()
    }
  }

  private suspend fun backupInto(sink: () -> OutputStream): Either<BackupError, Unit> = locked {
    Either.catch {
      val file = snapshot(db, context.getDatabasePath(DATABASE_NAME), work, open)
      writeBackup(file, Manifest(FORMAT, clock.now()), sink())
      work.deleteRecursively()
      Unit
    }.mapLeft(BackupError::Unexpected)
  }

  /** "vessel-auto-2026-11-30-2005.zip" — sorts by name in the order it was written. */
  private fun autoName(): String {
    val t = clock.now().toLocalDateTime(zone)
    return "%s%04d-%02d-%02d-%02d%02d.zip".format(AUTO_PREFIX, t.year, t.monthNumber, t.dayOfMonth, t.hour, t.minute)
  }

  /** Deletes all but the newest [KEEP] automatic backups. Files the user saved by
   *  hand have a different name and are never touched. */
  private fun prune(tree: Uri) {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val ours = resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)
      ?.use { c ->
        buildList {
          while (c.moveToNext()) {
            val name = c.getString(1)
            if (name.startsWith(AUTO_PREFIX) && name.endsWith(".zip")) add(c.getString(0) to name)
          }
        }
      }
      .orEmpty()
    ours.sortedByDescending { it.second }.drop(KEEP).forEach { (id, _) ->
      DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id))
    }
  }
}

private const val MIME_ZIP = "application/zip"
private const val AUTO_PREFIX = "vessel-auto-"
private const val KEEP = 7
