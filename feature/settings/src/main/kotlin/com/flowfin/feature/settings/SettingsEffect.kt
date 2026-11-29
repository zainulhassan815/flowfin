package com.flowfin.feature.settings

import com.flowfin.core.ui.UiText

/** One-shot effects from [SettingsViewModel], consumed in the entry. */
sealed interface SettingsEffect {
  data class ShowMessage(val text: UiText) : SettingsEffect

  /** A restore is armed; it lands when the app starts again. */
  data object Restart : SettingsEffect
}
