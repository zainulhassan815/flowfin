package com.flowfin.feature.accounts

import com.flowfin.core.domain.error.EnvelopeError
import com.flowfin.core.domain.repository.EnvelopeRepository
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.Assignment
import com.flowfin.core.model.Envelope
import com.flowfin.core.model.EnvelopeBalance
import com.flowfin.core.model.EnvelopeId
import app.cash.turbine.ReceiveTurbine
import arrow.core.Either
import com.flowfin.core.domain.error.AccountError
import com.flowfin.core.domain.error.CategoryError
import com.flowfin.core.domain.error.DebtError
import com.flowfin.core.domain.error.RecurringError
import com.flowfin.core.domain.error.TransactionError
import com.flowfin.core.domain.repository.AccountRepository
import com.flowfin.core.domain.repository.CategoryRepository
import com.flowfin.core.domain.repository.DebtRepository
import com.flowfin.core.domain.repository.RecurringRepository
import com.flowfin.core.domain.repository.TransactionRepository
import com.flowfin.core.model.Account
import com.flowfin.core.model.AccountBalance
import com.flowfin.core.model.AccountFlow
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.Category
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.CategoryTotal
import com.flowfin.core.model.DatedAmount
import com.flowfin.core.model.CategoryUsage
import com.flowfin.core.model.Debt
import com.flowfin.core.model.DebtDirection
import com.flowfin.core.model.DebtId
import com.flowfin.core.model.DebtWithRemaining
import com.flowfin.core.model.Money
import com.flowfin.core.model.PersonId
import com.flowfin.core.model.RecurringDraft
import com.flowfin.core.model.RecurringSchedule
import com.flowfin.core.model.RecurringScheduleId
import com.flowfin.core.model.Transaction
import com.flowfin.core.model.TransactionDraft
import com.flowfin.core.model.TransactionId
import com.flowfin.core.model.TransactionKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.uuid.Uuid

/** Shared fixtures and fakes for the feature's ViewModel tests. */

internal val EPOCH: Instant = Instant.fromEpochSeconds(0)

/** A clock frozen at a fixed instant, so time-derived state is deterministic. */
internal class FixedClock(private val instant: Instant) : Clock {
  override fun now(): Instant = instant
}

internal fun account(
  name: String,
  subtype: AccountSubtype = AccountSubtype.BANK,
  icon: String? = null,
  color: String? = null,
  createdAt: Instant = EPOCH,
): Account = Account(
  id = AccountId(Uuid.random()),
  name = name,
  subtype = subtype,
  inBudget = true,
  currency = "PKR",
  openingBalance = Money.ZERO,
  openingBalanceAt = createdAt,
  color = color,
  icon = icon,
  displayOrder = 0,
  createdAt = createdAt,
  updatedAt = createdAt,
  archivedAt = null,
)

internal fun category(
  name: String,
  scope: CategoryScope,
  icon: String? = null,
  color: String? = null,
): Category = Category(
  id = CategoryId(Uuid.random()),
  name = name,
  scope = scope,
  isDefault = false,
  icon = icon,
  color = color,
  displayOrder = 0,
  defaultEnvelopeId = null,
  createdAt = EPOCH,
  updatedAt = EPOCH,
  archivedAt = null,
)

internal fun envelope(name: String, monthlyTarget: Money? = null): Envelope = Envelope(
  id = EnvelopeId(Uuid.random()),
  name = name,
  currency = "PKR",
  monthlyTarget = monthlyTarget,
  startedAt = EPOCH,
  color = null,
  icon = null,
  displayOrder = 0,
  createdAt = EPOCH,
  updatedAt = EPOCH,
  archivedAt = null,
)

/**
 * In-memory [AccountRepository]. Stateful where the Add-Account flow needs it
 * (create / name checks observe the same list); the balance stream for the read
 * screens is supplied directly. Unused methods throw.
 */
