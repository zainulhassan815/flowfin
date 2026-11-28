package com.flowfin.feature.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.Either
import com.flowfin.core.designsystem.component.CalculatorKey
import com.flowfin.core.domain.repository.CategoryRepository
import com.flowfin.core.domain.repository.EnvelopeRepository
import com.flowfin.core.domain.usecase.CreateEnvelope
import com.flowfin.core.domain.usecase.CreateRecurringSchedule
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.Envelope
import com.flowfin.core.model.Recurrence
import com.flowfin.core.model.RecurringDraft
import com.flowfin.core.resources.R
import com.flowfin.core.ui.CalculatorState
import com.flowfin.core.ui.MoneyFormatter
import com.flowfin.core.ui.UiText
import com.flowfin.core.ui.monthShortLabel
import com.flowfin.core.ui.press
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Drives the Add-Budget form.
 *
 * Saving does up to three things, in order, because a budget nobody funds is an
 * empty envelope: create it (pointing the chosen categories at it), attach its
 * monthly funding schedule, and optionally fund it once immediately. The budget is the only one of the three that can't be
 * skipped — if a follow-up fails the budget still exists, and the user is told.
 */
class AddBudgetViewModel(
  private val createEnvelope: CreateEnvelope,
  private val createRecurringSchedule: CreateRecurringSchedule,
  private val envelopes: EnvelopeRepository,
  categories: CategoryRepository,
  private val money: MoneyFormatter,
  private val clock: Clock,
  private val zone: TimeZone,
) : ViewModel() {

  private val form = MutableStateFlow(AddBudgetUiState(currency = money.symbol))

  private val effectChannel = Channel<AddBudgetEffect>(Channel.BUFFERED)
  val effects = effectChannel.receiveAsFlow()

  val uiState: StateFlow<AddBudgetUiState> = combine(
    form,
    categories.observeByScope(CategoryScope.EXPENSE),
    envelopes.observeActive(),
  ) { current, categoryList, envelopeList ->
    val envelopeNames = envelopeList.associate { it.id to it.name }
    // Skip the live duplicate check while submitting: the budget we just created
    // lands in the list before navigation finishes, flashing its own name as taken.
    val nameError = if (current.submitting) null else nameErrorFor(current.name, envelopeList)
    current.copy(
      categoryOptions = categoryList.map { category ->
        BudgetCategoryOption(
          id = category.id,
          name = category.name,
          iconKey = category.icon,
          colorKey = category.color,
          currentBudget = category.defaultEnvelopeId?.let(envelopeNames::get),
        )
      },
      nameError = nameError,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), form.value.withNextRefill())

  fun onNameChange(text: String) = form.update { it.copy(name = text) }

  fun onSelectIcon(key: String) = form.update { it.copy(iconKey = key) }

  fun onSelectColor(key: String) = form.update { it.copy(colorKey = key) }

  /** Categories are a set: tapping one toggles it, and the sheet stays open. */
  fun onToggleCategory(id: CategoryId) = form.update {
    it.copy(categories = if (id in it.categories) it.categories - id else it.categories + id)
  }

  fun onToggleRefill() = form.update { it.copy(refillMonthly = !it.refillMonthly).withNextRefill() }

  fun onSelectRefillDay(day: Int) = form.update { it.copy(refillDay = day, openSheet = null).withNextRefill() }

  fun onToggleFundNow() = form.update { it.copy(fundNow = !it.fundNow) }

  fun onOpenSheet(sheet: AddBudgetSheet) = form.update { it.copy(openSheet = sheet, amountFocused = false) }

  fun onDismissSheet() = form.update { it.copy(openSheet = null) }

  /** Focusing the amount is what raises the keypad — see `FlowFinFormDock`. */
  fun onFocusAmount() = form.update { it.copy(amountFocused = true, openSheet = null) }

  fun onBlurAmount() = form.update { it.copy(amountFocused = false) }

  fun onKey(key: CalculatorKey) = form.update { it.withCalculator(it.calculator.press(key)) }

  fun save() {
    // Gate on the raw form, not on `canSave`: `nameError` is derived in the uiState
    // combine and never written back here, so reading it off `form` would leave Save
    // permanently blocked. CreateEnvelope remains the authority on duplicate names.
    val state = form.value
    val amount = state.calculator.settled().value
    if (state.name.isBlank() || amount == null || !amount.isPositive || state.submitting) return
    form.update { it.copy(submitting = true) }

    viewModelScope.launch {
      val created = createEnvelope(
        name = state.name.trim(),
        categoryIds = state.categories.toList(),
        color = state.colorKey,
        icon = state.iconKey,
      )
      when (created) {
        is Either.Left -> {
          form.update { it.copy(submitting = false) }
          effectChannel.send(AddBudgetEffect.ShowMessage(UiText.Res(R.string.add_budget_error_generic)))
        }

        is Either.Right -> {
          // The envelope exists from here on. The schedule and the first funding are
          // additive: if either fails the budget is still real, so we don't pretend
          // the whole save failed.
          val envelope = created.value
          if (state.refillMonthly) {
            createRecurringSchedule(
              RecurringDraft.Assign(
                name = envelope.name,
                amount = amount,
                recurrence = Recurrence.Monthly(state.refillDay),
                toEnvelope = envelope.id,
              ),
            )
          }
          if (state.fundNow) {
            envelopes.assign(from = null, to = envelope.id, amount = amount, recordedAt = clock.now(), note = null)
          }
          effectChannel.send(AddBudgetEffect.NavigateBack)
        }
      }
    }
  }

  private fun nameErrorFor(name: String, existing: List<Envelope>): NameError? {
    val trimmed = name.trim()
    return when {
      trimmed.isEmpty() -> NameError.Blank
      existing.any { it.name == trimmed } -> NameError.Taken
      else -> null
    }
  }

  private fun AddBudgetUiState.withCalculator(next: CalculatorState): AddBudgetUiState = copy(
    calculator = next,
    amountWhole = money.group(next.wholeDigits.toLong()),
    amountDecimal = next.decimalPart,
    expression = next.expression { money.group(it.toLong()) },
    amount = next.settled().value,
  )

  /** The consequence of the chosen day, shown under it — "1 Oct 2026 · in 30 days". */
  private fun AddBudgetUiState.withNextRefill(): AddBudgetUiState {
    if (!refillMonthly) return copy(nextRefill = null)
    val now = clock.now()
    val next = Recurrence.Monthly(refillDay).nextDueAfter(now, zone).toLocalDateTime(zone).date
    val today = now.toLocalDateTime(zone).date
    val inDays = next.toEpochDays() - today.toEpochDays()
    return copy(
      nextRefill = UiText.Plural(
        R.plurals.recurring_due_in,
        inDays,
        listOf(next.dayOfMonth, UiText.Raw(monthShortLabel(next)), inDays),
      ),
    )
  }
}

private const val STOP_TIMEOUT_MS = 5_000L
