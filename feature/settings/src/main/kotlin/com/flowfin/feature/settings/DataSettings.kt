@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowfin.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowfin.core.designsystem.component.FlowFinConfirmSheet
import com.flowfin.core.designsystem.component.FlowFinModalBottomSheet
import com.flowfin.core.designsystem.component.FlowFinOutlinedButton
import com.flowfin.core.designsystem.component.FlowFinSettingsCard
import com.flowfin.core.designsystem.component.FlowFinSettingsRow
import com.flowfin.core.designsystem.component.FlowFinSheetHeader
import com.flowfin.core.designsystem.component.SettingsAccessory
import com.flowfin.core.designsystem.icon.FlowFinIcons
import com.flowfin.core.designsystem.theme.FlowFinTheme
import com.flowfin.core.model.AutoBackup
import com.flowfin.core.model.BackupFrequency
import com.flowfin.core.model.BackupSummary
import com.flowfin.core.resources.R
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Settings → Your data: back up, automatic backup, restore, and undo the last
 * restore. Android's own pickers choose where a backup goes and which one comes
 * back, so the app needs no storage permission.
 */
@Composable
internal fun DataSection(
  state: SettingsUiState,
  onExport: (String) -> Unit,
  onRestoreFileChosen: (String) -> Unit,
  onConfirmRestore: () -> Unit,
  onDismissRestore: () -> Unit,
  onUndoRestore: () -> Unit,
  onAutoBackupChange: (AutoBackup?) -> Unit,
) {
  val context = LocalContext.current
  var autoBackupSheet by remember { mutableStateOf(false) }
  var undoSheet by remember { mutableStateOf(false) }

  val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_ZIP)) { uri ->
    uri?.let { onExport(it.toString()) }
  }
  val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    uri?.let { onRestoreFileChosen(it.toString()) }
  }
  // Saved: the activity can be recreated while the system picker is in front.
  var pickingFolderFor by rememberSaveable { mutableStateOf<BackupFrequency?>(null) }
  val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
    val frequency = pickingFolderFor
    if (uri != null && frequency != null) {
      // Kept across restarts, or the worker loses the folder with the process.
      context.contentResolver.takePersistableUriPermission(uri, FOLDER_ACCESS)
      state.autoBackup?.folder?.takeIf { it != uri.toString() }?.let { context.releaseFolder(it) }
      onAutoBackupChange(AutoBackup(frequency, uri.toString()))
    }
    pickingFolderFor = null
  }
  fun pickFolderFor(frequency: BackupFrequency) {
    pickingFolderFor = frequency
    pickFolder.launch(null)
  }

  SectionLabel(
    text = stringResource(R.string.settings_section_data),
    modifier = Modifier.padding(top = 26.dp, bottom = 10.dp),
  )
  FlowFinSettingsCard {
    FlowFinSettingsRow(
      name = stringResource(R.string.settings_backup_now),
      sub = stringResource(R.string.settings_backup_now_sub),
      onClick = { createBackup.launch("vessel-backup-${LocalDate.now()}.zip") },
    )
    HorizontalDivider(color = FlowFinTheme.colors.border)
    FlowFinSettingsRow(
      name = stringResource(R.string.settings_auto_backup),
      sub = when {
        state.autoBackup == null -> stringResource(R.string.settings_auto_backup_sub_off)
        state.lastBackupAt == null -> stringResource(R.string.settings_auto_backup_sub_waiting)
        else -> stringResource(R.string.settings_auto_backup_sub_last, state.lastBackupAt.dateLabel())
      },
      accessory = SettingsAccessory.Value(stringResource(state.autoBackup?.frequency.labelRes())),
      onClick = { autoBackupSheet = true },
    )
    HorizontalDivider(color = FlowFinTheme.colors.border)
    FlowFinSettingsRow(
      name = stringResource(R.string.settings_restore),
      sub = stringResource(R.string.settings_restore_sub),
      // Drive and some file managers report a zip as a generic binary.
      onClick = { openBackup.launch(arrayOf(MIME_ZIP, "application/x-zip-compressed", "application/octet-stream")) },
    )
    if (state.lastRestoreAt != null) {
      HorizontalDivider(color = FlowFinTheme.colors.border)
      FlowFinSettingsRow(
        name = stringResource(R.string.settings_undo_restore),
        sub = stringResource(R.string.settings_undo_restore_sub, state.lastRestoreAt.dateLabel()),
        onClick = { undoSheet = true },
      )
    }
  }

  state.restoreCandidate?.let { candidate ->
    FlowFinConfirmSheet(
      title = stringResource(R.string.restore_confirm_title),
      body = restoreBody(candidate.summary),
      confirmLabel = stringResource(R.string.restore_confirm),
      dismissLabel = stringResource(R.string.action_back),
      onConfirm = onConfirmRestore,
      onDismiss = onDismissRestore,
      busy = state.restoring,
    )
  }

  if (undoSheet && state.lastRestoreAt != null) {
    FlowFinConfirmSheet(
      title = stringResource(R.string.undo_restore_title),
      body = stringResource(R.string.undo_restore_body, state.lastRestoreAt.dateLabel()),
      confirmLabel = stringResource(R.string.undo_restore_confirm),
      dismissLabel = stringResource(R.string.action_back),
      // Stays up while the undo runs; the app restarts out from under it.
      onConfirm = onUndoRestore,
      onDismiss = { undoSheet = false },
      busy = state.restoring,
    )
  }

  if (autoBackupSheet) {
    val current = state.autoBackup
    AutoBackupSheet(
      selected = current?.frequency,
      onDismiss = { autoBackupSheet = false },
      onSelect = { frequency ->
        autoBackupSheet = false
        when {
          frequency == null -> {
            current?.let { context.releaseFolder(it.folder) }
            onAutoBackupChange(null)
          }
          current == null -> pickFolderFor(frequency)
          else -> onAutoBackupChange(current.copy(frequency = frequency))
        }
      },
      onChangeFolder = {
        autoBackupSheet = false
        current?.let { pickFolderFor(it.frequency) }
      },
    )
  }
}

