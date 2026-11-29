package com.flowfin.core.domain.error

/** Failures writing or reading a backup file. */
sealed interface BackupError {
  /** Not a Vessel backup at all — another zip, a photo, a truncated download. */
  data object NotABackup : BackupError

  /** Made by a newer Vessel than this one; restoring needs the app updated first. */
  data object FromNewerVersion : BackupError

  /** A Vessel backup whose database fails SQLite's own integrity checks. */
  data object Damaged : BackupError

  data class Unexpected(val cause: Throwable) : BackupError
}
