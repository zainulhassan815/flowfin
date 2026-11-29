package com.flowfin.core.domain.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.flowfin.core.domain.error.AccountError
import com.flowfin.core.domain.repository.AccountRepository
import com.flowfin.core.model.Account
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.Money
import com.flowfin.core.model.inBudgetByDefault
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

/**
 * Creates an account — a place real money sits. PKR at launch.
 *
 * [openingBalance] is the balance as of [openingBalanceAt], which defaults to now:
 * rows recorded earlier are history and don't count toward the balance.
 */
class CreateRealAccount(
  private val accounts: AccountRepository,
  private val clock: Clock = Clock.System,
) {
  suspend operator fun invoke(
    name: String,
    subtype: AccountSubtype = AccountSubtype.BANK,
    inBudget: Boolean = subtype.inBudgetByDefault,
    currency: String = "PKR",
    openingBalance: Money = Money.ZERO,
    openingBalanceAt: Instant? = null,
    color: String? = null,
    icon: String? = null,
    displayOrder: Int = 0,
  ): Either<AccountError, Account> = either {
    ensure(name.isNotBlank()) { AccountError.NameBlank }
    accounts.create(
      name = name.trim(),
      subtype = subtype,
      inBudget = inBudget,
      currency = currency,
      openingBalance = openingBalance,
      openingBalanceAt = openingBalanceAt ?: clock.now(),
      color = color,
      icon = icon,
      displayOrder = displayOrder,
    ).bind()
  }
}
