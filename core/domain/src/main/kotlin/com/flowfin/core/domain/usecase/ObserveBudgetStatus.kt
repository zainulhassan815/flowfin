package com.flowfin.core.domain.usecase

import com.flowfin.core.domain.repository.EnvelopeRepository
import com.flowfin.core.domain.repository.RecurringRepository
import com.flowfin.core.model.BudgetPeriod
import com.flowfin.core.model.BudgetStatus
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.Money
import com.flowfin.core.model.Recurrence
import com.flowfin.core.model.RecurringKind
import com.flowfin.core.model.RecurringSchedule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/**
 * Every budget envelope with the figures that describe it. The Accounts list
 * draws a card from each; the daily notification pass decides whether one has
 * crossed a threshold. Same numbers, one definition.
 *
 * A budget with a monthly figure — a monthly funding schedule, or failing that a
 * monthly target — is read against this month. One without keeps the lifetime
 * picture. Computed on read, like every other balance in the app.
 */
class ObserveBudgetStatus(
  private val envelopes: EnvelopeRepository,
  private val recurring: RecurringRepository,
  private val clock: Clock,
  private val zone: TimeZone,
) {

  operator fun invoke(): Flow<List<BudgetStatus>> = flow {
    // Fixed when collection starts rather than per emission: the boundary only
    // moves at midnight on the 1st, and every collector here is short-lived.
    val monthStart = clock.now().toLocalDateTime(zone).date.let { LocalDate(it.year, it.month, 1) }
      .atStartOfDayIn(zone)

    emitAll(
      combine(
        envelopes.observeBalances(),
        envelopes.observeSpentSince(Instant.DISTANT_PAST),
        envelopes.observeSpentSince(monthStart),
        recurring.observeActive(),
      ) { balances, allTime, thisMonth, schedules ->
        val monthlyFunding = schedules.monthlyFundingByEnvelope()
        balances.map { balance ->
          val envelope = balance.envelope
          val monthly = monthlyFunding[envelope.id] ?: envelope.monthlyTarget
          if (monthly != null) {
            BudgetStatus(
              envelope = envelope,
              remaining = balance.balance,
              spent = thisMonth[envelope.id] ?: Money.ZERO,
              funded = monthly,
              period = BudgetPeriod.MONTH,
            )
          } else {
            val spent = allTime[envelope.id] ?: Money.ZERO
            BudgetStatus(
              envelope = envelope,
              remaining = balance.balance,
              spent = spent,
              funded = balance.balance + spent,
              period = BudgetPeriod.LIFETIME,
            )
          }
        }
      },
    )
  }
}

/**
 * What each envelope is scheduled to receive in a month, summed over its funding
 * schedules. Only monthly ones count: a converted weekly figure presented as "this
 * month" would be a different number wearing the same label.
 */
private fun List<RecurringSchedule>.monthlyFundingByEnvelope(): Map<EnvelopeId, Money> =
  filter { it.kind == RecurringKind.ASSIGN && it.recurrence is Recurrence.Monthly }
    .mapNotNull { schedule -> schedule.envelopeId?.let { it to schedule.amount } }
    .groupingBy { it.first }
    .fold(Money.ZERO) { sum, (_, amount) -> sum + amount }
