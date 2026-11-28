package com.flowfin.core.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.flowfin.core.database.FlowFinDatabase
import com.flowfin.core.domain.error.EnvelopeError
import com.flowfin.core.domain.repository.EnvelopeRepository
import com.flowfin.core.model.Assignment
import com.flowfin.core.model.AssignmentId
import com.flowfin.core.model.Envelope
import com.flowfin.core.model.EnvelopeBalance
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.Money
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

internal class EnvelopeRepositoryImpl(
  private val db: FlowFinDatabase,
  private val ids: IdGenerator,
  private val clock: Clock,
  private val dispatcher: CoroutineDispatcher,
) : EnvelopeRepository {

  private val envelopes get() = db.envelopesQueries
  private val assignments get() = db.assignmentsQueries

  override fun observeActive(): Flow<List<Envelope>> =
    envelopes.selectAllActive().asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override fun observeBalances(): Flow<List<EnvelopeBalance>> =
    envelopes.balances().asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toEnvelopeBalance() } }

  override fun observeSpentSince(since: Instant): Flow<Map<EnvelopeId, Money>> =
    envelopes.spentSince(since).asFlow().mapToList(dispatcher).map { rows ->
      rows.mapNotNull { row -> row.envelope_id?.let { it to Money(row.spent_minor) } }.toMap()
    }

  override fun observeAssignments(id: EnvelopeId, limit: Long): Flow<List<Assignment>> =
    assignments.byEnvelope(id, limit).asFlow().mapToList(dispatcher).map { rows -> rows.map { it.toModel() } }

  override suspend fun getById(id: EnvelopeId): Envelope? = withContext(dispatcher) {
    envelopes.selectById(id).executeAsOneOrNull()?.toModel()
  }

  override suspend fun activeNameExists(name: String): Boolean = withContext(dispatcher) {
    envelopes.countActiveWithName(name).executeAsOne() > 0L
  }

  override suspend fun create(
    name: String,
    currency: String,
    monthlyTarget: Money?,
    color: String?,
    icon: String?,
    displayOrder: Int,
  ): Either<EnvelopeError, Envelope> = withContext(dispatcher) {
    either {
      ensure(envelopes.countActiveWithName(name).executeAsOne() == 0L) { EnvelopeError.DuplicateName(name) }
      val now = clock.now()
      val envelope = Envelope(
        id = EnvelopeId(ids.next()),
        name = name,
        currency = currency,
        monthlyTarget = monthlyTarget,
        startedAt = now,
        color = color,
        icon = icon,
        displayOrder = displayOrder,
        createdAt = now,
        updatedAt = now,
        archivedAt = null,
      )
      Either.catch {
        envelopes.insert(
          id = envelope.id,
          name = name,
          currency = currency,
          monthly_target_minor = monthlyTarget?.minorUnits,
          started_at = now,
          color = color,
          icon = icon,
          display_order = displayOrder.toLong(),
          created_at = now,
          updated_at = now,
        ).value
      }.mapLeft { EnvelopeError.Unexpected(it) }.bind()
      envelope
    }
  }

  override suspend fun assign(
    from: EnvelopeId?,
    to: EnvelopeId?,
    amount: Money,
    recordedAt: Instant,
    note: String?,
  ): Either<EnvelopeError, Assignment> = withContext(dispatcher) {
    either {
      ensure(amount.isPositive) { EnvelopeError.AmountNotPositive }
      ensure((from != null || to != null) && from != to) { EnvelopeError.NoMovement }
      val source = from?.let { activeEnvelope(it) }
      val target = to?.let { activeEnvelope(it) }
      if (source != null && target != null) {
        ensure(source.currency == target.currency) { EnvelopeError.CurrencyMismatch }
      }
      val now = clock.now()
      val assignment = Assignment(
        id = AssignmentId(ids.next()),
        fromEnvelopeId = from,
        toEnvelopeId = to,
        amount = amount,
        recordedAt = recordedAt,
        recurringId = null,
        note = note,
        createdAt = now,
        updatedAt = now,
      )
      Either.catch {
        assignments.insert(
          id = assignment.id,
          from_envelope_id = from,
          to_envelope_id = to,
          amount_minor = amount.minorUnits,
          recorded_at = recordedAt,
          recurring_id = null,
          note = note,
          created_at = now,
          updated_at = now,
        ).value
      }.mapLeft { EnvelopeError.Unexpected(it) }.bind()
      assignment
    }
  }

  override suspend fun archive(id: EnvelopeId): Either<EnvelopeError, Unit> = withContext(dispatcher) {
    either {
      activeEnvelope(id)
      val now = clock.now()
      Either.catch {
        db.transaction {
          // Whatever is left goes back to Unassigned as a recorded assignment, so the
          // money's whereabouts are explained by history rather than just vanishing
          // from the envelopes' total. An overspent envelope is covered the same way.
          val left = envelopes.balances().executeAsList().firstOrNull { it.id == id }?.balance_minor ?: 0L
          if (left != 0L) {
            assignments.insert(
              id = AssignmentId(ids.next()),
              from_envelope_id = if (left > 0) id else null,
              to_envelope_id = if (left > 0) null else id,
              amount_minor = kotlin.math.abs(left),
              recorded_at = now,
              recurring_id = null,
              note = null,
              created_at = now,
              updated_at = now,
            )
          }
          db.categoriesQueries.clearDefaultEnvelope(updatedAt = now, envelopeId = id)
          envelopes.archive(archivedAt = now, updatedAt = now, id = id)
        }
      }.mapLeft { EnvelopeError.Unexpected(it) }.bind()
    }
  }

  private fun arrow.core.raise.Raise<EnvelopeError>.activeEnvelope(id: EnvelopeId): Envelope {
    val envelope = envelopes.selectById(id).executeAsOneOrNull()?.toModel() ?: raise(EnvelopeError.NotFound(id))
    ensure(!envelope.isArchived) { EnvelopeError.Archived(id) }
    return envelope
  }
}
