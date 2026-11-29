package com.flowfin.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowfin.core.designsystem.icon.FlowFinIcons
import com.flowfin.core.designsystem.theme.FlowFinTheme

/**
 * A destructive step spelled out before it happens: an alert tile, what will be
 * lost, and a cancel / confirm pair with the confirm in the negative color.
 * Shown as a [FlowFinModalBottomSheet], so dismissing it any way cancels.
 *
 * [busy] is for a step that has started and must finish where the user can see it:
 * the sheet can't be swiped, backed or tapped away, and both buttons are disabled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowFinConfirmSheet(
  title: String,
  body: String,
  confirmLabel: String,
  dismissLabel: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  busy: Boolean = false,
) {
  val palette = FlowFinTheme.colors
  val tileShape = RoundedCornerShape(14.dp)
  val isBusy by rememberUpdatedState(busy)
  FlowFinModalBottomSheet(
    onDismissRequest = { if (!isBusy) onDismiss() },
    sheetState = rememberModalBottomSheetState(confirmValueChange = { it != SheetValue.Hidden || !isBusy }),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp, top = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier
          .size(52.dp)
          .background(palette.negative.copy(alpha = 0.10f), tileShape)
          .border(1.dp, palette.negative.copy(alpha = 0.28f), tileShape),
        contentAlignment = Alignment.Center,
      ) {
        Icon(FlowFinIcons.Alert, contentDescription = null, modifier = Modifier.size(22.dp), tint = palette.negative)
      }
      Text(
        text = title,
        modifier = Modifier.padding(top = 16.dp),
        style = FlowFinTheme.typography.h2,
        color = palette.text,
        textAlign = TextAlign.Center,
      )
      Text(
        text = body,
        modifier = Modifier.padding(top = 10.dp),
        style = FlowFinTheme.typography.body.copy(fontSize = 14.sp),
        color = palette.textSoft,
        textAlign = TextAlign.Center,
      )
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        FlowFinOutlinedButton(onClick = onDismiss, text = dismissLabel, enabled = !busy, modifier = Modifier.weight(1f))
        FlowFinButton(
          onClick = onConfirm,
          text = confirmLabel,
          enabled = !busy,
          destructive = true,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Preview(name = "Confirm sheet", widthDp = 390)
@Composable
private fun PreviewConfirmSheet() = FlowFinTheme {
  FlowFinConfirmSheet(
    title = "Delete this transaction?",
    body = "This removes the entry and updates your account balances. It can't be undone.",
    confirmLabel = "Delete",
    dismissLabel = "Cancel",
    onConfirm = {},
    onDismiss = {},
  )
}
