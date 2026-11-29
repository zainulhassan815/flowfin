package com.flowfin.feature.settings.navigation

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.flowfin.core.navigation.CategoriesRoute
import com.flowfin.core.navigation.Navigator
import com.flowfin.core.navigation.SettingsRoute
import com.flowfin.core.ui.resolve
import com.flowfin.feature.settings.SettingsEffect
import com.flowfin.feature.settings.SettingsScreen
import com.flowfin.feature.settings.SettingsViewModel
import org.koin.compose.viewmodel.koinViewModel
import kotlin.system.exitProcess

fun EntryProviderScope<NavKey>.settingsEntry(navigator: Navigator) {
  entry<SettingsRoute> {
    val viewModel = koinViewModel<SettingsViewModel>()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
      .filterIsInstance<Activity>()
      .firstOrNull()

    LaunchedEffect(viewModel) {
      viewModel.effects.collect { effect ->
        when (effect) {
          is SettingsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.text.resolve(context))
          // A fresh process, so every singleton holding the old database goes with
          // it. The restore is swapped in by the Application before anything opens.
          SettingsEffect.Restart -> activity?.let {
            it.startActivity(Intent.makeRestartActivityTask(it.componentName))
            exitProcess(0)
          }
        }
      }
    }

    SettingsScreen(
      state = state,
      snackbarHostState = snackbarHostState,
      onBack = { navigator.goBack() },
      onThemeChange = viewModel::onThemeChange,
      onAppLockChange = viewModel::onAppLockChange,
      onDailyReminderChange = viewModel::onDailyReminderChange,
      onReminderTimeChange = viewModel::onReminderTimeChange,
      onPaymentAlertsChange = viewModel::onPaymentAlertsChange,
      onBudgetAlertsChange = viewModel::onBudgetAlertsChange,
      onBudgetThresholdChange = viewModel::onBudgetThresholdChange,
      onCategories = { navigator.navigate(CategoriesRoute) },
      onExport = viewModel::onExport,
      onRestoreFileChosen = viewModel::onRestoreFileChosen,
      onConfirmRestore = viewModel::onConfirmRestore,
      onDismissRestore = viewModel::onDismissRestore,
      onUndoRestore = viewModel::onUndoRestore,
      onAutoBackupChange = viewModel::onAutoBackupChange,
    )
  }
}
