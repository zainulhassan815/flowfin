@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowfin.feature.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowfin.core.designsystem.component.CalculatorKey
import com.flowfin.core.designsystem.component.FlowFinButton
import com.flowfin.core.designsystem.component.FlowFinCalculatorPad
import com.flowfin.core.designsystem.component.FlowFinCalendar
import com.flowfin.core.designsystem.component.FlowFinFormRow
import com.flowfin.core.designsystem.component.FlowFinAmountField
import com.flowfin.core.designsystem.component.FlowFinFormDock
import com.flowfin.core.designsystem.component.FlowFinHeroAmount
import com.flowfin.core.designsystem.component.FlowFinTileIcon
import com.flowfin.core.designsystem.component.FlowFinModalBottomSheet
import com.flowfin.core.designsystem.component.FlowFinPageHeader
import com.flowfin.core.designsystem.component.FlowFinPickerRow
import com.flowfin.core.designsystem.component.FlowFinScreenScaffold
import com.flowfin.core.designsystem.component.FlowFinSheetHeader
import com.flowfin.core.designsystem.component.FlowFinTextField
import com.flowfin.core.designsystem.component.FlowFinScopeTabs
import com.flowfin.core.designsystem.theme.FlowFinTheme
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.resources.R
import com.flowfin.core.ui.categoryColor
import com.flowfin.core.ui.categoryIcon
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

