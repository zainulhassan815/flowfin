package com.flowfin.core.data

import com.flowfin.core.domain.error.EnvelopeError
import com.flowfin.core.domain.usecase.CreateEnvelope
import com.flowfin.core.domain.usecase.CreateRealAccount
import com.flowfin.core.domain.usecase.RecordTransaction
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.Money
import com.flowfin.core.model.TransactionDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

/**
 * Envelopes are labels on the pool of money, not places it sits. These cover the
 * cases from `docs/schema-v2.md` §2 that the model was redesigned around.
 */
class EnvelopeRepositoryTest {

  private val at = Instant.fromEpochMilliseconds(1_700_000_000_000)
  private val db = inMemoryDatabase()
  private val ids = UuidV7Generator()
  private val accounts = AccountRepositoryImpl(db.accountsQueries, ids, FixedClock(at), Dispatchers.Unconfined)
  private val transactions = TransactionRepositoryImpl(db.transactionsQueries, ids, FixedClock(at), Dispatchers.Unconfined)
  private val categories = CategoryRepositoryImpl(db.categoriesQueries, ids, FixedClock(at), Dispatchers.Unconfined)
  private val envelopes = EnvelopeRepositoryImpl(db, ids, FixedClock(at), Dispatchers.Unconfined)
  private val record = RecordTransaction(accounts, transactions, categories, envelopes)
  private val createReal = CreateRealAccount(accounts, FixedClock(at - 30.days))
  private val createEnvelope = CreateEnvelope(envelopes, categories)

  private suspend fun balanceOf(name: String) =
    envelopes.observeBalances().first().single { it.envelope.name == name }.balance

  @Test
  fun `funding a budget moves no real money`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(150_000)).rightOrFail()
    val food = createEnvelope("Food").rightOrFail()

    envelopes.assign(from = null, to = food.id, amount = Money(20_000), recordedAt = at, note = null).rightOrFail()

    assertEquals(Money(150_000), accounts.balanceOf(bank.id))
    assertEquals(Money(20_000), balanceOf("Food"))
  }

  @Test
  fun `moving money between budgets conserves the total`() = runTest {
    val food = createEnvelope("Food").rightOrFail()
    val fun_ = createEnvelope("Fun").rightOrFail()
    envelopes.assign(null, food.id, Money(10_000), at, null).rightOrFail()
    envelopes.assign(null, fun_.id, Money(5_000), at, null).rightOrFail()

    envelopes.assign(fun_.id, food.id, Money(2_000), at, null).rightOrFail()

    assertEquals(Money(12_000), balanceOf("Food"))
    assertEquals(Money(3_000), balanceOf("Fun"))
  }

  @Test
  fun `an assignment that moves nothing is rejected`() = runTest {
    val food = createEnvelope("Food").rightOrFail()

    assertEquals(EnvelopeError.NoMovement, envelopes.assign(food.id, food.id, Money(1), at, null).leftOrFail())
    assertEquals(EnvelopeError.NoMovement, envelopes.assign(null, null, Money(1), at, null).leftOrFail())
  }

  @Test
  fun `spending before the budget started doesn't count against it`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(150_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)
    val food = createEnvelope("Food").rightOrFail() // started_at = at
    envelopes.assign(null, food.id, Money(20_000), at, null).rightOrFail()

    // Imported history from a week before the budget existed.
    record(TransactionDraft.Expense(bank.id, Money(9_000), groceries, food.id, note = null, recordedAt = at - 7.days)).rightOrFail()
    record(TransactionDraft.Expense(bank.id, Money(600), groceries, food.id, note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(19_400), balanceOf("Food"))
    assertEquals(Money(600), envelopes.observeSpentSince(Instant.DISTANT_PAST).first()[food.id])
  }

  @Test
  fun `spent nets refunds`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(10_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)
    val food = createEnvelope("Food").rightOrFail()

    record(TransactionDraft.Expense(bank.id, Money(1_000), groceries, food.id, note = null, recordedAt = at)).rightOrFail()
    record(TransactionDraft.Refund(bank.id, Money(300), groceries, food.id, note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(700), envelopes.observeSpentSince(at).first()[food.id])
  }

  @Test
  fun `a budget can go negative`() = runTest {
    val cash = createReal("Cash", subtype = AccountSubtype.CASH, openingBalance = Money(5_000)).rightOrFail()
    val chai = db.seedCategory(CategoryScope.EXPENSE, at)
    val food = createEnvelope("Food").rightOrFail()
    envelopes.assign(null, food.id, Money(1_000), at, null).rightOrFail()

    record(TransactionDraft.Expense(cash.id, Money(1_200), chai, food.id, note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(-200), balanceOf("Food"))
  }

  @Test
  fun `creating a budget can point categories at it`() = runTest {
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)

    val food = createEnvelope("Food", categoryIds = listOf(groceries)).rightOrFail()

    assertEquals(food.id, categories.getById(groceries)?.defaultEnvelopeId)
  }

  @Test
  fun `archiving a budget releases what's left and unhooks its categories`() = runTest {
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)
    val food = createEnvelope("Food", categoryIds = listOf(groceries)).rightOrFail()
    envelopes.assign(null, food.id, Money(1_200), at, null).rightOrFail()

    envelopes.archive(food.id).rightOrFail()

    assertTrue(envelopes.observeBalances().first().isEmpty())
    assertNull(categories.getById(groceries)?.defaultEnvelopeId)
    val release = envelopes.observeAssignments(food.id, limit = 10).first().first()
    assertEquals(food.id, release.fromEnvelopeId)
    assertNull(release.toEnvelopeId)
    assertEquals(Money(1_200), release.amount)
  }

  @Test
  fun `a duplicate active name is rejected`() = runTest {
    createEnvelope("Food").rightOrFail()

    assertEquals(EnvelopeError.DuplicateName("Food"), createEnvelope("Food").leftOrFail())
  }
}
