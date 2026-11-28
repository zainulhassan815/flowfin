package com.flowfin.feature.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowfin.core.domain.repository.AccountRepository
import com.flowfin.core.domain.repository.CategoryRepository
import com.flowfin.core.domain.repository.DebtRepository
import com.flowfin.core.domain.repository.EnvelopeRepository
import com.flowfin.core.domain.repository.TransactionRepository
import com.flowfin.core.model.Assignment
import com.flowfin.core.model.Category
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.Money
import com.flowfin.core.resources.R
import com.flowfin.core.ui.MoneyFormatter
import com.flowfin.core.ui.UiText
import com.flowfin.core.ui.colorKey
import com.flowfin.core.ui.dateLabel
import com.flowfin.core.ui.iconKey
import com.flowfin.core.ui.monthShortLabel
import com.flowfin.core.ui.toRowUi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/**
 * Drives a budget's detail, drawn with Account detail's screen: the envelope's
 * hero (what's left), this month's strip — money assigned in against money spent —
 * and the rows that drew on it, newest first. Everything is computed on read.
 *
 * Funding history (the assignments themselves) isn't in the ledger list yet; the
 * strip's "in" figure carries it until Budget detail gets its own design (FLO-35).
 */
class BudgetDetailViewModel(
  private val envelopeId: EnvelopeId,
  envelopes: EnvelopeRepository,
  accounts: AccountRepository,
  transactions: TransactionRepository,
  categories: CategoryRepository,
  debts: DebtRepository,
  clock: Clock,
  private val money: MoneyFormatter,
) : ViewModel() {

  private val now = clock.now()
  private val zone = TimeZone.currentSystemDefault()
  private val today = now.toLocalDateTime(zone).date
  private val monthStart = LocalDate(today.year, today.month, 1).atStartOfDayIn(zone)
  private val monthLabel = monthShortLabel(today)

  val uiState: StateFlow<AccountDetailUiState> = combine(
    combine(envelopes.observeBalances(), envelopes.observeSpentSince(monthStart), ::Pair),
    envelopes.observeAssignments(envelopeId, ASSIGNMENT_LIMIT),
    transactions.observeByEnvelope(envelopeId, ACTIVITY_LIMIT),
    combine(accounts.observeBalances(), categories.observeAll(), debts.observePersonNames(), ::Triple),
  ) { (balances, spentThisMonth), assignments, feed, (accountBalances, categoryList, debtPersons) ->
    val self = balances.firstOrNull { it.envelope.id == envelopeId } ?: return@combine AccountDetailUiState.NotFound
    val envelope = self.envelope
    val accountsById = accountBalances.associate { it.account.id to it.account }
    val categoriesById = categoryList.associateBy(Category::id)
    val assignedIn = assignments.netInto(envelopeId)
    val spent = spentThisMonth[envelopeId] ?: Money.ZERO

    AccountDetailUiState.Content(
      name = envelope.name,
      typeLabel = UiText.Res(R.string.account_detail_type_budget),
      typeTag = UiText.Res(R.string.account_detail_tag_budget),
      meta = "",
      iconKey = envelope.iconKey(),
      colorKey = envelope.colorKey(),
      isBudget = true,
      currency = money.symbol,
      balanceWhole = money.whole(self.balance),
      balanceDecimal = money.fraction(self.balance),
      noActivity = feed.isEmpty() && assignments.isEmpty(),
      flow = flowUi(assignedIn, spent),
      activity = feed
        .groupBy { it.recordedAt.toLocalDateTime(zone).date }
        .map { (date, rows) ->
          TxGroup(dateLabel(date, today), rows.map { it.toRowUi(accountsById, categoriesById, money, debtPersons = debtPersons) })
        },
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AccountDetailUiState.Loading)

  /** Assigned into the envelope this month, net of anything moved out of it. */
  private fun List<Assignment>.netInto(id: EnvelopeId): Money =
    filter { it.recordedAt >= monthStart }.fold(Money.ZERO) { sum, a ->
      when (id) {
        a.toEnvelopeId -> sum + a.amount
        a.fromEnvelopeId -> sum - a.amount
        else -> sum
      }
    }

  private fun flowUi(inflow: Money, outflow: Money): FlowUi? {
    if (inflow.isZero && outflow.isZero) return null
    val net = inflow - outflow
    val sign = when {
      net.isPositive -> FlowSign.Up
      net.isNegative -> FlowSign.Down
      else -> FlowSign.Flat
    }
    val netText = (if (net.isPositive) "+" else "") + money.whole(net)
    return FlowUi(month = monthLabel, inflow = money.whole(inflow), outflow = money.whole(outflow), net = netText, netSign = sign)
  }
}

private const val ACTIVITY_LIMIT = 100L
private const val ASSIGNMENT_LIMIT = 200L
private const val STOP_TIMEOUT_MS = 5_000L