@Composable
fun AddTransactionScreen(
  state: AddTransactionUiState,
  snackbarHostState: SnackbarHostState,
  modifier: Modifier = Modifier,
  onBack: () -> Unit = {},
  onSelectType: (EntryType) -> Unit = {},
  onKey: (CalculatorKey) -> Unit = {},
  onOpenSheet: (AddSheet) -> Unit = {},
  onFocusAmount: () -> Unit = {},
  onBlurAmount: () -> Unit = {},
  onDismissSheet: () -> Unit = {},
  onPickFromAccount: (AccountId) -> Unit = {},
  onPickToAccount: (AccountId) -> Unit = {},
  onPickCategory: (CategoryId) -> Unit = {},
  onPickBudget: (EnvelopeId?) -> Unit = {},
  onPickDate: (LocalDate) -> Unit = {},
  onNoteChange: (String) -> Unit = {},
  onSave: () -> Unit = {},
) {
  val palette = FlowFinTheme.colors
  // The pad and the system keyboard share the dock, so taking one gives up the other.
  val focusManager = LocalFocusManager.current
  val focusAmount = {
    focusManager.clearFocus()
    onFocusAmount()
  }
  val openSheet = { sheet: AddSheet ->
    focusManager.clearFocus()
    onOpenSheet(sheet)
  }
  val tint = when (state.type) {
    EntryType.Expense -> palette.accent
    EntryType.Income -> palette.positive
    EntryType.Transfer -> palette.transfer
  }

  FlowFinScreenScaffold(
    modifier = modifier,
    topBar = { FlowFinPageHeader(title = stringResource(R.string.add_tx_title), onBack = onBack) },
    bottomBar = {
      FlowFinFormDock(
        saveLabel = stringResource(R.string.add_tx_save),
        onSave = onSave,
        padVisible = state.amountFocused,
        onHidePad = onBlurAmount,
        blockedReason = state.blockedReason?.let { stringResource(it) },
        saving = state.submitting,
        pad = { FlowFinCalculatorPad(onKey = onKey, tint = tint, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) },
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState()),
    ) {
      FlowFinScopeTabs(
        options = EntryType.entries,
        selected = state.type,
        onSelect = onSelectType,
        label = { type ->
          stringResource(
            when (type) {
              EntryType.Expense -> R.string.add_tx_type_expense
              EntryType.Income -> R.string.add_tx_type_income
              EntryType.Transfer -> R.string.add_tx_type_transfer
            },
          )
        },
        indicatorColor = { type ->
          when (type) {
            EntryType.Expense -> palette.accent
            EntryType.Income -> palette.positive
            EntryType.Transfer -> palette.transfer
          }
        },
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
      )

      FlowFinAmountField(
        whole = state.amountWhole,
        label = stringResource(R.string.add_tx_field_amount),
        focused = state.amountFocused,
        onFocus = focusAmount,
        decimal = state.amountDecimal,
        expression = state.expression,
        tint = tint,
        empty = state.amount.value == null,
        modifier = Modifier.padding(horizontal = 24.dp),
      )

      Column(modifier = Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (state.type) {
          EntryType.Expense -> {
            AccountRow(stringResource(R.string.add_tx_field_from), state.selectedFrom()) { openSheet(AddSheet.FromAccount) }
            CategoryRow(state.selectedCategory(), state.type) { openSheet(AddSheet.Category) }
            // No budgets yet, nothing to choose: the row would only ever say "none".
            if (state.budgetOptions.isNotEmpty()) BudgetRow(state.selectedBudget()) { openSheet(AddSheet.Budget) }
          }
          EntryType.Income -> {
            AccountRow(stringResource(R.string.add_tx_field_to), state.selectedTo()) { openSheet(AddSheet.ToAccount) }
            CategoryRow(state.selectedCategory(), state.type) { openSheet(AddSheet.Category) }
          }
          EntryType.Transfer -> {
            AccountRow(stringResource(R.string.add_tx_field_from), state.selectedFrom()) { openSheet(AddSheet.FromAccount) }
            AccountRow(stringResource(R.string.add_tx_field_to), state.selectedTo()) { openSheet(AddSheet.ToAccount) }
          }
        }
        FlowFinFormRow(label = stringResource(R.string.add_tx_field_date), value = formatDate(state.date), onClick = { openSheet(AddSheet.Date) })
        FlowFinFormRow(
          label = stringResource(R.string.add_tx_field_note),
          value = state.note.ifBlank { null },
          placeholder = stringResource(R.string.add_tx_hint_note),
          onClick = { openSheet(AddSheet.Note) },
        )
      }
      Spacer(Modifier.height(16.dp))
    }
  }

  when (state.openSheet) {
    AddSheet.FromAccount -> AccountSheet(stringResource(R.string.add_tx_sheet_from_account), state.accountOptions, state.fromAccount.value, onDismissSheet, onPickFromAccount)
    AddSheet.ToAccount -> AccountSheet(stringResource(R.string.add_tx_sheet_to_account), state.accountOptions, state.toAccount.value, onDismissSheet, onPickToAccount)
    AddSheet.Category -> CategorySheet(state, onDismissSheet, onPickCategory)
    AddSheet.Budget -> BudgetSheet(state, onDismissSheet, onPickBudget)
    AddSheet.Date -> DateSheet(state.date, onDismissSheet, onPickDate)
    AddSheet.Note -> NoteSheet(state.note, onDismissSheet, onNoteChange)
    null -> Unit
  }
}

@Composable
private fun AccountRow(label: String, selected: AccountOption?, onClick: () -> Unit) {
  FlowFinFormRow(
    label = label,
    value = selected?.name,
    placeholder = stringResource(R.string.add_tx_hint_account),
    auxText = selected?.balance,
    leadingIcon = selected?.let { { FlowFinTileIcon(icon = categoryIcon(it.iconKey), tint = categoryColor(it.colorKey), size = 28.dp) } },
    onClick = onClick,
  )
}

@Composable
private fun CategoryRow(selected: CategoryOption?, type: EntryType, onClick: () -> Unit) {
  FlowFinFormRow(
    label = stringResource(R.string.add_tx_field_category),
    value = selected?.name,
    placeholder = stringResource(
      if (type == EntryType.Income) R.string.add_tx_hint_category_income else R.string.add_tx_hint_category,
    ),
    leadingIcon = selected?.let { { FlowFinTileIcon(icon = categoryIcon(it.iconKey), tint = categoryColor(it.colorKey), size = 28.dp) } },
    onClick = onClick,
  )
}

