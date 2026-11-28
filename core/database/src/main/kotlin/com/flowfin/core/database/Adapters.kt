package com.flowfin.core.database

import app.cash.sqldelight.ColumnAdapter
import app.cash.sqldelight.EnumColumnAdapter
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.AccountSourceId
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.AttachmentId
import com.flowfin.core.model.CaptureChannel
import com.flowfin.core.model.CaptureId
import com.flowfin.core.model.CaptureRuleId
import com.flowfin.core.model.CaptureStatus
import com.flowfin.core.model.CheckpointId
import com.flowfin.core.model.CheckpointSource
import com.flowfin.core.model.FavouriteId
import com.flowfin.core.model.AssignmentId
import com.flowfin.core.model.Cadence
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.DebtDirection
import com.flowfin.core.model.DebtId
import com.flowfin.core.model.DebtStatus
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.model.FiledBy
import com.flowfin.core.model.GroupId
import com.flowfin.core.model.PersonId
import com.flowfin.core.model.RecurringKind
import com.flowfin.core.model.RecurringScheduleId
import com.flowfin.core.model.RecurringStatus
import com.flowfin.core.model.TransactionId
import com.flowfin.core.model.TransactionKind
import com.flowfin.core.model.TransactionSource
import kotlinx.datetime.Instant
import kotlin.uuid.Uuid

/**
 * Column adapters wiring the typed values in `core:model` to their SQLite
 * columns. Register them when constructing the generated database
 * (`FlowFinDatabase(driver, accountsAdapter = Accounts.Adapter(...))`).
 *
 * IDs are [Uuid] in the model and 16 raw bytes on disk.
 */

val AccountIdAdapter           = idAdapter(::AccountId)            { it.value }
val CategoryIdAdapter          = idAdapter(::CategoryId)           { it.value }
val PersonIdAdapter            = idAdapter(::PersonId)             { it.value }
val DebtIdAdapter              = idAdapter(::DebtId)               { it.value }
val TransactionIdAdapter       = idAdapter(::TransactionId)        { it.value }
val RecurringScheduleIdAdapter = idAdapter(::RecurringScheduleId)  { it.value }
val EnvelopeIdAdapter          = idAdapter(::EnvelopeId)           { it.value }
val AssignmentIdAdapter        = idAdapter(::AssignmentId)         { it.value }
val GroupIdAdapter             = idAdapter(::GroupId)              { it.value }
val CaptureIdAdapter           = idAdapter(::CaptureId)            { it.value }
val AccountSourceIdAdapter     = idAdapter(::AccountSourceId)      { it.value }
val CheckpointIdAdapter        = idAdapter(::CheckpointId)         { it.value }
val CaptureRuleIdAdapter       = idAdapter(::CaptureRuleId)        { it.value }
val AttachmentIdAdapter        = idAdapter(::AttachmentId)         { it.value }
val FavouriteIdAdapter         = idAdapter(::FavouriteId)          { it.value }

val AccountSubtypeAdapter  = EnumColumnAdapter<AccountSubtype>()
val CategoryScopeAdapter   = EnumColumnAdapter<CategoryScope>()
val DebtDirectionAdapter   = EnumColumnAdapter<DebtDirection>()
val DebtStatusAdapter      = EnumColumnAdapter<DebtStatus>()
val RecurringStatusAdapter = EnumColumnAdapter<RecurringStatus>()
val CadenceAdapter         = EnumColumnAdapter<Cadence>()
val TransactionKindAdapter = EnumColumnAdapter<TransactionKind>()
val TransactionSourceAdapter = EnumColumnAdapter<TransactionSource>()
val RecurringKindAdapter   = EnumColumnAdapter<RecurringKind>()
val CaptureChannelAdapter  = EnumColumnAdapter<CaptureChannel>()
val CaptureStatusAdapter   = EnumColumnAdapter<CaptureStatus>()
val CheckpointSourceAdapter = EnumColumnAdapter<CheckpointSource>()

val FiledByAdapter: ColumnAdapter<FiledBy, String> = object : ColumnAdapter<FiledBy, String> {
  override fun decode(databaseValue: String): FiledBy = FiledBy(databaseValue)
  override fun encode(value: FiledBy): String = value.value
}

val InstantAdapter: ColumnAdapter<Instant, Long> = object : ColumnAdapter<Instant, Long> {
  override fun decode(databaseValue: Long): Instant = Instant.fromEpochMilliseconds(databaseValue)
  override fun encode(value: Instant): Long = value.toEpochMilliseconds()
}

private inline fun <T : Any> idAdapter(
  crossinline wrap: (Uuid) -> T,
  crossinline unwrap: (T) -> Uuid,
): ColumnAdapter<T, ByteArray> = object : ColumnAdapter<T, ByteArray> {
  override fun decode(databaseValue: ByteArray): T = wrap(Uuid.fromByteArray(databaseValue))
  override fun encode(value: T): ByteArray = unwrap(value).toByteArray()
}
