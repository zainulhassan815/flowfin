package com.flowfin.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowfin.core.domain.error.BackupError
import com.flowfin.core.domain.repository.BackupRepository
import com.flowfin.core.domain.repository.CategoryRepository
import com.flowfin.core.domain.repository.SettingsRepository
import com.flowfin.core.model.AutoBackup
import com.flowfin.core.model.ThemePreference
import com.flowfin.core.model.UserSettings
import com.flowfin.core.resources.R
import com.flowfin.core.ui.UiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalTime
import kotlinx.coroutines.launch

class SettingsViewModel(
  settings: SettingsRepository,
  categories: CategoryRepository,
  private val settingsRepository: SettingsRepository,
  private val appVersion: AppVersion,
  private val backups: BackupRepository,
) : ViewModel() {

  private val restoreCandidate = MutableStateFlow<RestoreCandidate?>(null)

  // Set from the moment a restore or undo starts until the app restarts. Once a
  // replacement is armed the app must restart into it; leaving Settings in between
  // would clear this ViewModel, drop the restart, and let a later cold start
  // overwrite whatever was entered meanwhile. The screen holds the user here.
  private val restoring = MutableStateFlow(false)

  // Read once: a restore or its undo restarts the app, which rebuilds this.
  private val lastRestoreAt = backups.lastRestoreAt()

  private val effectChannel = Channel<SettingsEffect>(Channel.BUFFERED)
  val effects = effectChannel.receiveAsFlow()

  val uiState: StateFlow<SettingsUiState> = combine(
    settings.observe(),
    categories.observeAll(),
    restoreCandidate,
    restoring,
  ) { prefs, all, candidate, isRestoring ->
    SettingsUiState(
      theme = prefs.theme,
      appLockEnabled = prefs.appLockEnabled,
      dailyReminderEnabled = prefs.dailyReminderEnabled,
      dailyReminderTime = prefs.dailyReminderTime,
      paymentAlertsEnabled = prefs.paymentAlertsEnabled,
      budgetAlertsEnabled = prefs.budgetAlertsEnabled,
      budgetThreshold = prefs.budgetThreshold,
      activeCategoryCount = all.count { !it.isArchived },
      autoBackup = prefs.autoBackup,
      lastBackupAt = prefs.lastBackupAt,
      restoreCandidate = candidate,
      restoring = isRestoring,
      lastRestoreAt = lastRestoreAt,
      versionName = appVersion.name,
      versionCode = appVersion.code,
    )
  }
    .stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
      SettingsUiState(versionName = appVersion.name, versionCode = appVersion.code),
    )

  fun onThemeChange(theme: ThemePreference) = edit { it.copy(theme = theme) }

  fun onAppLockChange(enabled: Boolean) = edit { it.copy(appLockEnabled = enabled) }

  fun onDailyReminderChange(enabled: Boolean) = edit { it.copy(dailyReminderEnabled = enabled) }

  fun onReminderTimeChange(time: LocalTime) = edit { it.copy(dailyReminderTime = time) }

  fun onPaymentAlertsChange(enabled: Boolean) = edit { it.copy(paymentAlertsEnabled = enabled) }

  fun onBudgetAlertsChange(enabled: Boolean) = edit { it.copy(budgetAlertsEnabled = enabled) }

  fun onBudgetThresholdChange(percent: Int) = edit { it.copy(budgetThreshold = percent) }

  fun onExport(target: String) {
    viewModelScope.launch {
      val done = backups.export(target).isRight()
      message(if (done) R.string.backup_saved else R.string.backup_failed)
    }
  }

  fun onRestoreFileChosen(source: String) {
    viewModelScope.launch {
      backups.inspect(source).fold(
        ifLeft = { message(it.messageRes()) },
        ifRight = { restoreCandidate.value = RestoreCandidate(source, it) },
      )
    }
  }

  fun onConfirmRestore() {
    val candidate = restoreCandidate.value ?: return
    if (!restoring.compareAndSet(false, true)) return
    viewModelScope.launch {
      backups.restore(candidate.source).fold(
        // The file is checked again, so it can still turn out unusable here.
        ifLeft = {
          restoring.value = false
          restoreCandidate.value = null
          message(it.messageRes())
        },
        ifRight = { effectChannel.send(SettingsEffect.Restart) },
      )
    }
  }

  fun onDismissRestore() {
    restoreCandidate.value = null
  }

  fun onUndoRestore() {
    if (!restoring.compareAndSet(false, true)) return
    viewModelScope.launch {
      backups.undoRestore().fold(
        ifLeft = {
          restoring.value = false
          message(R.string.restore_failed)
        },
        ifRight = { effectChannel.send(SettingsEffect.Restart) },
      )
    }
  }

  fun onAutoBackupChange(autoBackup: AutoBackup?) = edit { it.copy(autoBackup = autoBackup) }

  private suspend fun message(id: Int) = effectChannel.send(SettingsEffect.ShowMessage(UiText.Res(id)))

  private fun edit(transform: (UserSettings) -> UserSettings) {
    viewModelScope.launch { settingsRepository.update(transform) }
  }
}

private fun BackupError.messageRes(): Int = when (this) {
  BackupError.NotABackup -> R.string.restore_not_a_backup
  BackupError.FromNewerVersion -> R.string.restore_newer_version
  BackupError.Damaged -> R.string.restore_damaged
  is BackupError.Unexpected -> R.string.restore_failed
}

/** The running build's version, read once by the app and handed down. */
data class AppVersion(val name: String, val code: String)

private const val STOP_TIMEOUT_MS = 5_000L