internal class FakeAccountRepository(
  accounts: List<Account> = emptyList(),
  private val balances: List<AccountBalance> = emptyList(),
) : AccountRepository {
  private val accountsFlow = MutableStateFlow(accounts)

  fun snapshot(): List<Account> = accountsFlow.value

  override fun observeActiveAccounts(): Flow<List<Account>> = accountsFlow.asStateFlow()
  override fun observeBalances(): Flow<List<AccountBalance>> = flowOf(balances)
  override suspend fun activeNameExists(name: String): Boolean = accountsFlow.value.any { it.name == name }
  override suspend fun getById(id: AccountId): Account? = accountsFlow.value.find { it.id == id }

  override suspend fun create(
    name: String,
    subtype: AccountSubtype,
    inBudget: Boolean,
    currency: String,
    openingBalance: Money,
    openingBalanceAt: Instant,
    color: String?,
    icon: String?,
    displayOrder: Int,
  ): Either<AccountError, Account> {
    if (accountsFlow.value.any { it.name == name }) return Either.Left(AccountError.DuplicateName(name))
    val created = account(name, subtype, icon, color).copy(
      inBudget = inBudget,
      currency = currency,
      openingBalance = openingBalance,
      openingBalanceAt = openingBalanceAt,
      displayOrder = displayOrder,
    )
    accountsFlow.update { it + created }
    return Either.Right(created)
  }

  override suspend fun balanceOf(id: AccountId): Money? = throw NotImplementedError()
  override suspend fun updateBasics(id: AccountId, name: String, color: String?, icon: String?, displayOrder: Int): Either<AccountError, Unit> = throw NotImplementedError()
  override suspend fun archive(id: AccountId): Either<AccountError, Unit> = throw NotImplementedError()
  override suspend fun unarchive(id: AccountId): Either<AccountError, Unit> = throw NotImplementedError()
}

internal class FakeTransactionRepository(
  private val byAccount: List<Transaction> = emptyList(),
  private val byEnvelope: List<Transaction> = emptyList(),
  private val flow: AccountFlow = AccountFlow(Money.ZERO, Money.ZERO),
) : TransactionRepository {
  override fun observeByEnvelope(envelopeId: EnvelopeId, limit: Long): Flow<List<Transaction>> = flowOf(byEnvelope)
  override fun observeByAccount(accountId: AccountId, limit: Long, offset: Long): Flow<List<Transaction>> = flowOf(byAccount)
  override fun observeFlow(accountId: AccountId, startAt: Instant, endAt: Instant): Flow<AccountFlow> = flowOf(flow)
  override fun feed(limit: Long): Flow<List<Transaction>> = throw NotImplementedError()
  override fun feedOfKinds(kinds: Set<TransactionKind>, limit: Long): Flow<List<Transaction>> = throw NotImplementedError()
  override fun observeNetChange(startAt: Instant, endAt: Instant): Flow<Money> = throw NotImplementedError()
  override fun observeByDebt(debtId: DebtId): Flow<List<Transaction>> = throw NotImplementedError()
  override fun observeCategoryUsage(): Flow<Map<CategoryId, CategoryUsage>> = throw NotImplementedError()
  override fun observeAmountsOfKind(kind: TransactionKind, startAt: Instant, endAt: Instant): Flow<List<DatedAmount>> = throw NotImplementedError()
  override fun observeCategoryTotals(kind: TransactionKind, startAt: Instant, endAt: Instant): Flow<List<CategoryTotal>> = throw NotImplementedError()
  override suspend fun getById(id: TransactionId): Transaction? = throw NotImplementedError()
  override suspend fun record(draft: TransactionDraft): Either<TransactionError, Transaction> = throw NotImplementedError()
  override suspend fun updateContent(id: TransactionId, amount: Money, categoryId: CategoryId?, envelopeId: EnvelopeId?, note: String?, recordedAt: Instant): Either<TransactionError, Unit> = throw NotImplementedError()
  override suspend fun delete(id: TransactionId): Either<TransactionError, Unit> = throw NotImplementedError()
}

internal class FakeDebtRepository(
  private val personNames: Map<DebtId, String> = emptyMap(),
) : DebtRepository {
  override fun observePersonNames(): Flow<Map<DebtId, String>> = flowOf(personNames)
  override fun observeAll(): Flow<List<DebtWithRemaining>> = throw NotImplementedError()
  override fun observeByDirection(direction: DebtDirection): Flow<List<DebtWithRemaining>> = throw NotImplementedError()
  override fun observeWithRemaining(id: DebtId): Flow<DebtWithRemaining?> = throw NotImplementedError()
  override suspend fun getById(id: DebtId): Debt? = throw NotImplementedError()
  override suspend fun open(direction: DebtDirection, personId: PersonId, accountId: AccountId?, amount: Money, currency: String, reason: String?, recordedAt: Instant): Either<DebtError, Debt> = throw NotImplementedError()
  override suspend fun recordRepayment(debt: Debt, accountId: AccountId?, amount: Money, note: String?, recordedAt: Instant): Either<DebtError, Unit> = throw NotImplementedError()
  override suspend fun markSettled(id: DebtId): Either<DebtError, Unit> = throw NotImplementedError()
  override suspend fun reopen(id: DebtId): Either<DebtError, Unit> = throw NotImplementedError()
  override suspend fun delete(id: DebtId): Either<DebtError, Unit> = throw NotImplementedError()
}

