package com.flowfin.core.domain.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.flowfin.core.domain.error.TransactionError
import com.flowfin.core.domain.repository.AccountRepository
import com.flowfin.core.domain.repository.CategoryRepository
import com.flowfin.core.domain.repository.EnvelopeRepository
import com.flowfin.core.domain.repository.TransactionRepository
import com.flowfin.core.model.Account
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.Transaction
import com.flowfin.core.model.TransactionDraft

/**
 * Records a transaction, enforcing the rules the database can't express cleanly or
 * can only report as a raw abort: active accounts and envelopes, category scope,
 * currency, and when a transfer may draw on a budget. The database remains the
 * final arbiter; checking here first gives a precise, typed error.
 */
class RecordTransaction(
  private val accounts: AccountRepository,
  private val transactions: TransactionRepository,
  private val categories: CategoryRepository,
  private val envelopes: EnvelopeRepository,
) {
  suspend operator fun invoke(draft: TransactionDraft): Either<TransactionError, Transaction> = either {
    ensure(draft.amount.isPositive) { TransactionError.AmountNotPositive }
    validate(draft)
    transactions.record(draft).bind()
  }

  private suspend fun Raise<TransactionError>.validate(draft: TransactionDraft) {
    when (draft) {
      is TransactionDraft.Income -> {
        activeAccount(draft.to)
        requireCategory(draft.category, CategoryScope.INCOME)
      }

      is TransactionDraft.Expense -> {
        val from = activeAccount(draft.from)
        requireCategory(draft.category, CategoryScope.EXPENSE)
        draft.envelope?.let { requireEnvelope(it, from) }
      }

      is TransactionDraft.Refund -> {
        val to = activeAccount(draft.to)
        requireCategory(draft.category, CategoryScope.EXPENSE)
        draft.envelope?.let { requireEnvelope(it, to) }
      }

      is TransactionDraft.Transfer -> {
        ensure(draft.from != draft.to) { TransactionError.SelfTransfer }
        val from = activeAccount(draft.from)
        val to = activeAccount(draft.to)
        ensure(from.currency == to.currency) { TransactionError.CurrencyMismatch }
        draft.envelope?.let {
          // Moving money between two budgeted accounts doesn't spend anything, so
          // only a transfer that leaves the budget can draw on an envelope.
          ensure(from.inBudget && !to.inBudget) {
            TransactionError.InvalidAccountForKind("only a transfer out of the budget can draw on one")
          }
          requireEnvelope(it, from)
        }
      }

      is TransactionDraft.Adjustment -> activeAccount(draft.account)
    }
  }

  private suspend fun Raise<TransactionError>.activeAccount(id: AccountId): Account {
    val account = accounts.getById(id) ?: raise(TransactionError.AccountNotFound(id))
    ensure(!account.isArchived) { TransactionError.ArchivedAccount(id) }
    return account
  }

  private suspend fun Raise<TransactionError>.requireCategory(id: CategoryId, scope: CategoryScope) {
    val category = categories.getById(id) ?: raise(TransactionError.CategoryNotFound(id))
    ensure(category.scope == scope) { TransactionError.CategoryScopeMismatch }
  }

  private suspend fun Raise<TransactionError>.requireEnvelope(id: EnvelopeId, through: Account) {
    val envelope = envelopes.getById(id) ?: raise(TransactionError.EnvelopeNotFound(id))
    ensure(!envelope.isArchived) { TransactionError.ArchivedEnvelope(id) }
    ensure(envelope.currency == through.currency) { TransactionError.CurrencyMismatch }
  }
}
