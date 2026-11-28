package com.flowfin.core.data

import com.flowfin.core.database.TransactionsQueries
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.DebtId
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.FiledBy
import com.flowfin.core.model.GroupId
import com.flowfin.core.model.Money
import com.flowfin.core.model.RecurringScheduleId
import com.flowfin.core.model.Transaction
import com.flowfin.core.model.TransactionId
import com.flowfin.core.model.TransactionKind
import com.flowfin.core.model.TransactionSource
import kotlinx.datetime.Instant

/**
 * The one place a ledger row is inserted. Every writer (manual entry, recurring
 * firings, debts) goes through here so the columns most rows leave empty —
 * envelope, payee, provenance — default the same way everywhere, and a row on its
 * own is its own group. Returns the row as written.
 */
internal fun TransactionsQueries.insertRow(
  id: TransactionId,
  kind: TransactionKind,
  amount: Money,
  recordedAt: Instant,
  now: Instant,
  from: AccountId? = null,
  to: AccountId? = null,
  category: CategoryId? = null,
  envelope: EnvelopeId? = null,
  payee: String? = null,
  note: String? = null,
  groupId: GroupId = GroupId(id.value),
  source: TransactionSource = TransactionSource.MANUAL,
  filedBy: FiledBy? = null,
  recurringId: RecurringScheduleId? = null,
  debtId: DebtId? = null,
): Transaction {
  insert(
    id = id,
    group_id = groupId,
    kind = kind,
    from_account_id = from,
    to_account_id = to,
    amount_minor = amount.minorUnits,
    category_id = category,
    envelope_id = envelope,
    payee = payee,
    note = note,
    recorded_at = recordedAt,
    source = source,
    filed_by = filedBy,
    recurring_id = recurringId,
    debt_id = debtId,
    created_at = now,
    updated_at = now,
  )
  return Transaction(
    id = id,
    groupId = groupId,
    kind = kind,
    fromAccountId = from,
    toAccountId = to,
    amount = amount,
    categoryId = category,
    envelopeId = envelope,
    payee = payee,
    note = note,
    recordedAt = recordedAt,
    source = source,
    filedBy = filedBy,
    recurringId = recurringId,
    debtId = debtId,
    createdAt = now,
    updatedAt = now,
  )
}