@Composable
private fun BudgetRow(selected: BudgetOption?, onClick: () -> Unit) {
  FlowFinFormRow(
    label = stringResource(R.string.add_tx_field_budget),
    value = selected?.name,
    placeholder = stringResource(R.string.add_tx_hint_budget),
    auxText = selected?.balance,
    leadingIcon = selected?.let { { FlowFinTileIcon(icon = categoryIcon(it.iconKey), tint = categoryColor(it.colorKey), size = 28.dp, dashed = true) } },
    onClick = onClick,
  )
}

/** Every budget, plus "No budget" for spending that comes straight out of Unassigned. */
@Composable
private fun BudgetSheet(state: AddTransactionUiState, onDismiss: () -> Unit, onPick: (EnvelopeId?) -> Unit) {
  FlowFinModalBottomSheet(onDismissRequest = onDismiss) {
    FlowFinSheetHeader(title = stringResource(R.string.add_tx_field_budget), onClose = onDismiss)
    state.budgetOptions.forEach { option ->
      FlowFinPickerRow(
        icon = categoryIcon(option.iconKey),
        name = option.name,
        selected = option.id == state.budget,
        onClick = { onPick(option.id) },
        amount = option.balance,
        tint = categoryColor(option.colorKey),
      )
    }
    FlowFinPickerRow(
      icon = categoryIcon("other"),
      name = stringResource(R.string.add_tx_budget_none),
      selected = state.budget == null,
      onClick = { onPick(null) },
    )
  }
}

@Composable
private fun AccountSheet(
  title: String,
  options: List<AccountOption>,
  selectedId: AccountId?,
  onDismiss: () -> Unit,
  onPick: (AccountId) -> Unit,
) {
  FlowFinModalBottomSheet(onDismissRequest = onDismiss) {
    FlowFinSheetHeader(title = title, onClose = onDismiss)
    options.forEach { option ->
      val tint = if (option.colorKey != null) categoryColor(option.colorKey) else null
      FlowFinPickerRow(
        icon = categoryIcon(option.iconKey),
        name = option.name,
        selected = option.id == selectedId,
        onClick = { onPick(option.id) },
        amount = option.balance,
        tint = tint,
      )
    }
  }
}

@Composable
private fun CategorySheet(state: AddTransactionUiState, onDismiss: () -> Unit, onPick: (CategoryId) -> Unit) {
  FlowFinModalBottomSheet(onDismissRequest = onDismiss) {
    FlowFinSheetHeader(title = stringResource(R.string.add_tx_field_category), onClose = onDismiss)
    state.categoryOptions.forEach { option ->
      val tint = if (option.colorKey != null) categoryColor(option.colorKey) else null
      FlowFinPickerRow(
        icon = categoryIcon(option.iconKey),
        name = option.name,
        selected = option.id == state.category.value,
        onClick = { onPick(option.id) },
        tint = tint,
      )
    }
  }
}

@Composable
private fun DateSheet(date: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
  FlowFinModalBottomSheet(onDismissRequest = onDismiss) {
    FlowFinSheetHeader(title = stringResource(R.string.add_tx_field_date), onClose = onDismiss)
    var month by remember { mutableStateOf(date) }
    FlowFinCalendar(
      month = month,
      onPreviousMonth = { month = month.minusMonth() },
      onNextMonth = { month = month.plus(1, DateTimeUnit.MONTH) },
      onSelectDate = onPick,
      selectedDate = date,
      modifier = Modifier.padding(16.dp),
    )
  }
}

@Composable
private fun NoteSheet(note: String, onDismiss: () -> Unit, onChange: (String) -> Unit) {
  FlowFinModalBottomSheet(onDismissRequest = onDismiss) {
    FlowFinSheetHeader(title = stringResource(R.string.add_tx_field_note), onClose = onDismiss, actionLabel = stringResource(R.string.add_tx_note_done), onAction = onDismiss)
    FlowFinTextField(
      value = note,
      onValueChange = onChange,
      placeholder = stringResource(R.string.add_tx_note_placeholder),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp, vertical = 8.dp),
    )
  }
}

private fun LocalDate.minusMonth(): LocalDate = plus(-1, DateTimeUnit.MONTH)

private fun formatDate(date: LocalDate): String =
  "${date.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} ${date.dayOfMonth}, ${date.year}"
