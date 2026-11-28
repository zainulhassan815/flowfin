package com.flowfin.core.domain.repository

import arrow.core.Either
import com.flowfin.core.domain.error.EnvelopeError
import com.flowfin.core.model.Assignment
import com.flowfin.core.model.Envelope
import com.flowfin.core.model.EnvelopeBalance
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.Money
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

/**
 * Budget envelopes and the assignments that fund them. Balances are computed on
 * read: assigned in − assigned out − spent + refunded.
 *
 * Ids and `created_at` / `updated_at` are assigned inside the implementation.
 */
interface EnvelopeRepository {

  fun observeActive(): Flow<List<Envelope>>

  /** Active envelopes with what's left in each. */
  fun observeBalances(): Flow<List<EnvelopeBalance>>

  /** Net spending per envelope since [since] (refunds subtract). Envelopes with
   *  nothing in the window are absent. */
  fun observeSpentSince(since: Instant): Flow<Map<EnvelopeId, Money>>

  /** One envelope's funding history, newest first. */
  fun observeAssignments(id: EnvelopeId, limit: Long): Flow<List<Assignment>>

  suspend fun getById(id: EnvelopeId): Envelope?

  suspend fun activeNameExists(name: String): Boolean

  suspend fun create(
    name: String,
    currency: String,
    monthlyTarget: Money?,
    color: String?,
    icon: String?,
    displayOrder: Int,
  ): Either<EnvelopeError, Envelope>

  /** Moves [amount] from [from] to [to], where null is Unassigned. */
  suspend fun assign(
    from: EnvelopeId?,
    to: EnvelopeId?,
    amount: Money,
    recordedAt: Instant,
    note: String?,
  ): Either<EnvelopeError, Assignment>

  /**
   * Archives [id] in one database transaction: whatever is left in it goes back to
   * Unassigned as a recorded assignment (so history explains where it went), and
   * categories that defaulted to it stop doing so.
   */
  suspend fun archive(id: EnvelopeId): Either<EnvelopeError, Unit>
}
