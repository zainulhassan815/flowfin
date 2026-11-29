package com.flowfin.core.data

import com.flowfin.core.domain.usecase.CreateRealAccount
import com.flowfin.core.domain.usecase.RecordTransaction
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.AdjustmentDirection
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.Money
import com.flowfin.core.model.TransactionDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `observeNetChange` drives Home's "this month" trend, which sits under the available
 * balance. Both must measure the same pool, the in-budget accounts, or the trend
 * describes money the headline doesn't show.
 */
class NetChangeTest {

  private val start = Instant.parse("2026-11-01T00:00:00Z")
  private val mid = Instant.parse("2026-11-15T00:00:00Z")
  private val end = Instant.parse("2026-12-01T00:00:00Z")

  private val db = inMemoryDatabase()
  private val accounts = AccountRepositoryImpl(db.accountsQueries, UuidV7Generator(), FixedClock(mid), Dispatchers.Unconfined)
  private val transactions = TransactionRepositoryImpl(db.transactionsQueries, UuidV7Generator(), FixedClock(mid), Dispatchers.Unconfined)
  private val categories = CategoryRepositoryImpl(db.categoriesQueries, UuidV7Generator(), FixedClock(mid), Dispatchers.Unconfined)
  private val record = RecordTransaction(accounts, transactions, categories, EnvelopeRepositoryImpl(db, UuidV7Generator(), FixedClock(mid), Dispatchers.Unconfined))
  private val create = CreateRealAccount(accounts, FixedClock(start))

  private suspend fun net() = transactions.observeNetChange(start, end).first()

  @Test
  fun `income into savings kept out of the budget isn't a change in the pool`() = runTest {
    val savings = create("Savings", subtype = AccountSubtype.SAVINGS).rightOrFail()
    val salary = db.seedCategory(CategoryScope.INCOME, mid)
    record(TransactionDraft.Income(savings.id, Money(20_000), salary, note = null, recordedAt = mid)).rightOrFail()

    assertEquals(Money.ZERO, net())
  }

  @Test
  fun `a transfer into savings is money leaving the pool`() = runTest {
    val bank = create("Bank").rightOrFail()
    val savings = create("Savings", subtype = AccountSubtype.SAVINGS).rightOrFail()
    record(TransactionDraft.Transfer(bank.id, savings.id, Money(50_000), note = null, recordedAt = mid)).rightOrFail()

    assertEquals(Money(-50_000), net())
  }

  @Test
  fun `with every account in the budget it is income minus spending, as before`() = runTest {
    val bank = create("Bank").rightOrFail()
    val cash = create("Cash", subtype = AccountSubtype.CASH).rightOrFail()
    val salary = db.seedCategory(CategoryScope.INCOME, mid)
    record(TransactionDraft.Income(bank.id, Money(150_000), salary, note = null, recordedAt = mid)).rightOrFail()
    // Moves inside the pool and corrections don't count.
    record(TransactionDraft.Transfer(bank.id, cash.id, Money(5_000), note = null, recordedAt = mid)).rightOrFail()
    record(TransactionDraft.Adjustment(cash.id, AdjustmentDirection.Up, Money(700), note = null, recordedAt = mid)).rightOrFail()

    assertEquals(Money(150_000), net())
  }
}
