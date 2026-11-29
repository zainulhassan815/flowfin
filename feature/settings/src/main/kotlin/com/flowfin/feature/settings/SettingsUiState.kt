package com.flowfin.feature.settings

import com.flowfin.core.model.AutoBackup
import com.flowfin.core.model.BackupSummary
import com.flowfin.core.model.ThemePreference
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalTime

/**
 * Settings. Only the rows that do something today are here — the mockup's
 * currency and month-start rows each wait on work that hasn't landed,
 * and a row that opens nothing is worse than an absent one.
 */
data class SettingsUiState(
  val theme: ThemePreference = ThemePreference.LIGHT,
  val appLockEnabled: Boolean = false,
  val dailyReminderEnabled: Boolean = true,
  val dailyReminderTime: LocalTime = LocalTime(20, 0),
  val paymentAlertsEnabled: Boolean = true,
  val budgetAlertsEnabled: Boolean = true,
  val budgetThreshold: Int = 80,
  val activeCategoryCount: Int = 0,
  /** Null when automatic backup is off. */
  val autoBackup: AutoBackup? = null,
  val lastBackupAt: Instant? = null,
  /** Set while a checked backup waits for the user to confirm replacing everything. */
  val restoreCandidate: RestoreCandidate? = null,
  /** A restore or undo is running; the app restarts when it's done. */
  val restoring: Boolean = false,
  /** When the last restore happened, if what it replaced can still be put back. */
  val lastRestoreAt: Instant? = null,
  val versionName: String = "",
  val versionCode: String = "",
)

/** A backup the user picked and that passed its checks, waiting on their confirmation. */
data class RestoreCandidate(val source: String, val summary: BackupSummary)