internal class FakeCategoryRepository(
  private val categories: List<Category> = emptyList(),
) : CategoryRepository {
  override fun observeAll(): Flow<List<Category>> = flowOf(categories)
  override fun observeByScope(scope: CategoryScope): Flow<List<Category>> = throw NotImplementedError()
  override suspend fun ensureDefaultsSeeded(): Either<CategoryError, Unit> = throw NotImplementedError()
  override suspend fun getById(id: CategoryId): Category? = throw NotImplementedError()
  override suspend fun createCustom(name: String, scope: CategoryScope, icon: String?, color: String?, displayOrder: Int): Either<CategoryError, Category> = throw NotImplementedError()
  override suspend fun updateCustom(id: CategoryId, name: String, icon: String?, color: String?, displayOrder: Int): Either<CategoryError, Unit> = throw NotImplementedError()
  override suspend fun setDefaultEnvelope(id: CategoryId, envelope: EnvelopeId?): Either<CategoryError, Unit> = throw NotImplementedError()
  override suspend fun archive(id: CategoryId): Either<CategoryError, Unit> = throw NotImplementedError()
  override suspend fun unarchive(id: CategoryId): Either<CategoryError, Unit> = throw NotImplementedError()
}

/**
 * In-memory [EnvelopeRepository] for the read screens: balances and spend are
 * supplied directly. [spentThisMonth] defaults to the all-time figure.
 */
internal class FakeEnvelopeRepository(
  private val balances: List<EnvelopeBalance> = emptyList(),
  private val spent: Map<EnvelopeId, Money> = emptyMap(),
  private val spentThisMonth: Map<EnvelopeId, Money>? = null,
  private val assignments: List<Assignment> = emptyList(),
) : EnvelopeRepository {
  override fun observeActive(): Flow<List<Envelope>> = flowOf(balances.map { it.envelope })
  override fun observeBalances(): Flow<List<EnvelopeBalance>> = flowOf(balances)
  override fun observeSpentSince(since: Instant): Flow<Map<EnvelopeId, Money>> =
    flowOf(if (since == Instant.DISTANT_PAST) spent else spentThisMonth ?: spent)
  override fun observeAssignments(id: EnvelopeId, limit: Long): Flow<List<Assignment>> = flowOf(assignments)
  override suspend fun getById(id: EnvelopeId): Envelope? = balances.firstOrNull { it.envelope.id == id }?.envelope
  override suspend fun activeNameExists(name: String): Boolean = balances.any { it.envelope.name == name }
  override suspend fun create(name: String, currency: String, monthlyTarget: Money?, color: String?, icon: String?, displayOrder: Int): Either<EnvelopeError, Envelope> = throw NotImplementedError()
  override suspend fun assign(from: EnvelopeId?, to: EnvelopeId?, amount: Money, recordedAt: Instant, note: String?): Either<EnvelopeError, Assignment> = throw NotImplementedError()
  override suspend fun archive(id: EnvelopeId): Either<EnvelopeError, Unit> = throw NotImplementedError()
}

internal class FakeRecurringRepository(
  private val active: List<RecurringSchedule> = emptyList(),
) : RecurringRepository {
  override fun observeActive(): Flow<List<RecurringSchedule>> = flowOf(active)
  override fun observeAll(): Flow<List<RecurringSchedule>> = flowOf(active)
  override fun observePending(now: Instant): Flow<List<RecurringSchedule>> = throw NotImplementedError()
  override suspend fun getById(id: RecurringScheduleId): RecurringSchedule? = throw NotImplementedError()
  override suspend fun create(draft: RecurringDraft, firstDueAt: Instant): Either<RecurringError, RecurringSchedule> = throw NotImplementedError()
  override suspend fun fire(schedule: RecurringSchedule, recordedAt: Instant, nextDueAt: Instant): Either<RecurringError, Unit> = throw NotImplementedError()
  override suspend fun advanceNextDue(id: RecurringScheduleId, nextDueAt: Instant): Either<RecurringError, Unit> = throw NotImplementedError()
  override suspend fun pause(id: RecurringScheduleId): Either<RecurringError, Unit> = throw NotImplementedError()
  override suspend fun resume(id: RecurringScheduleId): Either<RecurringError, Unit> = throw NotImplementedError()
  override suspend fun delete(id: RecurringScheduleId): Either<RecurringError, Unit> = throw NotImplementedError()
}

/** stateIn starts at [loading]; step past it to the computed state. */
internal suspend fun <T> ReceiveTurbine<T>.resolved(loading: T): T {
  val first = awaitItem()
  return if (first == loading) awaitItem() else first
}
