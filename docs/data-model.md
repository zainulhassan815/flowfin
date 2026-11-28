# FlowFin — data model

Schema v2. Design rationale and the stress-test matrix that shaped it: [`schema-v2.md`](schema-v2.md).

Money is a single ledger (`transactions`). Everything else is either a relationship pointing at it (debts, schedules), a layer over it (budgets), or something the app heard that may become part of it (captures). Every balance is computed on read.

## Principles

1. **Money is one table.** Every movement of real money is a row in `transactions`.
2. **Accounts hold money; budgets are labels on it.** An account is a place money sits. A budget (an *envelope*) says what part of the pool is for. Funding a budget moves nothing.
3. **Balances are computed.** No stored counters, no caches.
4. **Nothing captured counts until it's filed.** Signals live in `captures`; only a confirm (or a trusted rule) writes ledger rows.
5. **Checkpoints observe, they never set.** A difference between the bank's figure and the ledger's is fixed with an explicit row, so history always explains the number.

## Conventions

- IDs are UUIDv7 stored as `BLOB(16)`, each with a typed wrapper (`AccountId`, `EnvelopeId`, `GroupId`, …).
- Money is `INTEGER` minor units (paise for PKR). No floats.
- Timestamps are epoch milliseconds; `kotlinx.datetime.Instant` in Kotlin.
- `PRAGMA foreign_keys = ON` and `journal_mode = WAL` are set by the driver on every connection.
- Enum columns are `TEXT` with a `CHECK`; names match the Kotlin enums exactly.
- Trigger bodies use lowercase `new` / `old` (uppercase trips the SQLDelight parser).

---

## The money

### accounts — where money sits

| column | notes |
|---|---|
| `id`, `name` | name unique among non-archived |
| `subtype` | `BANK` \| `CASH` \| `WALLET` \| `CARD` \| `SAVINGS` \| `OTHER`. Drives the default icon, and tells a parser that a `CARD` message reports available limit, not balance |
| `in_budget` | `1`: part of the pool budgets divide up. `0`: tracked but kept out (savings, a committee) |
| `currency` | ISO 4217, `PKR` at launch |
| `opening_balance_minor`, `opening_balance_at` | the balance **as of** that instant |
| `color`, `icon`, `display_order`, timestamps, `archived_at` | |

**Balance** = opening + Σ in − Σ out, over rows with `recorded_at >= opening_balance_at`. Rows recorded earlier are history: they show in reports, not in the balance. That's what lets a 90-day SMS import sit behind an opening balance taken from today's SMS without counting twice.

A `CARD` account's balance is expected to go negative. Archive instead of delete.

### transactions — the ledger

| column | notes |
|---|---|
| `id`, `group_id` | a row on its own is its own group; rows written together share one |
| `kind` | see below |
| `from_account_id`, `to_account_id` | `ON DELETE RESTRICT` |
| `amount_minor` | `> 0` |
| `category_id` | `ON DELETE SET NULL` |
| `envelope_id` | the budget it draws on. **Stamped at write time**, defaulting from the category, so moving a category never rewrites past months |
| `payee`, `note` | |
| `recorded_at` | the user-facing date |
| `source` | `MANUAL` \| `CAPTURE` \| `RECURRING` \| `IMPORT` \| `SYSTEM` |
| `filed_by` | null when the user confirmed it; `MATCH` or `RULE:<id>` when the app filed it |
| `recurring_id`, `debt_id` | `debt_id` is deferred, so a debt and its origin row insert in one transaction |

**Kinds**

| kind | from | to | category | envelope |
|---|---|---|---|---|
| `INCOME` | — | account | income scope | — |
| `EXPENSE` | account | — | expense scope | optional |
| `REFUND` | — | account | expense scope | optional — credits the budget back |
| `TRANSFER` | account | account | — | only when money leaves the pool: from an in-budget account to an off-budget one (a savings goal) |
| `ADJUSTMENT` | exactly one side | | — | — |
| `DEBT_BORROW` | — | account or none | — | — |
| `DEBT_LEND` | account or none | — | — | — |
| `DEBT_REPAY_OUT` | account or none | — | — | — |
| `DEBT_REPAY_IN` | — | account or none | — | — |

Shapes are enforced by one per-kind `CHECK`. Only `INCOME` / `EXPENSE` rows carry a `recurring_id`.

**Triggers:** both endpoints share a currency; a category's scope matches the kind (`REFUND` takes expense scope); an envelope shares its account's currency; a budgeted `TRANSFER` must leave the pool; nothing is written to an archived account.

### categories

