package com.flowfin.core.model

import kotlinx.datetime.Instant

/**
 * A place real money sits — a bank, cash, a wallet, a card, savings. Budgets are
 * not accounts; they're [Envelope]s, labels on the pool of money.
 *
 * [inBudget] decides whether this account's money is part of that pool. Savings
 * or committee accounts are usually tracked but kept out of it.
 *
 * [openingBalance] is the balance *as of* [openingBalanceAt]. Rows recorded
 * before that are history: they appear in reports but not in the balance.
 * The balance itself is computed on read — see [AccountBalance].
 */
data class Account(
  val id: AccountId,
  val name: String,
  val subtype: AccountSubtype,
  val inBudget: Boolean,
  val currency: String,
  val openingBalance: Money,
  val openingBalanceAt: Instant,
  val color: String?,
  val icon: String?,
  val displayOrder: Int,
  val createdAt: Instant,
  val updatedAt: Instant,
  val archivedAt: Instant?,
) {
  val isArchived: Boolean get() = archivedAt != null
}

/** An [Account] paired with its computed balance (opening + Σin − Σout since the opening). */
data class AccountBalance(
  val account: Account,
  val balance: Money,
)

/**
 * One account's movement over a window — the In / Out / Net strip on Account
 * detail. [inflow] sums rows where the account received, [outflow] where it
 * paid; [net] (inflow − outflow) is exactly the balance change over the window.
 */
data class AccountFlow(
  val inflow: Money,
  val outflow: Money,
) {
  val net: Money get() = inflow - outflow
}
