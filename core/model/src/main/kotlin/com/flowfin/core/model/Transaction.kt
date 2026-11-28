package com.flowfin.core.model

import kotlinx.datetime.Instant

/**
 * One row in the ledger — a movement of real money. [kind] discriminates the event
 * shape; which of [fromAccountId] / [toAccountId] / [categoryId] / [envelopeId] /
 * [debtId] are set follows from the kind (enforced by the database's per-kind CHECKs).
 *
 * [groupId] ties together rows written as one operation (a bill split, a withdrawal
 * and its fee); a row on its own is its own group. [source] says how the row got
 * here, and [filedBy] says what filed it when the user didn't confirm it by hand.
 */
data class Transaction(
  val id: TransactionId,
  val groupId: GroupId,
  val kind: TransactionKind,
  val fromAccountId: AccountId?,
  val toAccountId: AccountId?,
  val amount: Money,
  val categoryId: CategoryId?,
  val envelopeId: EnvelopeId?,
  val payee: String?,
  val note: String?,
  val recordedAt: Instant,
  val source: TransactionSource,
  val filedBy: FiledBy?,
  val recurringId: RecurringScheduleId?,
  val debtId: DebtId?,
  val createdAt: Instant,
  val updatedAt: Instant,
)

/** An amount with the date it was recorded — the raw input to a trend chart. */
data class DatedAmount(
  val recordedAt: Instant,
  val amount: Money,
)

/**
 * The intent to record a transaction, one variant per non-debt [TransactionKind].
 * Each variant carries exactly the fields its kind allows, so illegal shapes
 * (an INCOME with a `from`, a TRANSFER with a category) can't be constructed.
 *
 * The id, group and `created_at` / `updated_at` stamps are assigned by the data
 * layer; [recordedAt] is the user-facing date and is supplied here.
 *
 * Debt kinds (DEBT_BORROW / LEND / REPAY_*) are written by the debts aggregate.
 */
sealed interface TransactionDraft {
  val kind: TransactionKind
  val amount: Money
  val recordedAt: Instant

  data class Income(
    val to: AccountId,
    override val amount: Money,
    val category: CategoryId,
    val note: String?,
    override val recordedAt: Instant,
    val payee: String? = null,
  ) : TransactionDraft {
    override val kind: TransactionKind get() = TransactionKind.INCOME
  }

  /** Money spent out of a real account. [envelope] is the budget it draws on, or
   *  null for unbudgeted spending — callers default it from the category. */
  data class Expense(
    val from: AccountId,
    override val amount: Money,
    val category: CategoryId,
    val envelope: EnvelopeId?,
    val note: String?,
    override val recordedAt: Instant,
    val payee: String? = null,
  ) : TransactionDraft {
    override val kind: TransactionKind get() = TransactionKind.EXPENSE
  }

  /** Money returned for something bought: back into [to], credited to [envelope]. */
  data class Refund(
    val to: AccountId,
    override val amount: Money,
    val category: CategoryId,
    val envelope: EnvelopeId?,
    val note: String?,
    override val recordedAt: Instant,
    val payee: String? = null,
  ) : TransactionDraft {
    override val kind: TransactionKind get() = TransactionKind.REFUND
  }

  /** Money moved between two of your accounts. [envelope] is set only when it
   *  leaves the budget for an off-budget account (a savings goal). */
  data class Transfer(
    val from: AccountId,
    val to: AccountId,
    override val amount: Money,
    val note: String?,
    override val recordedAt: Instant,
    val envelope: EnvelopeId? = null,
  ) : TransactionDraft {
    override val kind: TransactionKind get() = TransactionKind.TRANSFER
  }

  /** A correction bringing [account] in line with reality — a cash count or a
   *  bank's own balance. [direction] says which way the balance moves. */
  data class Adjustment(
    val account: AccountId,
    val direction: AdjustmentDirection,
    override val amount: Money,
    val note: String?,
    override val recordedAt: Instant,
  ) : TransactionDraft {
    override val kind: TransactionKind get() = TransactionKind.ADJUSTMENT
  }
}

/** Which way an [TransactionDraft.Adjustment] moves the balance. */
enum class AdjustmentDirection { Up, Down }
