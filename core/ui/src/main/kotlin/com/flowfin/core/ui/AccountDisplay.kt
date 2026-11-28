package com.flowfin.core.ui

import com.flowfin.core.model.Account
import com.flowfin.core.model.AccountBalance
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.Envelope
import com.flowfin.core.model.EnvelopeBalance

/**
 * Display mapping for accounts and budgets, shared by every surface that shows
 * one (Home, Accounts list, detail screens). The icon/colour key defaults live
 * here so they stay in lockstep — features pass the keys to `categoryIcon` /
 * `categoryColor`.
 */

/** Stored icon key, or the subtype's default. */
fun Account.iconKey(): String = icon ?: when (subtype) {
  AccountSubtype.CASH, AccountSubtype.WALLET -> "wallet"
  else -> "bank"
}

/** Stored colour key, or the subtype's default. */
fun Account.colorKey(): String = color ?: if (subtype == AccountSubtype.CASH) "cash" else "bank"

/** A budget's icon key, defaulting to an envelope/wallet. */
fun Envelope.iconKey(): String = icon ?: "wallet"

/** A budget's colour key. */
fun Envelope.colorKey(): String = color ?: "other"

/** Maps an [AccountBalance] to its display card. */
fun AccountBalance.toCardUi(money: MoneyFormatter): AccountCardUi = AccountCardUi(
  id = CardId.Account(account.id),
  name = account.name,
  meta = "",
  balanceWhole = money.whole(balance),
  balanceDecimal = money.fraction(balance),
  iconKey = account.iconKey(),
  colorKey = account.colorKey(),
  isBudget = false,
)

/**
 * Maps an [EnvelopeBalance] to its display card. [progress] is set for budgets shown
 * as boxed cards (spend vs. funded) and defaults to none.
 */
fun EnvelopeBalance.toCardUi(money: MoneyFormatter, progress: BudgetProgressUi? = null): AccountCardUi = AccountCardUi(
  id = CardId.Budget(envelope.id),
  name = envelope.name,
  meta = "",
  balanceWhole = money.whole(balance),
  balanceDecimal = money.fraction(balance),
  iconKey = envelope.iconKey(),
  colorKey = envelope.colorKey(),
  isBudget = true,
  progress = progress,
)
