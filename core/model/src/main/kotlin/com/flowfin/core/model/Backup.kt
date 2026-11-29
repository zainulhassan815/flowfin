package com.flowfin.core.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

/** How often the automatic backup runs. */
enum class BackupFrequency { DAILY, WEEKLY }

/** Automatic backup, when it's on: how often, and into which folder (a persisted tree URI). */
@Serializable
data class AutoBackup(val frequency: BackupFrequency, val folder: String)

/** What a backup file holds, read before anything is replaced — the confirmation shows it. */
data class BackupSummary(
  val createdAt: Instant,
  val accounts: Long,
  val transactions: Long,
)