private const val MIME_ZIP = "application/zip"
private const val FOLDER_ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

/** Gives back access to a folder automatic backup no longer writes to. Android caps how
 *  many grants an app holds, and keeping one that's unused is access nobody asked for.
 *  A grant that's already gone (revoked in system settings) throws; nothing to undo. */
private fun Context.releaseFolder(folder: String) {
  runCatching { contentResolver.releasePersistableUriPermission(Uri.parse(folder), FOLDER_ACCESS) }
}
private val HORIZONTAL = 24.dp

private fun BackupFrequency?.labelRes(): Int = when (this) {
  null -> R.string.settings_auto_backup_off
  BackupFrequency.DAILY -> R.string.settings_auto_backup_daily
  BackupFrequency.WEEKLY -> R.string.settings_auto_backup_weekly
}

/** "30 Nov 2026", in the device's locale and zone. */
private fun Instant.dateLabel(): String =
  DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    .format(toLocalDateTime(TimeZone.currentSystemDefault()).date.toJavaLocalDate())

@Composable
private fun restoreBody(summary: BackupSummary): String = stringResource(
  R.string.restore_confirm_body,
  summary.createdAt.dateLabel(),
  pluralStringResource(R.plurals.restore_accounts, summary.accounts.toInt(), summary.accounts.toInt()),
  pluralStringResource(R.plurals.restore_entries, summary.transactions.toInt(), summary.transactions.toInt()),
)

@Composable
private fun AutoBackupSheet(
  selected: BackupFrequency?,
  onDismiss: () -> Unit,
  onSelect: (BackupFrequency?) -> Unit,
  onChangeFolder: () -> Unit,
) {
  val palette = FlowFinTheme.colors
  FlowFinModalBottomSheet(onDismissRequest = onDismiss) {
    FlowFinSheetHeader(title = stringResource(R.string.settings_auto_backup), onClose = onDismiss)
    Column(Modifier.padding(horizontal = HORIZONTAL).padding(bottom = 12.dp)) {
      listOf(null, BackupFrequency.DAILY, BackupFrequency.WEEKLY).forEach { option ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(option) }
            .padding(vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(option.labelRes()),
            modifier = Modifier.weight(1f),
            style = FlowFinTheme.typography.bodyLg,
            color = palette.text,
          )
          if (option == selected) {
            Icon(
              imageVector = FlowFinIcons.Check,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
              tint = palette.text,
            )
          }
        }
      }
      Text(
        text = stringResource(R.string.settings_auto_backup_explainer),
        modifier = Modifier.padding(top = 4.dp),
        style = FlowFinTheme.typography.caption,
        color = palette.textSoft,
      )
      if (selected != null) {
        FlowFinOutlinedButton(
          text = stringResource(R.string.settings_auto_backup_change_folder),
          onClick = onChangeFolder,
          modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
      }
    }
  }
}
