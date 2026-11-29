package com.flowfin.core.domain.repository

import arrow.core.Either
import com.flowfin.core.domain.error.BackupError
import com.flowfin.core.model.BackupSummary
import kotlinx.datetime.Instant

/**
 * The whole ledger to and from a file. Locations are content URIs as strings — the
 * user picks them through Android's own file and folder pickers.
 *
 * Restore replaces; it never merges. Before it does, the data on the device is kept
 * aside so the restore can be undone. A restore lands on the next process start, so
 * after [restore] or [undoRestore] the caller restarts the app.
 */
interface BackupRepository {

  /** Write a backup of everything to [target]. */
  suspend fun export(target: String): Either<BackupError, Unit>

  /** Write a dated backup into the [folder] tree, keeping only the newest few there. */
  suspend fun exportToFolder(folder: String): Either<BackupError, Unit>

  /** Read and check the backup at [source]. Nothing on the device changes. */
  suspend fun inspect(source: String): Either<BackupError, BackupSummary>

  /** Check [source] again, set aside the current data, and arm the backup for the next start. */
  suspend fun restore(source: String): Either<BackupError, Unit>

  /** When the last restore happened, if what it replaced is still kept to put back. */
  fun lastRestoreAt(): Instant?

  /** Arm what the last restore replaced for the next start. */
  suspend fun undoRestore(): Either<BackupError, Unit>
}
