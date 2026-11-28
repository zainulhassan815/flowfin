package com.flowfin.core.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import arrow.core.Either
import com.flowfin.core.database.FlowFinDatabase
import com.flowfin.core.domain.error.RecurringError
import com.flowfin.core.domain.repository.RecurringRepository
import com.flowfin.core.model.AssignmentId
import com.flowfin.core.model.RecurringDraft
import com.flowfin.core.model.RecurringKind
import com.flowfin.core.model.RecurringSchedule
import com.flowfin.core.model.RecurringScheduleId
import com.flowfin.core.model.RecurringStatus
import com.flowfin.core.model.TransactionId
import com.flowfin.core.model.TransactionKind
import com.flowfin.core.model.TransactionSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

internal class RecurringRepositoryImpl(
  private val db: FlowFinDatabase,
  private val ids: IdGenerator,
  private val clock: Clock,
  private val dispatcher: CoroutineDispatcher,
) : RecurringRepository {

  private val schedules get() = db.recurringSchedulesQueries
  private val transactions get() = db.transactionsQueries
  private val assignments get() = db.assignmentsQueries

  override fun observeAll(): Flow<List<RecurringSchedule>> =
    schedules.selectAll().asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override fun observeActive(): Flow<List<RecurringSchedule>> =
    schedules.selectActive().asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override fun observePending(now: Instant): Flow<List<RecurringSchedule>> =
    schedules.selectPending(now).asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override suspend fun getById(id: RecurringScheduleId): RecurringSchedule? = withContext(dispatcher) {
    schedules.selectById(id).executeAsOneOrNull()?.toModel()
  }

  override suspend fun create(
    draft: RecurringDraft,
    firstDueAt: Instant,
  ): Either<RecurringError, RecurringSchedule> = withContext(dispatcher) {
    val now = clock.now()
    val schedule = RecurringSchedule(
      id = RecurringScheduleId(ids.next()),
      name = draft.name,
      kind = when (draft) {
        is RecurringDraft.Income -> RecurringKind.INCOME
        is RecurringDraft.Expense -> RecurringKind.EXPENSE
        is RecurringDraft.Assign -> RecurringKind.ASSIGN
      },
      amount = draft.amount,
      amountIsEstimate = (draft as? RecurringDraft.Expense)?.amountIsEstimate ?: false,
      fromAccountId = (draft as? RecurringDraft.Expense)?.fromAccount,
      toAccountId = (draft as? RecurringDraft.Income)?.toAccount,
      categoryId = when (draft) {
        is RecurringDraft.Income -> draft.category
        is RecurringDraft.Expense -> draft.category
        is RecurringDraft.Assign -> null // funding gives money a job; it isn't spending
      },
      envelopeId = when (draft) {
        is RecurringDraft.Expense -> draft.envelope
        is RecurringDraft.Assign -> draft.toEnvelope
        is RecurringDraft.Income -> null
      },
      recurrence = draft.recurrence,
      nextDueAt = firstDueAt,
      status = RecurringStatus.ACTIVE,
      pausedAt = null,
      createdAt = now,
      updatedAt = now,
    )
    val recurrence = schedule.recurrence
    Either.catch {
      schedules.insert(
        id = schedule.id,
        name = schedule.name,
        kind = schedule.kind,
        amount_minor = schedule.amount.minorUnits,
        amount_is_estimate = if (schedule.amountIsEstimate) 1L else 0L,
        from_account_id = schedule.fromAccountId,
        to_account_id = schedule.toAccountId,
        category_id = schedule.categoryId,
        envelope_id = schedule.envelopeId,
        cadence = recurrence.cadence(),
        day_of_week = recurrence.dayOfWeekColumn,
        day_of_month = recurrence.dayOfMonthColumn,
        month_of_year = recurrence.monthOfYearColumn,
        next_due_at = firstDueAt,
        status = RecurringStatus.ACTIVE,
        created_at = now,
        updated_at = now,
      ).value
      schedule
    }.mapLeft { RecurringError.Unexpected(it) }
  }

  override suspend fun fire(
    schedule: RecurringSchedule,
    recordedAt: Instant,
    nextDueAt: Instant,
  ): Either<RecurringError, Unit> = withContext(dispatcher) {
    val now = clock.now()
    Either.catch {
      // One transaction: record the firing (linked via recurring_id) and advance
      // the due date together, so a schedule never fires without also advancing.
      db.transaction {
        when (schedule.kind) {
          RecurringKind.INCOME, RecurringKind.EXPENSE -> transactions.insertRow(
            id = TransactionId(ids.next()),
            kind = if (schedule.kind == RecurringKind.INCOME) TransactionKind.INCOME else TransactionKind.EXPENSE,
            from = schedule.fromAccountId,
            to = schedule.toAccountId,
            amount = schedule.amount,
            category = schedule.categoryId,
            envelope = schedule.envelopeId,
            // The schedule's name is the only thing that identifies the row as
            // "Netflix" rather than one more Subscriptions expense. Dropping it made
            // a fired payment indistinguishable from a manual one in the same category.
            note = schedule.name,
            recordedAt = recordedAt,
            now = now,
            source = TransactionSource.RECURRING,
            recurringId = schedule.id,
          )

          // A budget's funding moves no money: it's an assignment from Unassigned.
          RecurringKind.ASSIGN -> assignments.insert(
            id = AssignmentId(ids.next()),
            from_envelope_id = null,
            to_envelope_id = requireNotNull(schedule.envelopeId) { "ASSIGN schedule without an envelope" },
            amount_minor = schedule.amount.minorUnits,
            recorded_at = recordedAt,
            recurring_id = schedule.id,
            note = null,
            created_at = now,
            updated_at = now,
          )
        }
        schedules.advanceNextDue(nextDueAt = nextDueAt, updatedAt = now, id = schedule.id)
      }
      Unit
    }.mapLeft { RecurringError.Unexpected(it) }
  }

  override suspend fun advanceNextDue(
    id: RecurringScheduleId,
    nextDueAt: Instant,
  ): Either<RecurringError, Unit> = withContext(dispatcher) {
    Either.catch {
      schedules.advanceNextDue(nextDueAt = nextDueAt, updatedAt = clock.now(), id = id).value
      Unit
    }.mapLeft { RecurringError.Unexpected(it) }
  }

  override suspend fun pause(id: RecurringScheduleId): Either<RecurringError, Unit> = withContext(dispatcher) {
    val now = clock.now()
    Either.catch {
      schedules.pause(pausedAt = now, updatedAt = now, id = id).value
      Unit
    }.mapLeft { RecurringError.Unexpected(it) }
  }

  override suspend fun resume(id: RecurringScheduleId): Either<RecurringError, Unit> = withContext(dispatcher) {
    Either.catch {
      schedules.resume(updatedAt = clock.now(), id = id).value
      Unit
    }.mapLeft { RecurringError.Unexpected(it) }
  }

  override suspend fun delete(id: RecurringScheduleId): Either<RecurringError, Unit> = withContext(dispatcher) {
    Either.catch {
      schedules.delete(id).value
      Unit
    }.mapLeft { RecurringError.Unexpected(it) }
  }
}
