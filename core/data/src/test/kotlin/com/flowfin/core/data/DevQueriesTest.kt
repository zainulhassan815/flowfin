package com.flowfin.core.data

import com.flowfin.core.domain.usecase.CreateEnvelope
import com.flowfin.core.domain.usecase.CreateRealAccount
import com.flowfin.core.domain.usecase.RecordTransaction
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

/**
 * The debug-only queries `:devtools` seeds through. Seeds create accounts and
 * budgets "now" and then write months of history behind them; the anchor queries
 * have to pull openings back so that history counts, and the wipe has to clear
 * every table without tripping a foreign key.
 */
class DevQueriesTest {

  private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)
  private val db = inMemoryDatabase()
  private val ids = UuidV7Generator()
  private val clock = FixedClock(now)
  private val accounts = AccountRepositoryImpl(db.accountsQueries, ids, clock, Dispatchers.Unconfined)
  private val transactions = TransactionRepositoryImpl(db.transactionsQueries, ids, clock, Dispatchers.Unconfined)
  private val categories = CategoryRepositoryImpl(db.categoriesQueries, ids, clock, Dispatchers.Unconfined)
  private val envelopes = EnvelopeRepositoryImpl(db, ids, clock, Dispatchers.Unconfined)
  private val record = RecordTransaction(accounts, transactions, categories, envelopes)

  @Test
  fun `anchoring makes seeded history count toward balances`() = runTest {
    val bank = CreateRealAccount(accounts, clock)("Bank", openingBalance = Money(100_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, now)
    val food = CreateEnvelope(envelopes, categories)("Food").rightOrFail()
    envelopes.assign(null, food.id, Money(20_000), now - 30.days, null).rightOrFail()
    record(TransactionDraft.Expense(bank.id, Money(5_000), groceries, food.id, note = null, recordedAt = now - 20.days)).rightOrFail()

    // Before anchoring, the history sits before both openings and doesn't count.
    assertEquals(Money(100_000), accounts.balanceOf(bank.id))
    assertEquals(Money(20_000), envelopes.observeBalances().first().single().balance)

    db.devQueries.anchorOpeningsToHistory()
    db.devQueries.anchorEnvelopeStartsToHistory()

    assertEquals(Money(95_000), accounts.balanceOf(bank.id))
    assertEquals(Money(15_000), envelopes.observeBalances().first().single().balance)
  }

  @Test
  fun `the wipe order clears every table with foreign keys on`() = runTest {
    val bank = CreateRealAccount(accounts, clock)("Bank").rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, now)
    val food = CreateEnvelope(envelopes, categories)("Food", categoryIds = listOf(groceries)).rightOrFail()
    envelopes.assign(null, food.id, Money(1_000), now, null).rightOrFail()
    record(TransactionDraft.Expense(bank.id, Money(500), groceries, food.id, note = null, recordedAt = now)).rightOrFail()

    // Mirrors DevReset.wipeAll.
    db.devQueries.transaction {
      db.devQueries.deleteAllCaptureData()
      db.devQueries.deleteAllAttachments()
      db.devQueries.deleteAllCaptureRules()
      db.devQueries.deleteAllFavourites()
      db.devQueries.deleteAllTransactions()
      db.devQueries.deleteAllAssignments()
      db.devQueries.deleteAllRecurring()
      db.devQueries.deleteAllDebts()
      db.devQueries.deleteAllAccounts()
      db.devQueries.deleteAllCategories()
      db.devQueries.deleteAllEnvelopes()
    }

    assertTrue(accounts.observeBalances().first().isEmpty())
    assertTrue(envelopes.observeBalances().first().isEmpty())
  }
}
