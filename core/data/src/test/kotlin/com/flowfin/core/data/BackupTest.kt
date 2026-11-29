package com.flowfin.core.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.flowfin.core.database.FlowFinDatabase
import com.flowfin.core.database.flowFinDatabase
import com.flowfin.core.domain.error.BackupError
import com.flowfin.core.domain.usecase.CreateRealAccount
import com.flowfin.core.domain.usecase.RecordTransaction
import com.flowfin.core.model.BackupSummary
import com.flowfin.core.model.CategoryScope
import com.flowfin.core.model.Money
import com.flowfin.core.model.TransactionDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * seed → back up → restore onto another device's data → every table identical.
 * The source runs in WAL mode with nothing checkpointed, so a backup that copied
 * only the main file would come back empty.
 */
class BackupTest {

  private val now = Instant.parse("2026-11-30T12:00:00Z")
  private val root = Files.createTempDirectory("backup-test").toFile()
  private val drivers = mutableListOf<SqlDriver>()
  private val pins = mutableMapOf<String, Connection>()

  @AfterTest
  fun cleanUp() {
    drivers.forEach { it.close() }
    pins.values.forEach { it.close() }
    root.deleteRecursively()
  }

  private val open = { file: File -> JdbcSqliteDriver("jdbc:sqlite:${file.path}") }

  /** A file database set up the way the Android driver leaves one. */
  private fun device(name: String): Pair<File, FlowFinDatabase> {
    val file = File(root, "$name/flowfin.db").apply { parentFile?.mkdirs() }
    val driver = open(file).also(drivers::add)
    driver.first("PRAGMA journal_mode = WAL")
    FlowFinDatabase.Schema.create(driver)
    driver.execute(null, "PRAGMA user_version = ${FlowFinDatabase.Schema.version}", 0)
    // The JVM driver closes its connection after every call, and the closing one
    // checkpoints the WAL away; Android's pool never closes. A reader held open here
    // keeps the WAL, and since no checkpoint can pass its snapshot, everything written
    // from now on exists only in the WAL.
    pins[name] = DriverManager.getConnection("jdbc:sqlite:${file.path}").apply {
      autoCommit = false
      createStatement().use { it.executeQuery("SELECT count(*) FROM sqlite_master").next() }
    }
    return file to flowFinDatabase(driver)
  }

  private suspend fun FlowFinDatabase.seed() {
    val clock = FixedClock(now)
    val ids = UuidV7Generator()
    val accounts = AccountRepositoryImpl(accountsQueries, ids, clock, Dispatchers.Unconfined)
    val transactions = TransactionRepositoryImpl(transactionsQueries, ids, clock, Dispatchers.Unconfined)
    val categories = CategoryRepositoryImpl(categoriesQueries, ids, clock, Dispatchers.Unconfined)
    val record = RecordTransaction(accounts, transactions, categories, EnvelopeRepositoryImpl(this, ids, clock, Dispatchers.Unconfined))
    val bank = CreateRealAccount(accounts, clock)("Bank", openingBalance = Money(10_000)).rightOrFail()
    val cash = CreateRealAccount(accounts, clock)("Cash", openingBalance = Money(0)).rightOrFail()
    val salary = seedCategory(CategoryScope.INCOME, now)
    record(TransactionDraft.Income(bank.id, Money(150_000), salary, note = "Nov", recordedAt = now)).rightOrFail()
    record(TransactionDraft.Transfer(bank.id, cash.id, Money(5_000), note = null, recordedAt = now)).rightOrFail()
  }

  private fun backupBytes(file: File, db: FlowFinDatabase): ByteArray {
    val snapshot = snapshot(db, file, File(root, "work"), open)
    return ByteArrayOutputStream().also {
      writeBackup(snapshot, Manifest(FORMAT, now), it)
    }.toByteArray()
  }

