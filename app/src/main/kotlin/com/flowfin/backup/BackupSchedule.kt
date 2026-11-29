package com.flowfin.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.flowfin.core.domain.repository.BackupRepository
import com.flowfin.core.domain.repository.SettingsRepository
import com.flowfin.core.model.BackupFrequency
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Clock
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * The automatic backup: a copy written into the folder the user picked, daily or
 * weekly, whenever the device is idle enough to run it. Nothing leaves the device
 * unless the folder itself syncs somewhere (Drive), which is the user's choice.
 */
object BackupSchedule {

  private const val WORK_NAME = "flowfin.auto-backup"

  /** Bring the schedule in line with the setting; null turns it off. */
  fun sync(context: Context, frequency: BackupFrequency?) {
    val work = WorkManager.getInstance(context)
    if (frequency == null) {
      work.cancelUniqueWork(WORK_NAME)
      return
    }
    val days = if (frequency == BackupFrequency.DAILY) 1L else 7L
    work.enqueueUniquePeriodicWork(
      WORK_NAME,
      ExistingPeriodicWorkPolicy.UPDATE,
      PeriodicWorkRequestBuilder<BackupWorker>(days, TimeUnit.DAYS)
        .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
        .build(),
    )
  }
}

class BackupWorker(
  context: Context,
  params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {

  private val settings: SettingsRepository by inject()
  private val backups: BackupRepository by inject()

  override suspend fun doWork(): Result {
    val folder = settings.observe().first().autoBackup?.folder ?: return Result.success()
    // A failure isn't retried in a loop: the folder may be gone or its permission
    // revoked, and the next period tries again. Settings shows the last success.
    return backups.exportToFolder(folder).fold(
      ifLeft = { Result.failure() },
      ifRight = {
        settings.update { it.copy(lastBackupAt = Clock.System.now()) }
        Result.success()
      },
    )
  }
}
