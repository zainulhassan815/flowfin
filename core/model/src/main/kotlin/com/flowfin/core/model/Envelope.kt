package com.flowfin.core.model

import kotlinx.datetime.Instant

/**
 * A budget. A label on the pool of money in in-budget accounts, not a place money
 * sits: funding it is an [Assignment] and moves nothing, spending from it is an
 * expense out of a real account carrying this envelope's id.
 *
 * [startedAt] bounds what it's charged for — spending recorded earlier stays in
 * reports but not in this envelope's balance. [monthlyTarget] is optional, the
 * figure a month's spending is read against when there's no funding schedule.
 */
data class Envelope(
  val id: EnvelopeId,
  val name: String,
  val currency: String,
  val monthlyTarget: Money?,
  val startedAt: Instant,
  val color: String?,
  val icon: String?,
  val displayOrder: Int,
  val createdAt: Instant,
  val updatedAt: Instant,
  val archivedAt: Instant?,
) {
  val isArchived: Boolean get() = archivedAt != null
}

/** An [Envelope] with what's left in it: assigned in − assigned out − spent + refunded. */
data class EnvelopeBalance(
  val envelope: Envelope,
  val balance: Money,
)

/**
 * Money given a job: [amount] moved between envelopes, where a null side is
 * Unassigned. Fund is `null → Food`, move is `Fun → Food`, release is `Food → null`.
 */
data class Assignment(
  val id: AssignmentId,
  val fromEnvelopeId: EnvelopeId?,
  val toEnvelopeId: EnvelopeId?,
  val amount: Money,
  val recordedAt: Instant,
  val recurringId: RecurringScheduleId?,
  val note: String?,
  val createdAt: Instant,
  val updatedAt: Instant,
)
