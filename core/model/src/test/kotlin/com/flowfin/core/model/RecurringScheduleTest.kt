package com.flowfin.core.model

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * A schedule's kind is stored, not derived. What still needs pinning is which kinds
 * count as money leaving your accounts: the Recurring tab's monthly figure sums
 * expenses, and a budget's funding moves nothing, so counting it would inflate it.
 */
class RecurringScheduleTest {

  @Test
  fun `only an expense is an expense`() {
    assertTrue(schedule(RecurringKind.EXPENSE).isExpense)
    assertFalse(schedule(RecurringKind.INCOME).isExpense)
  }

  @Test
  fun `a budget's funding is not an expense`() {
    assertFalse(schedule(RecurringKind.ASSIGN).isExpense)
  }

  private fun schedule(kind: RecurringKind) = RecurringSchedule(
    id = RecurringScheduleId(Uuid.generateV7()),
    name = "Anything",
    kind = kind,
    amount = Money(100_000),
    amountIsEstimate = false,
    fromAccountId = null,
    toAccountId = null,
    categoryId = null,
    envelopeId = null,
    recurrence = Recurrence.Monthly(dayOfMonth = 1),
    nextDueAt = Instant.parse("2026-09-01T00:00:00Z"),
    status = RecurringStatus.ACTIVE,
    pausedAt = null,
    createdAt = Instant.parse("2026-08-01T00:00:00Z"),
    updatedAt = Instant.parse("2026-08-01T00:00:00Z"),
  )
}
