package com.flowfin.core.data

import app.cash.turbine.test
import com.flowfin.core.domain.error.AccountError
import com.flowfin.core.domain.usecase.CreateRealAccount
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.Money
import com.flowfin.core.model.TransactionDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class AccountRepositoryTest {

  private val at = Instant.fromEpochMilliseconds(1_700_000_000_000)
  private val db = inMemoryDatabase()
  private val accounts = AccountRepositoryImpl(db.accountsQueries, UuidV7Generator(), FixedClock(at), Dispatchers.Unconfined)
  private val transactions = TransactionRepositoryImpl(db.transactionsQueries, UuidV7Generator(), FixedClock(at), Dispatchers.Unconfined)
  private val createReal = CreateRealAccount(accounts, FixedClock(Instant.fromEpochMilliseconds(0)))

  @Test
  fun `a created account appears in balances at its opening balance`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(1_000)).rightOrFail()

    val entry = accounts.observeBalances().first().single { it.account.id == bank.id }

    assertEquals(Money(1_000), entry.balance)
  }

  @Test
  fun `balances re-emit when a transaction changes a balance`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(1_000)).rightOrFail()
    val salary = db.seedCategory(CategoryScope.INCOME, at)

    accounts.observeBalances().test {
      assertEquals(Money(1_000), awaitItem().single { it.account.id == bank.id }.balance)

      transactions.record(TransactionDraft.Income(bank.id, Money(500), salary, note = null, recordedAt = at)).rightOrFail()

      assertEquals(Money(1_500), awaitItem().single { it.account.id == bank.id }.balance)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun `creating an account whose active name is taken is rejected`() = runTest {
    createReal("Bank").rightOrFail()

    val result = createReal("Bank")

    assertEquals(AccountError.DuplicateName("Bank"), result.leftOrFail())
  }

  @Test
  fun `a blank account name is rejected`() = runTest {
    val result = createReal("   ")

    assertEquals(AccountError.NameBlank, result.leftOrFail())
  }

  @Test
  fun `an archived account is hidden from balances`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(1_000)).rightOrFail()

    accounts.archive(bank.id).rightOrFail()

    assertTrue(accounts.observeBalances().first().none { it.account.id == bank.id })
  }

  @Test
  fun `rows recorded before the opening balance are history, not balance`() = runTest {
    val opening = Instant.fromEpochMilliseconds(1_700_000_000_000)
    val bank = createReal("Bank", openingBalance = Money(149_400), openingBalanceAt = opening).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, opening)
    val transactions = TransactionRepositoryImpl(db.transactionsQueries, UuidV7Generator(), FixedClock(opening), Dispatchers.Unconfined)

    // An imported message from before the opening balance was taken: already in it.
    transactions.record(
      TransactionDraft.Expense(bank.id, Money(600), groceries, envelope = null, note = null, recordedAt = opening - 1.days),
    ).rightOrFail()
    // A purchase after it: counts.
    transactions.record(
      TransactionDraft.Expense(bank.id, Money(400), groceries, envelope = null, note = null, recordedAt = opening + 1.days),
    ).rightOrFail()

    assertEquals(Money(149_000), accounts.balanceOf(bank.id))
  }
}
