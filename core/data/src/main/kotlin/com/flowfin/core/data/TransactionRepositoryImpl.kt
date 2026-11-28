package com.flowfin.core.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import arrow.core.Either
import com.flowfin.core.database.TransactionsQueries
import com.flowfin.core.domain.error.TransactionError
import com.flowfin.core.domain.repository.TransactionRepository
import com.flowfin.core.model.AccountFlow
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.AdjustmentDirection
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.CategoryTotal
import com.flowfin.core.model.CategoryUsage
import com.flowfin.core.model.DatedAmount
import com.flowfin.core.model.DebtId
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.Money
import com.flowfin.core.model.Transaction
import com.flowfin.core.model.TransactionDraft
import com.flowfin.core.model.TransactionId
import com.flowfin.core.model.TransactionKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

internal class TransactionRepositoryImpl(
  private val queries: TransactionsQueries,
  private val ids: IdGenerator,
  private val clock: Clock,
  private val dispatcher: CoroutineDispatcher,
) : TransactionRepository {

  override fun feed(limit: Long): Flow<List<Transaction>> =
    queries.feed(limit).asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override fun feedOfKinds(kinds: Set<TransactionKind>, limit: Long): Flow<List<Transaction>> =
    // An empty set would generate `IN ()`, which SQLite rejects; no kinds means no rows.
    if (kinds.isEmpty()) flowOf(emptyList())
    else queries.feedOfKinds(kinds, limit).asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override fun observeNetChange(startAt: Instant, endAt: Instant): Flow<Money> =
    queries.netChangeInRange(startAt, endAt).asFlow().mapToOne(dispatcher).map { Money(it) }

  override fun observeAmountsOfKind(kind: TransactionKind, startAt: Instant, endAt: Instant): Flow<List<DatedAmount>> =
    queries.amountsOfKindInRange(kind, startAt, endAt).asFlow().mapToList(dispatcher).map { rows ->
      rows.map { DatedAmount(it.recorded_at, Money(it.amount_minor)) }
    }

  override fun observeCategoryTotals(kind: TransactionKind, startAt: Instant, endAt: Instant): Flow<List<CategoryTotal>> {
    // Two queries rather than one parameterised by kind: the per-kind CHECKs
    // mean expense and income rows carry different shapes, and SQLDelight types
    // each result separately.
    val rows = when (kind) {
      TransactionKind.INCOME -> queries.incomesByCategoryInRange(startAt, endAt) {
        categoryId, total, count -> CategoryTotal(categoryId!!, Money(total), count.toInt())
      }
      else -> queries.expensesByCategoryInRange(startAt, endAt) {
        categoryId, total, count -> CategoryTotal(categoryId!!, Money(total), count.toInt())
      }
    }
    return rows.asFlow().mapToList(dispatcher)
  }

  override fun observeCategoryUsage(): Flow<Map<CategoryId, CategoryUsage>> =
    queries.usageByCategory().asFlow().mapToList(dispatcher).map { rows ->
      rows.mapNotNull { row ->
        row.category_id?.let { it to CategoryUsage(row.txn_count.toInt(), row.last_used_at) }
      }.toMap()
    }

  override fun observeByDebt(debtId: DebtId): Flow<List<Transaction>> =
    queries.byDebt(debtId).asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override fun observeByAccount(accountId: AccountId, limit: Long, offset: Long): Flow<List<Transaction>> =
    queries.byAccount(accountId, limit, offset).asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override fun observeFlow(accountId: AccountId, startAt: Instant, endAt: Instant): Flow<AccountFlow> =
    queries.flowByAccountInRange(accountId, startAt, endAt).asFlow().mapToOne(dispatcher).map {
      AccountFlow(inflow = Money(it.in_minor), outflow = Money(it.out_minor))
    }

  override fun observeByEnvelope(envelopeId: EnvelopeId, limit: Long): Flow<List<Transaction>> =
    queries.byEnvelope(envelopeId, limit).asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override suspend fun getById(id: TransactionId): Transaction? = withContext(dispatcher) {
    queries.selectById(id).executeAsOneOrNull()?.toModel()
  }

  override suspend fun record(draft: TransactionDraft): Either<TransactionError, Transaction> = withContext(dispatcher) {
    Either.catch {
      queries.insertRow(
        id = TransactionId(ids.next()),
        kind = draft.kind,
        amount = draft.amount,
        recordedAt = draft.recordedAt,
        now = clock.now(),
        from = draft.fromAccountId(),
        to = draft.toAccountId(),
        category = draft.categoryId(),
        envelope = draft.envelopeId(),
        payee = draft.payee(),
        note = draft.note(),
      )
    }.mapLeft { TransactionError.Unexpected(it) }
  }

  override suspend fun updateContent(
    id: TransactionId,
    amount: Money,
    categoryId: CategoryId?,
    envelopeId: EnvelopeId?,
    note: String?,
    recordedAt: Instant,
  ): Either<TransactionError, Unit> = withContext(dispatcher) {
    Either.catch {
      queries.updateContent(amount.minorUnits, categoryId, envelopeId, note, recordedAt, clock.now(), id).value
      Unit
    }.mapLeft { TransactionError.Unexpected(it) }
  }

  override suspend fun delete(id: TransactionId): Either<TransactionError, Unit> = withContext(dispatcher) {
    Either.catch {
      queries.delete(id).value
      Unit
    }.mapLeft { TransactionError.Unexpected(it) }
  }
}

private fun TransactionDraft.fromAccountId(): AccountId? = when (this) {
  is TransactionDraft.Expense -> from
  is TransactionDraft.Transfer -> from
  is TransactionDraft.Adjustment -> account.takeIf { direction == AdjustmentDirection.Down }
  is TransactionDraft.Income, is TransactionDraft.Refund -> null
}

private fun TransactionDraft.toAccountId(): AccountId? = when (this) {
  is TransactionDraft.Income -> to
  is TransactionDraft.Refund -> to
  is TransactionDraft.Transfer -> to
  is TransactionDraft.Adjustment -> account.takeIf { direction == AdjustmentDirection.Up }
  is TransactionDraft.Expense -> null
}

private fun TransactionDraft.categoryId(): CategoryId? = when (this) {
  is TransactionDraft.Income -> category
  is TransactionDraft.Expense -> category
  is TransactionDraft.Refund -> category
  is TransactionDraft.Transfer, is TransactionDraft.Adjustment -> null
}

private fun TransactionDraft.envelopeId(): EnvelopeId? = when (this) {
  is TransactionDraft.Expense -> envelope
  is TransactionDraft.Refund -> envelope
  is TransactionDraft.Transfer -> envelope
  is TransactionDraft.Income, is TransactionDraft.Adjustment -> null
}

private fun TransactionDraft.payee(): String? = when (this) {
  is TransactionDraft.Income -> payee
  is TransactionDraft.Expense -> payee
  is TransactionDraft.Refund -> payee
  is TransactionDraft.Transfer, is TransactionDraft.Adjustment -> null
}

private fun TransactionDraft.note(): String? = when (this) {
  is TransactionDraft.Income -> note
  is TransactionDraft.Expense -> note
  is TransactionDraft.Refund -> note
  is TransactionDraft.Transfer -> note
  is TransactionDraft.Adjustment -> note
}
