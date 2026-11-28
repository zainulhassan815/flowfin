package com.flowfin.core.model

import kotlin.jvm.JvmInline
import kotlin.uuid.Uuid

/**
 * Strongly-typed primary keys. Each ID is a distinct type so the compiler
 * rejects passing an [AccountId] where a [CategoryId] is expected.
 *
 * Backed by [Uuid] (UUIDv7, time-ordered): structural equality and a clean
 * string form come for free, unlike a raw `ByteArray`. The database stores the
 * 16 raw bytes — `core:database`'s adapters convert via [Uuid.toByteArray] and
 * [Uuid.fromByteArray].
 */

@JvmInline value class AccountId(val value: Uuid)

@JvmInline value class CategoryId(val value: Uuid)

@JvmInline value class PersonId(val value: Uuid)

@JvmInline value class DebtId(val value: Uuid)

@JvmInline value class TransactionId(val value: Uuid)

@JvmInline value class RecurringScheduleId(val value: Uuid)

@JvmInline value class EnvelopeId(val value: Uuid)

@JvmInline value class AssignmentId(val value: Uuid)

@JvmInline value class CaptureId(val value: Uuid)

@JvmInline value class AccountSourceId(val value: Uuid)

@JvmInline value class CheckpointId(val value: Uuid)

@JvmInline value class CaptureRuleId(val value: Uuid)

@JvmInline value class AttachmentId(val value: Uuid)

@JvmInline value class FavouriteId(val value: Uuid)

/** Ties ledger rows written as one operation. A row on its own is its own group. */
@JvmInline value class GroupId(val value: Uuid)

/**
 * What filed a row the user didn't confirm by hand: [MATCH] for a capture matched to
 * something expected (a bill, a debt, an entry already typed), or a capture rule by
 * id. Stored as its string form.
 */
@JvmInline value class FiledBy(val value: String) {
  companion object {
    val MATCH = FiledBy("MATCH")
    fun rule(id: Uuid): FiledBy = FiledBy("RULE:$id")
  }
}
