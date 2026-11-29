package com.flowfin.feature.accounts

import androidx.annotation.StringRes
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.Money
import com.flowfin.core.model.inBudgetByDefault
import com.flowfin.core.resources.R
import com.flowfin.core.ui.CalculatorState
import kotlinx.datetime.LocalDate

@get:StringRes
val AccountSubtype.labelRes: Int
  get() = when (this) {
    AccountSubtype.BANK -> R.string.account_kind_bank
    AccountSubtype.CASH -> R.string.account_kind_cash
    AccountSubtype.WALLET -> R.string.account_kind_mobile
    AccountSubtype.CARD -> R.string.account_kind_card
    AccountSubtype.SAVINGS -> R.string.account_kind_savings
    AccountSubtype.OTHER -> R.string.account_kind_other
  }

@get:StringRes
val AccountSubtype.nameHintRes: Int
  get() = when (this) {
    AccountSubtype.BANK -> R.string.add_account_name_hint_bank
    AccountSubtype.CASH -> R.string.add_account_name_hint_cash
    AccountSubtype.WALLET -> R.string.add_account_name_hint_mobile
    AccountSubtype.CARD -> R.string.add_account_name_hint_card
    AccountSubtype.SAVINGS -> R.string.add_account_name_hint_savings
    AccountSubtype.OTHER -> R.string.add_account_name_hint_other
  }

/** Resolved by `categoryIcon` / `categoryColor` in core:ui. The type seeds the icon
 *  and colour; the colour can then be changed, the icon follows the type. */
val AccountSubtype.iconKey: String
  get() = when (this) {
    AccountSubtype.BANK -> "bank"
    AccountSubtype.CASH -> "wallet"
    AccountSubtype.WALLET -> "mobile"
    AccountSubtype.CARD -> "card"
    AccountSubtype.SAVINGS -> "savings"
    AccountSubtype.OTHER -> "other"
  }

val AccountSubtype.colorKey: String
  get() = when (this) {
    AccountSubtype.BANK -> "bank"
    AccountSubtype.CASH -> "cash"
    AccountSubtype.WALLET -> "mobile"
    AccountSubtype.CARD -> "subs"
    AccountSubtype.SAVINGS -> "salary"
    AccountSubtype.OTHER -> "other"
  }

/** [Blank] only disables Save (no scary error); [Taken] surfaces an inline message. */
enum class NameError { Blank, Taken }

/**
 * The Add-Account form. [nameError] is recomputed live in the ViewModel against
 * existing accounts.
 */
data class AddAccountUiState(
  val currency: String,
  /** The day the form opened; the opening balance can be dated back, never forward. */
  val today: LocalDate,
  val name: String = "",
  val type: AccountSubtype = AccountSubtype.BANK,
  /** Follows [type]'s default each time the type changes; the switch overrides it. */
  val inBudget: Boolean = type.inBudgetByDefault,
  /** The day [openingBalance] is true as of. Rows recorded before it are history. */
  val openingDate: LocalDate = today,
  /** Null until the user picks one — then it overrides [AccountSubtype.colorKey]. */
  val colorKey: String? = null,
  val calculator: CalculatorState = CalculatorState(),
  val amountWhole: String = "0",
  val amountDecimal: String? = null,
  val expression: String? = null,
  val openingBalance: Money? = null,
  /** A thing you name, so the form opens on the name with the pad down. */
  val amountFocused: Boolean = false,
  val nameError: NameError? = NameError.Blank,
  val submitting: Boolean = false,
) {
  val canSave: Boolean get() = nameError == null && !submitting

  /** What a blocked Save says instead of sitting inert. An opening balance of zero
   *  is legitimate — a fresh envelope of cash — so it never blocks. */
  @get:StringRes
  val blockedReason: Int?
    get() = when (nameError) {
      NameError.Blank -> R.string.add_account_blocked_name
      NameError.Taken -> R.string.add_account_blocked_taken
      null -> null
    }
}

/**
 * The tints a real account can take. Kind seeds one; this lets the user differ.
 *
 * `edu` is deliberately absent: it is #2C7B87 to `bank`'s #2F7C8E, which is the same
 * teal to any eye, and two swatches you can't tell apart are two cells that do the
 * same thing.
 */
val ACCOUNT_COLOR_KEYS = listOf("bank", "cash", "mobile", "salary", "transport", "shop", "health", "subs", "other")
