package com.flowfin.feature.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowfin.core.domain.repository.AccountRepository
import com.flowfin.core.domain.usecase.ObserveBudgetStatus
import com.flowfin.core.model.AccountBalance
import com.flowfin.core.model.BudgetPeriod
import com.flowfin.core.model.BudgetStatus
import com.flowfin.core.model.EnvelopeBalance
import com.flowfin.core.model.Money
import com.flowfin.core.resources.R
import com.flowfin.core.ui.BudgetProgressUi
import com.flowfin.core.ui.MoneyFormatter
import com.flowfin.core.ui.UiText
import com.flowfin.core.ui.toCardUi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Drives the Accounts tab: the total-holdings hero with its Real / Budget / count
 * breakdown, and the two card sections. Budget cards carry envelope progress,
 * which comes from [ObserveBudgetStatus] rather than being computed here — the
 * daily notification pass reads the same figures.
 */
class AccountsListViewModel(
  accounts: AccountRepository,
  budgetStatus: ObserveBudgetStatus,
  private val money: MoneyFormatter,
) : ViewModel() {

  val uiState: StateFlow<AccountsListUiState> = combine(
    accounts.observeBalances(),
    budgetStatus(),
  ) { balances, budgets ->
    buildState(balances, budgets)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AccountsListUiState.Loading)

  private fun buildState(
    balances: List<AccountBalance>,
    budgets: List<BudgetStatus>,
  ): AccountsListUiState {
    if (balances.isEmpty()) return AccountsListUiState.Empty

    // Accounts hold all the money; budgets are labels on part of it, so the total
    // is the accounts alone and the budget figure is a share of it, not added to it.
    val total = balances.fold(Money.ZERO) { sum, b -> sum + b.balance }
    val budgeted = budgets.fold(Money.ZERO) { sum, b -> sum + b.remaining }

    return AccountsListUiState.Content(
      currency = money.symbol,
      totalWhole = money.whole(total),
      totalDecimal = money.fraction(total),
      realTotal = money.displayWhole(total),
      budgetTotal = money.displayWhole(budgeted),
      accountCount = balances.size,
      real = balances.map { it.toCardUi(money) },
      budgets = budgets.map { EnvelopeBalance(it.envelope, it.remaining).toCardUi(money, progress = it.toProgressUi()) },
    )
  }

  private fun BudgetStatus.toProgressUi() = BudgetProgressUi(
    spent = money.displayWhole(spent),
    caption = UiText.Res(
      when (period) {
        BudgetPeriod.MONTH -> R.string.budget_progress_month
        BudgetPeriod.LIFETIME -> R.string.budget_progress_lifetime
      },
      listOf(money.displayWhole(funded)),
    ),
    fraction = fraction,
  )
}

private const val STOP_TIMEOUT_MS = 5_000L
