package com.flowfin.core.model

import kotlinx.datetime.Instant

/**
 * A template fired on a [recurrence]. INCOME and EXPENSE schedules fire ledger rows;
 * an ASSIGN schedule — a budget's monthly funding — fires an [Assignment] into
 * [envelopeId]. Either way the firing carries this schedule's id. "Pending" is
 * computed ([status] == ACTIVE and [nextDueAt] ≤ now), not stored.
 *
 * [amountIsEstimate] marks a bill whose amount varies (electricity), so a captured
 * payment can match it within a tolerance. Use [RecurringDraft] to create one.
 */
data class RecurringSchedule(
  val id: RecurringScheduleId,
  val name: String,
  val kind: RecurringKind,
  val amount: Money,
  val amountIsEstimate: Boolean,
  val fromAccountId: AccountId?,
  val toAccountId: AccountId?,
  val categoryId: CategoryId?,
  val envelopeId: EnvelopeId?,
  val recurrence: Recurrence,
  val nextDueAt: Instant,
  val status: RecurringStatus,
  val pausedAt: Instant?,
  val createdAt: Instant,
  val updatedAt: Instant,
) {
  val isActive: Boolean get() = status == RecurringStatus.ACTIVE

  /** Money actually leaving your accounts. Funding a budget isn't spending — it
   *  gives money you still hold a job — so it is deliberately not an expense. */
  val isExpense: Boolean get() = kind == RecurringKind.EXPENSE
}

/**
 * The intent to create a schedule. Like [TransactionDraft], a variant per fireable
 * kind, carrying exactly the fields that kind needs.
 */
sealed interface RecurringDraft {
  val name: String
  val amount: Money
  val recurrence: Recurrence

  data class Income(
    override val name: String,
    override val amount: Money,
    override val recurrence: Recurrence,
    val toAccount: AccountId,
    val category: CategoryId,
  ) : RecurringDraft

  data class Expense(
    override val name: String,
    override val amount: Money,
    override val recurrence: Recurrence,
    val fromAccount: AccountId,
    val category: CategoryId,
    val envelope: EnvelopeId?,
    val amountIsEstimate: Boolean = false,
  ) : RecurringDraft

  /** A budget's funding schedule: [amount] is assigned to [toEnvelope] on a cadence.
   *  No account and no category — nothing moves, money gets a job. */
  data class Assign(
    override val name: String,
    override val amount: Money,
    override val recurrence: Recurrence,
    val toEnvelope: EnvelopeId,
  ) : RecurringDraft
}
