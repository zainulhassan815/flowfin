package com.flowfin.core.model

/**
 * Schema-level enums. Constant names are the strings stored on disk and
 * mirror the `TEXT CHECK`-constrained columns in the `.sq` files exactly.
 */

/** What kind of place an account is. Drives defaults (icon), and tells a parser how
 *  to read a message: a CARD's reported figure is available limit, not balance. */
enum class AccountSubtype { BANK, CASH, WALLET, CARD, SAVINGS, OTHER }

/** Whether a new account of this type counts toward the budget unless the user says
 *  otherwise: savings are put away, so their money isn't offered to envelopes. */
val AccountSubtype.inBudgetByDefault: Boolean get() = this != AccountSubtype.SAVINGS

enum class CategoryScope { EXPENSE, INCOME }

enum class DebtDirection { I_OWE, OWED_TO_ME }

enum class DebtStatus { ACTIVE, SETTLED }

enum class RecurringStatus { ACTIVE, PAUSED }

enum class Cadence { WEEKLY, MONTHLY, YEARLY }

enum class TransactionKind {
  INCOME,
  EXPENSE,
  REFUND,
  TRANSFER,
  ADJUSTMENT,
  DEBT_BORROW,
  DEBT_LEND,
  DEBT_REPAY_OUT,
  DEBT_REPAY_IN,
}

/** The three things a schedule can fire: income, an expense, or a budget's funding. */
enum class RecurringKind { INCOME, EXPENSE, ASSIGN }

/** How a ledger row got there. */
enum class TransactionSource { MANUAL, CAPTURE, RECURRING, IMPORT, SYSTEM }

/** Where a captured signal came from. */
enum class CaptureChannel { SMS, NOTIFICATION, RECEIPT, SHARE, IMPORT }

/** What became of a capture. A DRAFT waits for the user; FILED wrote ledger rows. */
enum class CaptureStatus { DRAFT, FILED, DISMISSED, DUPLICATE, IGNORED }

/** Who reported a balance checkpoint: a captured message, or the user counting cash. */
enum class CheckpointSource { CAPTURE, COUNT }
