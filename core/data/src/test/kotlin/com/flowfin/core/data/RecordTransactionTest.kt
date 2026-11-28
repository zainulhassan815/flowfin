package com.flowfin.core.data

import com.flowfin.core.domain.error.TransactionError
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
import kotlin.test.assertIs

/**
 * Recording against the v2 model: every row moves real money between accounts;
 * a budget is an envelope stamped on the row, never an account. A negative
 * balance is allowed (warn, don't block) per the quality bar.
 */
class RecordTransactionTest {

  private val at = Instant.fromEpochMilliseconds(1_700_000_000_000)
  private val db = inMemoryDatabase()
  private val accounts = AccountRepositoryImpl(db.accountsQueries, UuidV7Generator(), FixedClock(at), Dispatchers.Unconfined)
  private val transactions = TransactionRepositoryImpl(db.transactionsQueries, UuidV7Generator(), FixedClock(at), Dispatchers.Unconfined)
  private val categories = CategoryRepositoryImpl(db.categoriesQueries, UuidV7Generator(), FixedClock(at), Dispatchers.Unconfined)
  private val envelopes = EnvelopeRepositoryImpl(db, UuidV7Generator(), FixedClock(at), Dispatchers.Unconfined)
  private val record = RecordTransaction(accounts, transactions, categories, envelopes)
  private val createReal = CreateRealAccount(accounts, FixedClock(at))
  private suspend fun envelope(name: String) =
    envelopes.create(name, "PKR", monthlyTarget = null, color = null, icon = null, displayOrder = 0).rightOrFail()

  @Test
  fun `income raises the destination balance`() = runTest {
    val bank = createReal("Bank").rightOrFail()
    val salary = db.seedCategory(CategoryScope.INCOME, at)

    record(TransactionDraft.Income(bank.id, Money(5_000), salary, note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(5_000), accounts.balanceOf(bank.id))
  }

  @Test
  fun `a transfer moves money between two real accounts`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(10_000)).rightOrFail()
    val savings = createReal("Savings").rightOrFail()

    record(TransactionDraft.Transfer(bank.id, savings.id, Money(3_000), note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(7_000), accounts.balanceOf(bank.id))
    assertEquals(Money(3_000), accounts.balanceOf(savings.id))
  }