Expense and income tags. Defaults are seeded and immutable; customs are archivable. `default_envelope_id` (expense scope only, `ON DELETE SET NULL`) is the budget an expense in this category draws on unless the entry says otherwise. It's only a default — the row stamps its own.

---

## Budgets

### envelopes

| column | notes |
|---|---|
| `id`, `name` | name unique among non-archived |
| `currency` | |
| `monthly_target_minor` | optional: the figure a month is read against when there's no funding schedule |
| `started_at` | spending recorded earlier isn't charged here |
| `color`, `icon`, `display_order`, timestamps, `archived_at` | |

### assignments — giving money a job

`from_envelope_id` → `to_envelope_id`, either side NULL meaning *Unassigned*. Fund is `NULL → Food`; move is `Fun → Food`; release is `Food → NULL`. `recurring_id` links the firings of a funding schedule. No real balance changes, which is why this isn't a ledger row.

Archiving an envelope writes a release for whatever is left (or a cover for an overspend) and clears categories that defaulted to it, in one transaction.

### The figures

```
envelope(e) = Σ assigned in − Σ assigned out
            − Σ EXPENSE and TRANSFER with envelope_id = e, since e.started_at
            + Σ REFUND with envelope_id = e, since e.started_at

pool        = Σ balance(a) for active, in-budget accounts in the base currency
unassigned  = pool − Σ envelope(e) for active envelopes        (signed)
```

Unspent money rolls over. An envelope may go negative (warn, don't block). A budget's status reads against this month when it has a monthly figure (a monthly funding schedule, else its target), otherwise against its lifetime funding. See `ObserveBudgetStatus`.

---

## Relationships

### recurring_schedules

A template with an explicit `kind`: `INCOME` and `EXPENSE` fire ledger rows; `ASSIGN` (a budget's funding) fires an assignment into `envelope_id`. `amount_is_estimate` marks a bill whose amount varies, so a captured payment can match it within a tolerance. Cadence columns as before: `WEEKLY` uses `day_of_week`, `MONTHLY` `day_of_month`, `YEARLY` both day and `month_of_year`. Pending is computed (`ACTIVE` and `next_due_at <= now`).

### debts, persons

Unchanged from v1. A debt is a relationship with a person; the money moves as `DEBT_*` rows. Remaining is computed; `status` is user-set so forgiveness is possible. Persons are unique case-insensitively among non-archived.

---

## Capture and sync

These tables exist; the features writing to them arrive with the "Auto-capture & quick entry" project.

| table | holds |
|---|---|
| `captures` | Every signal heard (`SMS`, `NOTIFICATION`, `RECEIPT`, `SHARE`, `IMPORT`) and what became of it (`DRAFT`, `FILED`, `DISMISSED`, `DUPLICATE`, `IGNORED`). The parser's proposal (kind, amount, payee, category, confidence), the reported balance, the bank's reference, and a content hash. Points at a ledger **group**. Unique on `(channel, content_hash)`. `raw_text` is purged after 90 days |
| `account_sources` | Sender id or app package, plus optional last digits → account. A NULL mask is the sender's catch-all; an exact mask wins |
| `balance_checkpoints` | What an account held per a captured message (`CAPTURE`) or a cash count (`COUNT`), with a ledger-balance-as-of query to compare. `resolved_at` once accepted or fixed |
| `capture_rules` | sender / payee pattern / amount band → category and budget, with `confirmations`, `auto_file`, `last_corrected_at`. A correction resets trust |
| `attachments` | Files for a ledger group (path relative to app storage). `orphans` finds files no row or live draft points at |
| `favourites` | One-tap entry templates (expense, income or transfer shapes; amount optional) |

**Duplicates.** The same reference is the same payment. Otherwise, the same amount and account close in time from a *different* channel is the same payment unless the reported balances differ; one channel never merges with itself unless the text is identical.

---

## Delete policies

Default `RESTRICT`. Exceptions: `transactions.category_id`, `transactions.recurring_id`, `assignments.recurring_id`, `categories.default_envelope_id`, captures' and rules' and favourites' category/envelope links → `SET NULL`. `account_sources`, `balance_checkpoints` and `favourites` cascade with their account. Accounts, envelopes, custom categories and persons are archived, not deleted.

## Decisions

- **Single-row transactions, not double-entry**; groups tie multi-row operations together.
- **`kind` stored, not derived**, and shape-checked by the database.
- **Budgets outside the ledger.** An assignment isn't a movement of money, so it doesn't live in the table of movements of money.
- **No migrations before launch.** The pre-launch policy is a fresh install. After the first Play upload every change needs a `.sqm` migration.
- **Settings live in Proto DataStore**, not here.
