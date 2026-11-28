package com.flowfin.core.ui

import com.flowfin.core.designsystem.component.BudgetProgress
import com.flowfin.core.designsystem.component.TransactionKind
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.TransactionId

/**
 * Display models shared by feature ViewModels. Money is already formatted to
 * strings; `iconKey`/`colorKey` are resolved to icons/colors by the screen via
 * [categoryIcon] / [categoryColor]. [TxRowUi.kind] is the design-system row kind
 * (the 3-way colour bucket), already mapped from the domain kind. [TxRowUi.name] is
 * a [UiText] because it may be either a user-named category or an app-owned kind
 * label (Transfer, Refund, …) that has to come from resources.
 */

/** What a card stands for — an account, or a budget envelope — so a tap can route to the right detail. */
sealed interface CardId {
  data class Account(val id: AccountId) : CardId
  data class Budget(val id: EnvelopeId) : CardId
}

data class AccountCardUi(
  val id: CardId,
  val name: String,
  val meta: String,
  val balanceWhole: String,
  val balanceDecimal: String,
  val iconKey: String?,
  val colorKey: String?,
  val isBudget: Boolean,
  /** Set for budget envelopes shown as boxed cards (spend vs. funded); null elsewhere. */
  val progress: BudgetProgressUi? = null,
)

/**
 * [BudgetProgress] before its caption has a Context to be resolved against —
 * whether an envelope is measured against this month or its lifetime is a domain
 * fact, and the sentence that says so lives in resources.
 */
data class BudgetProgressUi(
  val spent: String,
  val caption: UiText,
  val fraction: Float,
)

data class TxRowUi(
  val id: TransactionId,
  val name: UiText,
  val meta: String,
  val amount: String,
  val decimal: String,
  val kind: TransactionKind,
  val iconKey: String?,
  val colorKey: String?,
)
