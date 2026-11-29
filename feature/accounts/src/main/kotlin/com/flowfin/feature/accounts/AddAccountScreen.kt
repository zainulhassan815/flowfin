@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowfin.feature.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.flowfin.core.designsystem.component.FlowFinCalendar
import com.flowfin.core.designsystem.component.FlowFinFormRow
import com.flowfin.core.designsystem.component.FlowFinModalBottomSheet
import com.flowfin.core.designsystem.component.FlowFinSheetHeader
import com.flowfin.core.designsystem.component.FlowFinSwitch
import com.flowfin.core.designsystem.component.FlowFinPageHeader
import com.flowfin.core.designsystem.component.FlowFinScreenScaffold
import com.flowfin.core.designsystem.component.CalculatorKey
import com.flowfin.core.designsystem.component.FlowFinAmountField
import com.flowfin.core.designsystem.component.FlowFinCalculatorPad
import com.flowfin.core.designsystem.component.FlowFinFormDock
import com.flowfin.core.designsystem.component.FlowFinKeyGrid
import com.flowfin.core.designsystem.component.FlowFinTextField
import com.flowfin.core.designsystem.theme.FlowFinTheme
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.resources.R
import com.flowfin.core.ui.asString
import com.flowfin.core.ui.dateLabel
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import com.flowfin.core.ui.categoryColor
import com.flowfin.core.ui.categoryIcon
import androidx.compose.ui.res.stringResource

private val HORIZONTAL = 24.dp

@Composable
fun AddAccountScreen(
  state: AddAccountUiState,
  snackbarHostState: SnackbarHostState,
  modifier: Modifier = Modifier,
  onBack: () -> Unit = {},
  onNameChange: (String) -> Unit = {},
  onSelectType: (AccountSubtype) -> Unit = {},
  onInBudgetChange: (Boolean) -> Unit = {},
  onPickOpeningDate: (LocalDate) -> Unit = {},
  onSelectColor: (String) -> Unit = {},
  onKey: (CalculatorKey) -> Unit = {},
  onFocusAmount: () -> Unit = {},
  onBlurAmount: () -> Unit = {},
  onSave: () -> Unit = {},
) {
  var dateSheet by rememberSaveable { mutableStateOf(false) }
  val focusManager = LocalFocusManager.current
  val focusAmount = {
    focusManager.clearFocus()
    onFocusAmount()
  }
  FlowFinScreenScaffold(
    modifier = modifier,
    topBar = {
      FlowFinPageHeader(
        title = stringResource(R.string.add_account_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.action_back),
      )
    },
    bottomBar = {
      FlowFinFormDock(
        saveLabel = stringResource(R.string.add_account_submit),
        onSave = onSave,
        padVisible = state.amountFocused,
        onHidePad = onBlurAmount,
        blockedReason = state.blockedReason?.let { stringResource(it) },
        saving = state.submitting,
        pad = { FlowFinCalculatorPad(onKey = onKey, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) },
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = HORIZONTAL),
    ) {
      FlowFinAmountField(
        whole = state.amountWhole,
        label = stringResource(R.string.add_account_balance_label),
        focused = state.amountFocused,
        onFocus = focusAmount,
        currency = state.currency,
        decimal = state.amountDecimal,
        expression = state.expression,
        empty = state.openingBalance == null,
      )
      Spacer(Modifier.height(12.dp))
      NameField(state, onNameChange)
      Spacer(Modifier.height(28.dp))
      TypeChooser(state.type, onSelectType)
      Spacer(Modifier.height(20.dp))
      BudgetSwitch(state.inBudget, onInBudgetChange)
      FlowFinFormRow(
        label = stringResource(R.string.add_account_as_of_label),
        value = dateLabel(state.openingDate, state.today).asString(),
        onClick = { dateSheet = true },
      )
      Spacer(Modifier.height(28.dp))
      Text(
        text = stringResource(R.string.add_budget_colour_label).uppercase(),
        modifier = Modifier.padding(bottom = 10.dp),
        style = FlowFinTheme.typography.label,
        color = FlowFinTheme.colors.textSoft,
      )
      FlowFinKeyGrid(
        keys = ACCOUNT_COLOR_KEYS,
        selected = state.colorKey ?: state.type.colorKey,
        ringShape = CircleShape,
        ringColor = categoryColor(state.colorKey ?: state.type.colorKey),
        onSelect = onSelectColor,
      ) { key, _ ->
        Box(Modifier.size(34.dp).clip(CircleShape).background(categoryColor(key)))
      }
      Spacer(Modifier.height(24.dp))
    }
  }

  if (dateSheet) {
    OpeningDateSheet(
      date = state.openingDate,
      today = state.today,
      onDismiss = { dateSheet = false },
      onPick = {
        dateSheet = false
        onPickOpeningDate(it)
      },
    )
  }
}