  @Test
  fun `paying cash from the Food budget lowers Cash and Food, and leaves the bank alone`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(150_000)).rightOrFail()
    val cash = createReal("Cash", subtype = AccountSubtype.CASH, openingBalance = Money(3_000)).rightOrFail()
    val chai = db.seedCategory(CategoryScope.EXPENSE, at)
    val food = envelope("Food")
    envelopes.assign(from = null, to = food.id, amount = Money(20_000), recordedAt = at, note = null).rightOrFail()

    record(TransactionDraft.Expense(cash.id, Money(50), chai, food.id, note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(150_000), accounts.balanceOf(bank.id))
    assertEquals(Money(2_950), accounts.balanceOf(cash.id))
    assertEquals(Money(19_950), envelopes.observeBalances().first().single().balance)
  }

  @Test
  fun `a refund puts money back in the account and the budget it came out of`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(10_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)
    val food = envelope("Food")
    envelopes.assign(from = null, to = food.id, amount = Money(5_000), recordedAt = at, note = null).rightOrFail()
    record(TransactionDraft.Expense(bank.id, Money(600), groceries, food.id, note = null, recordedAt = at)).rightOrFail()

    record(TransactionDraft.Refund(bank.id, Money(600), groceries, food.id, note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(10_000), accounts.balanceOf(bank.id))
    assertEquals(Money(5_000), envelopes.observeBalances().first().single().balance)
  }

  @Test
  fun `an adjustment moves one account either way`() = runTest {
    val cash = createReal("Cash", subtype = AccountSubtype.CASH, openingBalance = Money(3_000)).rightOrFail()

    record(TransactionDraft.Adjustment(cash.id, AdjustmentDirection.Down, Money(700), note = null, recordedAt = at)).rightOrFail()
    assertEquals(Money(2_300), accounts.balanceOf(cash.id))

    record(TransactionDraft.Adjustment(cash.id, AdjustmentDirection.Up, Money(100), note = null, recordedAt = at)).rightOrFail()
    assertEquals(Money(2_400), accounts.balanceOf(cash.id))
  }

  @Test
  fun `spending past the balance is allowed and goes negative`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(1_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)

    record(TransactionDraft.Expense(bank.id, Money(1_500), groceries, envelope = null, note = null, recordedAt = at)).rightOrFail()

    assertEquals(Money(-500), accounts.balanceOf(bank.id))
  }

  @Test
  fun `a transfer between two budgeted accounts can't draw on a budget`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(10_000)).rightOrFail()
    val wallet = createReal("Wallet", subtype = AccountSubtype.WALLET).rightOrFail()
    val food = envelope("Food")

    val result = record(TransactionDraft.Transfer(bank.id, wallet.id, Money(100), note = null, recordedAt = at, envelope = food.id))

    assertIs<TransactionError.InvalidAccountForKind>(result.leftOrFail())
  }

  @Test
  fun `moving money into savings can draw on the budget saving for it`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(10_000)).rightOrFail()
    val savings = createReal("Savings", subtype = AccountSubtype.SAVINGS).rightOrFail()
    val emergency = envelope("Emergency fund")
    envelopes.assign(from = null, to = emergency.id, amount = Money(5_000), recordedAt = at, note = null).rightOrFail()

    record(TransactionDraft.Transfer(bank.id, savings.id, Money(5_000), note = null, recordedAt = at, envelope = emergency.id)).rightOrFail()

    assertEquals(Money(5_000), accounts.balanceOf(savings.id))
    assertEquals(Money.ZERO, envelopes.observeBalances().first().single().balance)
  }

  @Test
  fun `a transfer across currencies is rejected`() = runTest {
    val bank = createReal("Bank", currency = "PKR", openingBalance = Money(10_000)).rightOrFail()
    val dollars = createReal("Dollars", currency = "USD").rightOrFail()

    val result = record(TransactionDraft.Transfer(bank.id, dollars.id, Money(100), note = null, recordedAt = at))

    assertEquals(TransactionError.CurrencyMismatch, result.leftOrFail())
  }

  @Test
  fun `spending from an archived account is rejected`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(10_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)
    accounts.archive(bank.id).rightOrFail()

    val result = record(TransactionDraft.Expense(bank.id, Money(100), groceries, envelope = null, note = null, recordedAt = at))

    assertIs<TransactionError.ArchivedAccount>(result.leftOrFail())
  }

  @Test
  fun `spending from an archived budget is rejected`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(10_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)
    val food = envelope("Food")
    envelopes.archive(food.id).rightOrFail()

    val result = record(TransactionDraft.Expense(bank.id, Money(100), groceries, food.id, note = null, recordedAt = at))

    assertIs<TransactionError.ArchivedEnvelope>(result.leftOrFail())
  }

  @Test
  fun `a non-positive amount is rejected`() = runTest {
    val bank = createReal("Bank").rightOrFail()
    val salary = db.seedCategory(CategoryScope.INCOME, at)

    val result = record(TransactionDraft.Income(bank.id, Money(0), salary, note = null, recordedAt = at))

    assertEquals(TransactionError.AmountNotPositive, result.leftOrFail())
  }

  @Test
  fun `income tagged with an expense-scope category is rejected`() = runTest {
    val bank = createReal("Bank").rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, at)

    val result = record(TransactionDraft.Income(bank.id, Money(5_000), groceries, note = null, recordedAt = at))

    assertEquals(TransactionError.CategoryScopeMismatch, result.leftOrFail())
  }
}
