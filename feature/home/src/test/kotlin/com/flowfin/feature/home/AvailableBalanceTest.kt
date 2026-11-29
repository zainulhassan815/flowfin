package com.flowfin.feature.home

import com.flowfin.core.model.Account
import com.flowfin.core.model.AccountBalance
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.Money
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class AvailableBalanceTest {

  @Test
  fun `money kept out of the budget isn't available`() {
    val balances = listOf(
      balance(AccountSubtype.BANK, inBudget = true, Money(150_000_00)),
      balance(AccountSubtype.CASH, inBudget = true, Money(6_000_00)),
      balance(AccountSubtype.SAVINGS, inBudget = false, Money(500_000_00)),
    )
    assertEquals(Money(156_000_00), availableBalance(balances))
  }

  @Test
  fun `savings the user chose to count are available`() {
    val balances = listOf(balance(AccountSubtype.SAVINGS, inBudget = true, Money(500_000_00)))
    assertEquals(Money(500_000_00), availableBalance(balances))
  }

  private fun balance(subtype: AccountSubtype, inBudget: Boolean, amount: Money): AccountBalance {
    val at = Instant.fromEpochMilliseconds(0)
    return AccountBalance(
      account = Account(
        id = AccountId(Uuid.random()),
        name = subtype.name,
        subtype = subtype,
        inBudget = inBudget,
        currency = "PKR",
        openingBalance = amount,
        openingBalanceAt = at,
        color = null,
        icon = null,
        displayOrder = 0,
        createdAt = at,
        updatedAt = at,
        archivedAt = null,
      ),
      balance = amount,
    )
  }
}