@Composable
private fun NameField(state: AddAccountUiState, onNameChange: (String) -> Unit) {
  FlowFinTextField(
    value = state.name,
    onValueChange = onNameChange,
    label = stringResource(R.string.add_account_name_label),
    placeholder = stringResource(state.type.nameHintRes),
    errorMessage = if (state.nameError == NameError.Taken) {
      stringResource(R.string.add_account_duplicate_name, state.name.trim())
    } else {
      null
    },
    keyboardOptions = KeyboardOptions(
      capitalization = KeyboardCapitalization.Words,
      imeAction = ImeAction.Done,
    ),
  )
}

@Composable
private fun TypeChooser(selected: AccountSubtype, onSelect: (AccountSubtype) -> Unit) {
  Text(
    text = stringResource(R.string.add_account_kind_label).uppercase(),
    modifier = Modifier.padding(bottom = 10.dp),
    style = FlowFinTheme.typography.label,
    color = FlowFinTheme.colors.textSoft,
  )
  // Six types in two rows of three, so each label fits on one line.
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    AccountSubtype.entries.chunked(3).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { type ->
          TypeChip(
            type = type,
            selected = type == selected,
            onClick = { onSelect(type) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

/** Whether this account's money is part of what budgets can be given. */
@Composable
private fun BudgetSwitch(inBudget: Boolean, onChange: (Boolean) -> Unit) {
  val palette = FlowFinTheme.colors
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
      Text(
        text = stringResource(R.string.add_account_in_budget),
        style = FlowFinTheme.typography.bodyLg,
        color = palette.text,
      )
      Text(
        text = stringResource(if (inBudget) R.string.add_account_in_budget_on else R.string.add_account_in_budget_off),
        modifier = Modifier.padding(top = 2.dp),
        style = FlowFinTheme.typography.caption,
        color = palette.textSoft,
      )
    }
    FlowFinSwitch(checked = inBudget, onCheckedChange = onChange)
  }
}

@Composable
private fun OpeningDateSheet(date: LocalDate, today: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
  FlowFinModalBottomSheet(onDismissRequest = onDismiss) {
    FlowFinSheetHeader(title = stringResource(R.string.add_account_as_of_title), onClose = onDismiss)
    var month by remember { mutableStateOf(date) }
    FlowFinCalendar(
      month = month,
      onPreviousMonth = { month = month.plus(-1, DateTimeUnit.MONTH) },
      onNextMonth = { month = month.plus(1, DateTimeUnit.MONTH) },
      onSelectDate = onPick,
      selectedDate = date,
      today = today,
      modifier = Modifier.padding(16.dp),
    )
    Text(
      text = stringResource(R.string.add_account_as_of_hint),
      modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
      style = FlowFinTheme.typography.caption,
      color = FlowFinTheme.colors.textSoft,
    )
  }
}

@Composable
private fun TypeChip(type: AccountSubtype, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val palette = FlowFinTheme.colors
  val color = categoryColor(type.colorKey)
  val shape = RoundedCornerShape(12.dp)
  Row(
    modifier = modifier
      .clip(shape)
      .border(1.dp, if (selected) color else palette.borderStrong, shape)
      .background(if (selected) color.copy(alpha = 0.07f) else Color.Transparent)
      .clickable(onClick = onClick)
      .padding(vertical = 11.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = categoryIcon(type.iconKey),
      contentDescription = null,
      tint = if (selected) color else palette.textSoft,
      modifier = Modifier.size(16.dp),
    )
    Spacer(Modifier.size(8.dp))
    Text(
      text = stringResource(type.labelRes).uppercase(),
      style = FlowFinTheme.typography.caption.copy(letterSpacing = 0.14.em),
      color = if (selected) color else palette.textSoft,
    )
  }
}

@Preview(name = "Add account · empty", backgroundColor = 0xFF08080A, showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewAddAccountEmpty() = FlowFinTheme {
  AddAccountScreen(state = AddAccountUiState(currency = "Rs", today = PREVIEW_TODAY), snackbarHostState = remember { SnackbarHostState() })
}

@Preview(name = "Add account · name taken", backgroundColor = 0xFF08080A, showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewAddAccountTaken() = FlowFinTheme {
  AddAccountScreen(
    state = AddAccountUiState(
      name = "Cash",
      type = AccountSubtype.CASH,
      nameError = NameError.Taken,
      currency = "Rs",
      today = PREVIEW_TODAY,
    ),
    snackbarHostState = remember { SnackbarHostState() },
  )
}

@Preview(name = "Add account · ready", backgroundColor = 0xFF08080A, showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewAddAccountReady() = FlowFinTheme {
  AddAccountScreen(
    state = AddAccountUiState(
      name = "HBL Savings",
      type = AccountSubtype.SAVINGS,
      inBudget = false,
      openingDate = LocalDate(2026, 11, 1),
      nameError = null,
      currency = "Rs",
      today = PREVIEW_TODAY,
    ),
    snackbarHostState = remember { SnackbarHostState() },
  )
}

private val PREVIEW_TODAY = LocalDate(2026, 11, 30)
