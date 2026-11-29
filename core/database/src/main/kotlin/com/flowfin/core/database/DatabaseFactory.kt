package com.flowfin.core.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

/** The database's file name under the app's databases directory. */
const val DATABASE_NAME = "flowfin.db"

/**
 * Builds the SQLite driver backing [FlowFinDatabase].
 *
 * Sets `PRAGMA foreign_keys = ON` and `journal_mode = WAL` on every
 * connection — both pragmas are per-connection in SQLite and don't persist,
 * so they must be re-applied here.
 */
fun flowFinDatabaseDriver(
  context: Context,
  fileName: String = DATABASE_NAME,
): SqlDriver = AndroidSqliteDriver(
  schema = FlowFinDatabase.Schema,
  context = context,
  name = fileName,
  callback = object : AndroidSqliteDriver.Callback(FlowFinDatabase.Schema) {
    override fun onOpen(db: SupportSQLiteDatabase) {
      super.onOpen(db)
      db.setForeignKeyConstraintsEnabled(true)
      // `journal_mode = WAL` returns the resulting mode as a row, so it must run
      // as a query — execSQL rejects statements that return data. `synchronous`
      // returns nothing, so execSQL is fine there.
      db.query("PRAGMA journal_mode = WAL").use { it.moveToFirst() }
      db.execSQL("PRAGMA synchronous = NORMAL")
    }
  },
)

/** Constructs the typed [FlowFinDatabase] with every column adapter wired up. */
fun flowFinDatabase(driver: SqlDriver): FlowFinDatabase = FlowFinDatabase(
  driver = driver,
  accountsAdapter = Accounts.Adapter(
    idAdapter = AccountIdAdapter,
    subtypeAdapter = AccountSubtypeAdapter,
    opening_balance_atAdapter = InstantAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
    archived_atAdapter = InstantAdapter,
  ),
  categoriesAdapter = Categories.Adapter(
    idAdapter = CategoryIdAdapter,
    scopeAdapter = CategoryScopeAdapter,
    default_envelope_idAdapter = EnvelopeIdAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
    archived_atAdapter = InstantAdapter,
  ),
  personsAdapter = Persons.Adapter(
    idAdapter = PersonIdAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
    archived_atAdapter = InstantAdapter,
  ),
  recurring_schedulesAdapter = Recurring_schedules.Adapter(
    idAdapter = RecurringScheduleIdAdapter,
    kindAdapter = RecurringKindAdapter,
    from_account_idAdapter = AccountIdAdapter,
    to_account_idAdapter = AccountIdAdapter,
    category_idAdapter = CategoryIdAdapter,
    envelope_idAdapter = EnvelopeIdAdapter,
    cadenceAdapter = CadenceAdapter,
    next_due_atAdapter = InstantAdapter,
    statusAdapter = RecurringStatusAdapter,
    paused_atAdapter = InstantAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
  ),
  debtsAdapter = Debts.Adapter(
    idAdapter = DebtIdAdapter,
    person_idAdapter = PersonIdAdapter,
    directionAdapter = DebtDirectionAdapter,
    statusAdapter = DebtStatusAdapter,
    origin_transaction_idAdapter = TransactionIdAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
    settled_atAdapter = InstantAdapter,
  ),
  envelopesAdapter = Envelopes.Adapter(
    idAdapter = EnvelopeIdAdapter,
    started_atAdapter = InstantAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
    archived_atAdapter = InstantAdapter,
  ),
  assignmentsAdapter = Assignments.Adapter(
    idAdapter = AssignmentIdAdapter,
    from_envelope_idAdapter = EnvelopeIdAdapter,
    to_envelope_idAdapter = EnvelopeIdAdapter,
    recorded_atAdapter = InstantAdapter,
    recurring_idAdapter = RecurringScheduleIdAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
  ),
  capturesAdapter = Captures.Adapter(
    idAdapter = CaptureIdAdapter,
    group_idAdapter = GroupIdAdapter,
    channelAdapter = CaptureChannelAdapter,
    occurred_atAdapter = InstantAdapter,
    account_idAdapter = AccountIdAdapter,
    proposed_kindAdapter = TransactionKindAdapter,
    proposed_category_idAdapter = CategoryIdAdapter,
    statusAdapter = CaptureStatusAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
  ),
  account_sourcesAdapter = Account_sources.Adapter(
    idAdapter = AccountSourceIdAdapter,
    account_idAdapter = AccountIdAdapter,
    channelAdapter = CaptureChannelAdapter,
  ),
  balance_checkpointsAdapter = Balance_checkpoints.Adapter(
    idAdapter = CheckpointIdAdapter,
    account_idAdapter = AccountIdAdapter,
    observed_atAdapter = InstantAdapter,
    sourceAdapter = CheckpointSourceAdapter,
    capture_idAdapter = CaptureIdAdapter,
    resolved_atAdapter = InstantAdapter,
    created_atAdapter = InstantAdapter,
  ),
  capture_rulesAdapter = Capture_rules.Adapter(
    idAdapter = CaptureRuleIdAdapter,
    category_idAdapter = CategoryIdAdapter,
    envelope_idAdapter = EnvelopeIdAdapter,
    last_corrected_atAdapter = InstantAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
  ),
  attachmentsAdapter = Attachments.Adapter(
    idAdapter = AttachmentIdAdapter,
    group_idAdapter = GroupIdAdapter,
    created_atAdapter = InstantAdapter,
  ),
  favouritesAdapter = Favourites.Adapter(
    idAdapter = FavouriteIdAdapter,
    kindAdapter = TransactionKindAdapter,
    from_account_idAdapter = AccountIdAdapter,
    to_account_idAdapter = AccountIdAdapter,
    category_idAdapter = CategoryIdAdapter,
    envelope_idAdapter = EnvelopeIdAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
  ),
  transactionsAdapter = Transactions.Adapter(
    idAdapter = TransactionIdAdapter,
    group_idAdapter = GroupIdAdapter,
    kindAdapter = TransactionKindAdapter,
    from_account_idAdapter = AccountIdAdapter,
    to_account_idAdapter = AccountIdAdapter,
    category_idAdapter = CategoryIdAdapter,
    envelope_idAdapter = EnvelopeIdAdapter,
    recorded_atAdapter = InstantAdapter,
    sourceAdapter = TransactionSourceAdapter,
    filed_byAdapter = FiledByAdapter,
    recurring_idAdapter = RecurringScheduleIdAdapter,
    debt_idAdapter = DebtIdAdapter,
    created_atAdapter = InstantAdapter,
    updated_atAdapter = InstantAdapter,
  ),
)