  @Test
  fun `a restored backup holds exactly what was saved`() = runTest {
    val (sourceFile, source) = device("source")
    source.seed()
    assertTrue(File(sourceFile.path + "-wal").length() > 0, "the seed should still be in the WAL")
    val bytes = backupBytes(sourceFile, source)

    // The other device has its own data, and a WAL left behind that must not be
    // replayed onto the restored file.
    val (targetFile, target) = device("target")
    target.seed()
    drivers.removeLast().close()
    pins.remove("target")!!.close()
    File(targetFile.path + "-wal").writeBytes(ByteArray(4096) { 7 })

    val backupDir = File(root, "target/backup").apply { mkdirs() }
    val incoming = File(backupDir, INCOMING)
    val manifest = readBackup(ByteArrayInputStream(bytes), incoming)
    assertEquals(now, manifest?.createdAt)
    assertEquals(BackupSummary(now, accounts = 2, transactions = 2), checkDatabase(incoming, now, open).rightOrFail())

    move(incoming, File(backupDir, PENDING))
    applyPendingRestore(targetFile, backupDir)

    assertFalse(File(backupDir, PENDING).exists())
    assertFalse(File(targetFile.path + "-wal").exists())
    val restored = open(targetFile).also(drivers::add)
    val live = drivers.first()
    tables(live).forEach { table -> assertEquals(dump(live, table), dump(restored, table), table) }

    val balances = { db: FlowFinDatabase ->
      AccountRepositoryImpl(db.accountsQueries, UuidV7Generator(), FixedClock(now), Dispatchers.Unconfined)
        .observeBalances()
    }
    assertEquals(
      balances(source).first().map { it.account.name to it.balance },
      balances(flowFinDatabase(restored)).first().map { it.account.name to it.balance },
    )
  }

  @Test
  fun `a file that isn't a backup is refused`() {
    val dest = File(root, "incoming.db")
    assertNull(readBackup(ByteArrayInputStream("just some text".encodeToByteArray()), dest))
    dest.writeText("not sqlite")
    assertEquals(BackupError.NotABackup, checkDatabase(dest, now, open).leftOrFail())
  }

  @Test
  fun `an oversized manifest is refused without being read whole`() {
    // A valid manifest padded with 64 MiB of whitespace: it parses if read whole, and
    // compresses to a few KB, so only the cap stops it.
    val bytes = ByteArrayOutputStream().also { out ->
      java.util.zip.ZipOutputStream(out).use { zip ->
        zip.putNextEntry(java.util.zip.ZipEntry(MANIFEST_ENTRY))
        zip.write(Manifest(FORMAT, now).toJson().encodeToByteArray())
        val chunk = ByteArray(1 shl 20) { ' '.code.toByte() }
        repeat(64) { zip.write(chunk) }
        zip.closeEntry()
        zip.putNextEntry(java.util.zip.ZipEntry(DB_ENTRY))
        zip.write(1)
        zip.closeEntry()
      }
    }.toByteArray()
    assertNull(readBackup(ByteArrayInputStream(bytes), File(root, "incoming.db")))
  }

  @Test
  fun `a backup from a newer schema is refused before it's opened`() = runTest {
    val (file, db) = device("newer")
    val snapshot = snapshot(db, file, File(root, "work"), open)
    RandomAccessFile(snapshot, "rw").use {
      it.seek(60)
      it.writeInt((FlowFinDatabase.Schema.version + 1).toInt())
    }
    assertEquals(BackupError.FromNewerVersion, checkDatabase(snapshot, now, open).leftOrFail())
  }

  @Test
  fun `nothing armed means nothing moves`() {
    val (file, _) = device("idle")
    val before = file.readBytes()
    applyPendingRestore(file, File(root, "idle/backup"))
    assertTrue(before.contentEquals(file.readBytes()))
  }

  private fun tables(driver: SqlDriver): List<String> =
    driver.strings("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name")

  /** Every row of [table] as one string, blobs included — `quote()` renders them as X'…'. */
  private fun dump(driver: SqlDriver, table: String): List<String> {
    val columns = driver.strings("SELECT name FROM pragma_table_info('$table')")
    return driver.strings("SELECT ${columns.joinToString(" || '|' || ") { "quote($it)" }} FROM $table ORDER BY rowid")
  }

  private fun SqlDriver.first(sql: String) =
    executeQuery(null, sql, { c -> c.next(); QueryResult.Value(Unit) }, 0)

  private fun SqlDriver.strings(sql: String): List<String> =
    executeQuery(null, sql, { c ->
      QueryResult.Value(buildList { while (c.next().value) add(c.getString(0)!!) })
    }, 0).value
}
