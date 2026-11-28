package com.flowfin.core.data

import com.flowfin.core.database.FlowFinDatabase
import com.flowfin.core.domain.usecase.CreateRealAccount
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.AccountSourceId
import com.flowfin.core.model.AttachmentId
import com.flowfin.core.model.CaptureChannel
import com.flowfin.core.model.CaptureId
import com.flowfin.core.model.CaptureRuleId
import com.flowfin.core.model.CaptureStatus
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.CheckpointId
import com.flowfin.core.model.CheckpointSource
import com.flowfin.core.model.FavouriteId
import com.flowfin.core.model.GroupId
import com.flowfin.core.model.Money
import com.flowfin.core.model.TransactionDraft
import com.flowfin.core.model.TransactionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

/**
 * The capture and sync tables' own rules, run against real SQLite: what a
 * duplicate is, which account a sender maps to, how a checkpoint compares with
 * the ledger, how trust resets, and which favourite shapes are legal.
 */
class CaptureSchemaTest {

  private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)
  private val db = inMemoryDatabase()
  private val ids = UuidV7Generator()
  private val clock = FixedClock(now)
  private val accounts = AccountRepositoryImpl(db.accountsQueries, ids, clock, Dispatchers.Unconfined)
  private val transactions = TransactionRepositoryImpl(db.transactionsQueries, ids, clock, Dispatchers.Unconfined)
  private val createReal = CreateRealAccount(accounts, FixedClock(now - 30.days))

  @Test
  fun `the same message on one channel is one capture`() = runTest {
    val hash = byteArrayOf(1, 2, 3)
    db.capture(hash = hash)

    assertFailsWith<Exception> { db.capture(hash = hash) }
    // The same text arriving as a notification is a different capture — whether
    // it's the same payment is the matcher's call, not the schema's.
    db.capture(hash = hash, channel = CaptureChannel.NOTIFICATION)
    assertEquals(2L, db.capturesQueries.countDrafts().executeAsOne())
  }

  @Test
  fun `raw text is purged but the capture and its hash stay`() = runTest {
    val old = db.capture(hash = byteArrayOf(9), at = now - 100.days, text = "HBL: Rs 600 debited")

    db.capturesQueries.purgeRawTextBefore(now - 90.days)

    val row = db.capturesQueries.selectById(old).executeAsOne()
    assertNull(row.raw_text)
    assertTrue(row.content_hash.contentEquals(byteArrayOf(9)))
  }

  @Test
  fun `an exact mask beats a sender's catch-all`() = runTest {
    val main = createReal("HBL").rightOrFail()
    val second = createReal("HBL Savings").rightOrFail()
    db.accountSourcesQueries.insert(AccountSourceId(Uuid.generateV7()), main.id, CaptureChannel.SMS, "HBL", null)
    db.accountSourcesQueries.insert(AccountSourceId(Uuid.generateV7()), second.id, CaptureChannel.SMS, "HBL", "4321")

    assertEquals(second.id, db.accountSourcesQueries.findAccount(CaptureChannel.SMS, "HBL", "4321").executeAsOne())
    assertEquals(main.id, db.accountSourcesQueries.findAccount(CaptureChannel.SMS, "HBL", "9999").executeAsOne())
    // One catch-all per sender, even though its mask is NULL.
    assertFailsWith<Exception> {
      db.accountSourcesQueries.insert(AccountSourceId(Uuid.generateV7()), second.id, CaptureChannel.SMS, "HBL", null)
    }
  }

  @Test
  fun `a checkpoint compares against the ledger as of its moment`() = runTest {
    val bank = createReal("Bank", openingBalance = Money(150_000)).rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, now)
    transactions.record(TransactionDraft.Expense(bank.id, Money(600), groceries, null, note = null, recordedAt = now - 2.hours)).rightOrFail()
    // A later purchase the checkpoint can't know about yet.
    transactions.record(TransactionDraft.Expense(bank.id, Money(400), groceries, null, note = null, recordedAt = now + 2.hours)).rightOrFail()

    db.balanceCheckpointsQueries.insert(CheckpointId(Uuid.generateV7()), bank.id, now, 149_400, CheckpointSource.CAPTURE, null, now)

    val reported = db.balanceCheckpointsQueries.latestForAccount(bank.id).executeAsOne().balance_minor
    val ledger = db.balanceCheckpointsQueries.ledgerBalanceAt(asOf = now, accountId = bank.id).executeAsOne()
    assertEquals(reported, ledger)
  }

  @Test
  fun `a cash count can't claim to come from a capture`() = runTest {
    val cash = createReal("Cash").rightOrFail()
    val capture = db.capture(hash = byteArrayOf(4))

    assertFailsWith<Exception> {
      db.balanceCheckpointsQueries.insert(CheckpointId(Uuid.generateV7()), cash.id, now, 2_300, CheckpointSource.COUNT, capture, now)
    }
  }

  @Test
  fun `a correction resets a rule's trust`() = runTest {
    val groceries = db.seedCategory(CategoryScope.EXPENSE, now)
    val rule = CaptureRuleId(Uuid.generateV7())
    db.captureRulesQueries.insert(rule, null, "IMTIAZ", null, null, groceries, null, now, now)
    repeat(4) { db.captureRulesQueries.confirmed(updatedAt = now, id = rule) }
    db.captureRulesQueries.setAutoFile(autoFile = 1, updatedAt = now, id = rule)

    db.captureRulesQueries.corrected(categoryId = groceries, envelopeId = null, correctedAt = now, id = rule)

    val row = db.captureRulesQueries.selectById(rule).executeAsOne()
    assertEquals(0L, row.confirmations)
    assertEquals(0L, row.auto_file)
  }

  @Test
  fun `a rule needs something to match on`() = runTest {
    assertFailsWith<Exception> {
      db.captureRulesQueries.insert(CaptureRuleId(Uuid.generateV7()), null, null, null, null, null, null, now, now)
    }
  }

  @Test
  fun `favourites take the shapes entries do`() = runTest {
    val cash = createReal("Cash").rightOrFail()
    val chai = db.seedCategory(CategoryScope.EXPENSE, now)

    db.favourite(TransactionKind.EXPENSE, from = cash.id, category = chai, amount = 5_000)
    db.favourite(TransactionKind.EXPENSE, from = cash.id, category = chai, amount = null) // amount asked each time

    assertFailsWith<Exception> { db.favourite(TransactionKind.EXPENSE, from = null, category = chai, amount = 5_000) }
    assertFailsWith<Exception> { db.favourite(TransactionKind.DEBT_LEND, from = cash.id, category = null, amount = 5_000) }
    assertEquals(2, db.favouritesQueries.selectAll().executeAsList().size)
  }

  @Test
  fun `an attachment with neither rows nor a live draft is an orphan`() = runTest {
    val bank = createReal("Bank").rightOrFail()
    val groceries = db.seedCategory(CategoryScope.EXPENSE, now)
    val filed = transactions.record(
      TransactionDraft.Expense(bank.id, Money(600), groceries, null, note = null, recordedAt = now),
    ).rightOrFail()
    val draftGroup = GroupId(Uuid.generateV7())
    db.capture(hash = byteArrayOf(7), group = draftGroup)
    val dismissedGroup = GroupId(Uuid.generateV7())

    db.attach(filed.groupId)
    db.attach(draftGroup)
    val orphan = db.attach(dismissedGroup)

    assertEquals(listOf(orphan), db.attachmentsQueries.orphans().executeAsList().map { it.id })
  }

  private fun FlowFinDatabase.capture(
    hash: ByteArray,
    channel: CaptureChannel = CaptureChannel.SMS,
    at: Instant = now,
    text: String? = null,
    group: GroupId = GroupId(Uuid.generateV7()),
  ): CaptureId {
    val id = CaptureId(Uuid.generateV7())
    capturesQueries.insert(
      id, group, channel, "HBL", at, text, hash, null, null, null,
      TransactionKind.EXPENSE, 600, "Imtiaz", null, 80, CaptureStatus.DRAFT, now, now,
    )
    return id
  }

  private fun FlowFinDatabase.favourite(kind: TransactionKind, from: AccountId?, category: com.flowfin.core.model.CategoryId?, amount: Long?) =
    favouritesQueries.insert(FavouriteId(Uuid.generateV7()), "Chai", kind, from, null, category, null, amount, null, 0, now, now)

  private fun FlowFinDatabase.attach(group: GroupId): AttachmentId {
    val id = AttachmentId(Uuid.generateV7())
    attachmentsQueries.insert(id, group, "receipts/$id.jpg", "image/jpeg", 1_024, now)
    return id
  }
}
