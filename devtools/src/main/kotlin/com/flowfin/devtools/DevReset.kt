package com.flowfin.devtools

import com.flowfin.core.database.FlowFinDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Debug-only: empties every table in one transaction, in foreign-key-safe order.
 * Children before parents — transactions reference accounts and budgets (RESTRICT),
 * categories point at budgets, debts reference persons — so the order below never
 * trips a constraint without disabling enforcement.
 */
internal class DevReset(
  private val db: FlowFinDatabase,
  private val dispatcher: CoroutineDispatcher,
) {
  suspend fun wipeAll() = withContext(dispatcher) {
    db.devQueries.transaction {
      // Checkpoints and account sources go with their accounts (ON DELETE CASCADE).
      db.devQueries.deleteAllCaptureData()
      db.devQueries.deleteAllAttachments()
      db.devQueries.deleteAllCaptureRules()
      db.devQueries.deleteAllFavourites()
      db.devQueries.deleteAllTransactions()
      db.devQueries.deleteAllAssignments()
      db.devQueries.deleteAllRecurring()
      db.devQueries.deleteAllDebts()
      db.devQueries.deleteAllAccounts()
      db.devQueries.deleteAllCategories() // before budgets: categories point at them
      db.devQueries.deleteAllEnvelopes()
      db.devQueries.deleteAllPersons()
    }
  }
}
