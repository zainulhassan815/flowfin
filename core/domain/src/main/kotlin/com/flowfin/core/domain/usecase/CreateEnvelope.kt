package com.flowfin.core.domain.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.flowfin.core.domain.error.EnvelopeError
import com.flowfin.core.domain.repository.CategoryRepository
import com.flowfin.core.domain.repository.EnvelopeRepository
import com.flowfin.core.model.CategoryId
import com.flowfin.core.model.Envelope
import com.flowfin.core.model.Money

/**
 * Creates a budget envelope and, optionally, points [categories] at it so their
 * spending draws on it by default. The envelope is the part that can't be skipped:
 * a category that fails to repoint is left as it was rather than undoing the budget.
 */
class CreateEnvelope(
  private val envelopes: EnvelopeRepository,
  private val categories: CategoryRepository,
) {
  suspend operator fun invoke(
    name: String,
    currency: String = "PKR",
    monthlyTarget: Money? = null,
    categoryIds: List<CategoryId> = emptyList(),
    color: String? = null,
    icon: String? = null,
    displayOrder: Int = 0,
  ): Either<EnvelopeError, Envelope> = either {
    ensure(name.isNotBlank()) { EnvelopeError.NameBlank }
    ensure(monthlyTarget == null || monthlyTarget.isPositive) { EnvelopeError.AmountNotPositive }
    val envelope = envelopes.create(
      name = name.trim(),
      currency = currency,
      monthlyTarget = monthlyTarget,
      color = color,
      icon = icon,
      displayOrder = displayOrder,
    ).bind()
    categoryIds.forEach { categories.setDefaultEnvelope(it, envelope.id) }
    envelope
  }
}
