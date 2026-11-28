package com.flowfin.core.domain.error

import com.flowfin.core.model.EnvelopeId

/**
 * Failures when creating, funding or archiving budget envelopes. Per-aggregate
 * sealed type; [Unexpected] is the coarse backstop for a database failure we
 * didn't pre-check.
 */
sealed interface EnvelopeError {
  data object NameBlank : EnvelopeError
  data class DuplicateName(val name: String) : EnvelopeError
  data class NotFound(val id: EnvelopeId) : EnvelopeError
  data class Archived(val id: EnvelopeId) : EnvelopeError
  data object AmountNotPositive : EnvelopeError

  /** An assignment from an envelope into itself, or with neither side set. */
  data object NoMovement : EnvelopeError
  data object CurrencyMismatch : EnvelopeError
  data class Unexpected(val cause: Throwable) : EnvelopeError
}
