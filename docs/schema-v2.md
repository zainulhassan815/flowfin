# Schema v2 — design

Status: **implemented** (schema and the existing screens), 2026-11-28. Tickets: FLO-78 (envelope
model), FLO-79 (capture schema), and the "Stay in sync" milestone (FLO-102…108). The schema as
built is described in [`data-model.md`](data-model.md); this doc keeps the why and the stress test.

The goal in one line: **the ledger keeps itself in sync with the user's real money, and the
user approves rather than types.** Every change below serves that, or protects it.

---

## 1. What changes, in one picture

| | v1 (today) | v2 |
|---|---|---|
| Envelope | An account (`type = BUDGET`) nested under one real account. Money *moves into it*. | Its own table. A label on the pool of money. Money *is assigned to it*; nothing moves. |
| Funding an envelope | `ALLOCATION` row in `transactions`: Bank → Food. Bank's balance drops. | Row in `assignments`: Unassigned → Food. No real balance changes. |
| Expense | `from` is a real account **or** an envelope, never both. | `from` is always a real account; `envelope_id` is stamped on the row. |
| Which envelope pays | Whatever the user picked as `from`. | Defaults from the category's envelope; can be overridden per row. |
| "HBL" balance in the app | Unallocated money in HBL. Real bank balance = HBL + its envelopes. | The real bank balance. Matches the bank's SMS exactly. |
| Provenance | None. | `source`, `payee`, `group_id`, `filed_by` on every row; raw signals in `captures`. |
| Opening balance | A number with no date. | A number **as of a time**. Rows before it are history, not balance. |
| Drift detection | None. | `balance_checkpoints`: the bank's reported balance or a cash count, compared on read. |

What does **not** change: one money ledger (`transactions`), balances computed on read, `kind`
stored and shape-checked, debts and recurring schedules as relationships pointing at the ledger,
UUIDv7 ids, Long minor units.

---

## 2. Stress test

Each scenario was run against three designs: **v1** (today), **v2-draft** (the proposal as first
agreed: envelopes as labels, envelope derived from the category), and **v2** (this document, after
fixing what the matrix broke). ✓ works · ✗ wrong numbers or impossible · ⚠ works with friction.

### 2.1 Everyday use (positive cases)

| # | Scenario | v1 | v2-draft | v2 | Notes |
|---|---|---|---|---|---|
| P1 | Salary into HBL | ✓ | ✓ | ✓ | `INCOME → HBL`. |
| P2 | Fund Food 20,000 for the month | ✓ | ✓ | ✓ | v2: assignment row; HBL unchanged. |
| P3 | Pay Imtiaz 600 by HBL card | ✓ | ✓ | ✓ | v2: `EXPENSE from HBL`, Groceries → Food. HBL equals the SMS balance. |
| P4 | Chai 50 in cash, from the Food budget | ✗ | ✓ | ✓ | v1 can't charge Food and reduce Cash in one row. The reason for this redesign. |
| P5 | Netflix fires from HBL | ✓ | ✓ | ✓ | Recurring now stamps `envelope_id` too. |
| P6 | ATM withdrawal 10,000 | ✓ | ✓ | ✓ | `TRANSFER HBL → Cash`. No envelope. |
| P7 | Top up JazzCash from HBL | ✓ | ✓ | ✓ | Two SMS → one `TRANSFER`. Needs captures linked to one row (see §3.6). |
| P8 | Lend 5,000 to Sara from HBL | ✓ | ✓ | ✓ | Reduces the pool, so it reduces Unassigned. No envelope. |
| P9 | Move 2,000 from Fun to Food | ✓ | ✓ | ✓ | v2: one assignment row Fun → Food. v1's "same parent" rule disappears. |
| P10 | Unbudgeted spend (bank charges Rs 15) | ✓ | ✓ | ✓ | `envelope_id` NULL → comes out of Unassigned. |
| P11 | Electricity bill paid from JazzCash | ⚠ | ✓ | ✓ | v1: only if Utilities envelope's parent is JazzCash. |
| P12 | Food money kept physically in JazzCash | ✓ | ✓ | ✓ | v2 still correct: pay from JazzCash, Food tracks the amount. |

### 2.2 Automation (the reason for v2)

| # | Scenario | v1 | v2-draft | v2 | Notes |
|---|---|---|---|---|---|
| A1 | SMS "HBL debited 600 at Imtiaz" → draft | ✗ | ✓ | ✓ | v1 needs an envelope the SMS can't know. |
| A2 | Compare HBL with "Avl Bal 149,400" | ⚠ | ✓ | ✓ | v1 must sum HBL + child envelopes. v2 compares directly. |
| A3 | Same payment arrives as SMS **and** app notification | — | ⚠ | ✓ | Needs a raw-signal table with dedupe keys (`captures`). |
| A4 | Two genuine Rs 300 coffees, two SMS a minute apart | — | ✗ | ✓ | Naive dedupe merges them. v2 uses the reported balance as part of identity: it differs. |
| A5 | User typed the expense, then the SMS arrives | — | ⚠ | ✓ | Capture links to the existing row (`group_id`), no second row. |
| A6 | One SMS, split into my share + 3 friends' debts | — | ✗ | ✓ | One signal → four rows. `external_ref` on `transactions` would collide. Moved to `captures`, rows share `group_id`. |
| A7 | One Imtiaz SMS, itemised into Groceries + Household | — | ✗ | ✓ | Same as A6: two `EXPENSE` rows, one group. |
| A8 | ATM SMS with fee: "10,000 withdrawn, fee 23.44" | — | ⚠ | ✓ | `TRANSFER` + `EXPENSE`, one group. |
| A9 | Undo something filed automatically | — | ⚠ | ✓ | Delete the group; captures go back to drafts. `filed_by` explains why it was filed. |
| A10 | Receipt photo + card SMS for the same purchase | — | ⚠ | ✓ | Two captures, one group, attachment kept. |
| A11 | Message from a bank the user hasn't added | — | ✗ | ✓ | Capture with no account. Draft offers "Add Meezan?". `account_sources` remembers the link. |
| A12 | Two HBL accounts | — | ✗ | ✓ | Distinguished by sender + last 4 digits in `account_sources`. |
| A13 | Bank SMS arrives, draft not yet confirmed, balance check runs | — | ✗ | ✓ | Comparison includes pending captures; otherwise every unconfirmed draft looks like drift. |
| A14 | Card "Avl Bal" excludes a pending hold | — | ✗ | ✓ | Tolerance + flag only when two consecutive checkpoints agree on the difference. |

### 2.3 Edge cases that broke the draft

| # | Scenario | v1 | v2-draft | v2 | What breaks, and the fix |
|---|---|---|---|---|---|
| E1 | **Move Chai from Food to Fun** | n/a | ✗ | ✓ | Derived-at-read envelopes rewrite every past month's envelope balances. **Fix: stamp `envelope_id` on the row at write time.** The category only supplies the default. |
| E2 | "This Groceries trip was for the party" | n/a | ✗ | ✓ | Same fix: per-row override of the envelope. "One envelope per category" becomes a default, not a rule. |
| E3 | **Import 90 days of SMS after setting an opening balance** | ✗ | ✗ | ✓ | History is subtracted from a balance that already reflects it. **Fix: `opening_balance_at`. Rows before it are history: counted in reports, not in the balance.** Onboarding can take both from the latest SMS. |
| E4 | Imported Food history makes a new Food envelope deeply negative | n/a | ✗ | ✓ | **Fix: `envelopes.started_at`.** Spending before it doesn't count against the envelope. |
| E5 | **Refund** of 600 from Imtiaz | ⚠ | ✗ | ✓ | Recorded as income, it inflates income and never restores Food. **Fix: `REFUND` kind**: into a real account, expense category, credits the envelope back. |
| E6 | Cash count says 2,300, ledger says 3,000 | ✗ | ✗ | ✓ | No way to book "unknown". **Fix: `ADJUSTMENT` kind** (exactly one side set, no category). Or split into expenses if the user wants categories. |
| E7 | Savings account holding 500,000 | ✓ | ✗ | ✓ | Pool counts it, so "Unassigned 500,000" invites spending it. **Fix: `accounts.in_budget`.** Off-budget accounts are tracked but outside the pool. |
| E8 | Moving money into savings for an "Emergency fund" envelope | ⚠ | ✗ | ✓ | Leaving the pool should draw from that envelope. **Fix: `envelope_id` allowed on a `TRANSFER` from an in-budget to an off-budget account.** |
| E9 | Committee (ROSCA): monthly contribution, payout in month 10 | ⚠ | ✗ | ✓ | Off-budget "Committee" account; contributions are transfers out of the pool (E8), the payout a transfer back. |
| E10 | Credit card purchase, then paying the card from HBL | ⚠ | ✗ | ✓ | Card is a real account that goes negative (`subtype = CARD`). Purchase charges the envelope; paying the card is a neutral transfer. Its SMS reports *available limit*, not balance: `subtype` tells the parser. |
| E11 | Food overspent by 2,000 | ✓ | ⚠ | ✓ | Envelope goes negative (warn, allowed). Unassigned counts it signed, so the overspend shows as still owed; Home shows "safe to spend" net of overspends, and month close offers to cover it. See §4.3. |
| E12 | Assign more than you have (salary not in yet) | ✗ | ⚠ | ✓ | Unassigned goes negative, shown as "assigned Rs X more than you hold". Allowed, like negative balances. |
| E13 | Archive an envelope with Rs 1,200 left | ⚠ | ✗ | ✓ | The 1,200 vanishes from Σ envelopes and silently appears in Unassigned. **Fix: archiving writes an assignment back to Unassigned**, so history explains it. |
| E14 | Archive a real account with money in it | ⚠ | ⚠ | ✓ | Archiving requires a zero balance; the UI offers a transfer or adjustment first. |
| E15 | Delete a custom category used on old rows | ✓ | ✗ | ✓ | `category_id` → NULL. With E1's fix the row keeps its envelope. |
| E16 | Variable bill (electricity) matched to its schedule | — | ⚠ | ✓ | **`recurring_schedules.amount_is_estimate`**: match within a tolerance instead of exactly. |
| E17 | Debt repayment captured from JazzCash ("Ahmed sent you 2,000") | — | ✓ | ✓ | Matcher offers `DEBT_REPAY_IN` against Ahmed's open debt. |
| E18 | Employer reimbursement of 5,000 travel | ✗ | ✗ | ⚠ | Expense + income double-counts both. Recommended flow: a debt "Office owes me". Works today; needs UI guidance only. |
| E19 | Backdated entry into a closed month | ⚠ | ⚠ | ✓ | Allowed, labelled; balance checks recompute on read. `closed_through` in `schema_meta`. |
| E20 | Reinstall, restore backup, SMS re-imported | — | ✗ | ✓ | Captures are in the backup, so their dedupe keys survive and nothing doubles. |
| E21 | Raw SMS text kept forever | — | ✗ | ✓ | Privacy. **Raw text purged after 90 days**; parsed fields and hashes stay. |
| E22 | "Looks right" on a draft with no category | — | ✗ | ✓ | `EXPENSE` requires a category. Needs-input drafts are excluded from bulk confirm. |
| E23 | USD account for freelance income | ✓ | ✗ | ⚠ | Pool can't sum currencies. v2 rule: the pool is the **base currency's** in-budget accounts; envelopes carry a currency; others are effectively off-budget until multi-currency. |

### 2.4 Known gaps, accepted for now

| Gap | Why it's acceptable | When |
|---|---|---|
| Recurring debt payments (bank loan EMIs) | The v1 `CHECK` forbids recurring + debt. Workaround: a recurring expense, or manual repayments. | Relax the `CHECK` when a tester asks. |
| Multi-currency pool | PKR-only at launch (`decisions.md`). | With multi-currency. |
| Shared/family money | Out of scope (PRD §4.2). | v3. |
| Investments, net worth | Out of scope (PRD §4.2). Off-budget accounts can hold them as plain balances. | — |

---

## 3. The v2 schema

DDL here is a sketch: comments stand in for unchanged columns. Only new or changed tables are listed in full. `categories`, `persons` and `debts` are unchanged
except where noted.

### 3.1 accounts — real money only

```sql
CREATE TABLE accounts (
  id                    BLOB    AS AccountId      NOT NULL PRIMARY KEY,
  name                  TEXT                      NOT NULL,
  subtype               TEXT    AS AccountSubtype NOT NULL,  -- BANK | CASH | WALLET | CARD | SAVINGS | OTHER
  in_budget             INTEGER                   NOT NULL DEFAULT 1,
  currency              TEXT                      NOT NULL DEFAULT 'PKR',
  opening_balance_minor INTEGER                   NOT NULL DEFAULT 0,
  opening_balance_at    INTEGER AS Instant        NOT NULL,  -- balance counts rows at or after this
  color, icon, display_order, created_at, updated_at, archived_at  -- as today
  CHECK (in_budget IN (0, 1))
);
```

Removed: `type`, `parent_account_id`, and both parent triggers. `CARD` balances are expected to go
negative.

**Balance** = `opening_balance_minor` + Σ in − Σ out, over rows with
`recorded_at >= opening_balance_at`.

### 3.2 account_sources — which messages belong to which account

```sql
CREATE TABLE account_sources (
  id          BLOB AS AccountSourceId NOT NULL PRIMARY KEY,
  account_id  BLOB AS AccountId       NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  channel     TEXT AS CaptureChannel  NOT NULL,  -- SMS | NOTIFICATION
  sender      TEXT                    NOT NULL,  -- SMS sender id, or app package
  mask        TEXT,                              -- last 4 digits, when the message carries them
  UNIQUE (channel, sender, mask)
);
```

### 3.3 envelopes

```sql
CREATE TABLE envelopes (
  id                  BLOB    AS EnvelopeId NOT NULL PRIMARY KEY,
  name                TEXT                  NOT NULL,
  currency            TEXT                  NOT NULL DEFAULT 'PKR',
  monthly_target_minor INTEGER,                          -- optional; for progress ("8,200 of 20,000")
  started_at          INTEGER AS Instant    NOT NULL,    -- spending before this isn't charged here
  color, icon, display_order, created_at, updated_at, archived_at
);
```

`categories` gains `default_envelope_id BLOB REFERENCES envelopes(id) ON DELETE SET NULL`.
Expense-scope only (trigger).

### 3.4 assignments — giving money a job

Not money: no real balance changes. Kept out of `transactions` so "money is one table" stays true.

```sql
CREATE TABLE assignments (
  id               BLOB    AS AssignmentId        NOT NULL PRIMARY KEY,
  from_envelope_id BLOB    AS EnvelopeId                   REFERENCES envelopes(id) ON DELETE RESTRICT,  -- NULL = Unassigned
  to_envelope_id   BLOB    AS EnvelopeId                   REFERENCES envelopes(id) ON DELETE RESTRICT,  -- NULL = Unassigned
  amount_minor     INTEGER                         NOT NULL,
  recorded_at      INTEGER AS Instant              NOT NULL,
  recurring_id     BLOB    AS RecurringScheduleId          REFERENCES recurring_schedules(id) ON DELETE SET NULL,
  note             TEXT,
  created_at, updated_at,
  CHECK (amount_minor > 0),
  CHECK (from_envelope_id IS NOT NULL OR to_envelope_id IS NOT NULL),
  CHECK (from_envelope_id IS NULL OR to_envelope_id IS NULL OR from_envelope_id != to_envelope_id)
);
```

Covers fund (Unassigned → Food), move (Fun → Food), release (Food → Unassigned, including on
archive), and covering an overspend.

### 3.5 transactions

```sql
CREATE TABLE transactions (
  id              BLOB    AS TransactionId   NOT NULL PRIMARY KEY,
  group_id        BLOB    AS GroupId         NOT NULL,   -- = id for a single row
  kind            TEXT    AS TransactionKind NOT NULL,
  from_account_id BLOB    AS AccountId        REFERENCES accounts(id) ON DELETE RESTRICT,
  to_account_id   BLOB    AS AccountId        REFERENCES accounts(id) ON DELETE RESTRICT,
  amount_minor    INTEGER                    NOT NULL,
  category_id     BLOB    AS CategoryId       REFERENCES categories(id) ON DELETE SET NULL,
  envelope_id     BLOB    AS EnvelopeId       REFERENCES envelopes(id)  ON DELETE RESTRICT,
  payee           TEXT,                                   -- display name: "Imtiaz"
  note            TEXT,
  recorded_at     INTEGER AS Instant         NOT NULL,
  source          TEXT    AS TxSource        NOT NULL DEFAULT 'MANUAL',  -- MANUAL | CAPTURE | RECURRING | IMPORT | SYSTEM
  filed_by        TEXT    AS FiledBy,                     -- NULL = the user confirmed it; else MATCH | RULE:<id>
  recurring_id, debt_id, created_at, updated_at            -- as today
);
CREATE INDEX tx_group    ON transactions(group_id);
CREATE INDEX tx_envelope ON transactions(envelope_id, recorded_at DESC) WHERE envelope_id IS NOT NULL;
```

**Kinds** — `ALLOCATION` and `REALLOCATION` leave (they're assignments now); `REFUND` and
`ADJUSTMENT` arrive.

| kind | from | to | category | envelope |
|---|---|---|---|---|
| `INCOME` | — | real | income | — |
| `EXPENSE` | real | — | expense, required | optional |
| `REFUND` | — | real | expense, required | optional (credits it back) |
| `TRANSFER` | real | real | — | only when `from` is in-budget and `to` is off-budget (E8) |
| `ADJUSTMENT` | exactly one side | | — | — |
| `DEBT_*` | as today | | — | — |

Triggers kept: currency match, category scope (now: `REFUND` takes expense scope), no writes to
archived accounts. New: envelope currency matches the account; envelope-on-transfer rule.

### 3.6 captures — raw signals, drafts included

One table for everything the app heard, whatever happened to it. A draft is a capture with
`status = DRAFT`.

```sql
CREATE TABLE captures (
  id                BLOB    AS CaptureId      NOT NULL PRIMARY KEY,
  group_id          BLOB    AS GroupId        NOT NULL,   -- the ledger group it became / will become
  channel           TEXT    AS CaptureChannel NOT NULL,   -- SMS | NOTIFICATION | RECEIPT | SHARE | IMPORT | COUNT
  sender            TEXT,
  occurred_at       INTEGER AS Instant        NOT NULL,
  raw_text          TEXT,                               -- purged after 90 days (E21)
  content_hash      BLOB                      NOT NULL,
  external_ref      TEXT,                               -- bank reference / transaction id
  account_id        BLOB    AS AccountId       REFERENCES accounts(id) ON DELETE SET NULL,
  reported_balance_minor INTEGER,                       -- "Avl Bal"; also written to balance_checkpoints
  -- the proposal: what the parser thinks this is
  proposed_kind     TEXT    AS TransactionKind,
  proposed_amount_minor INTEGER,
  proposed_payee    TEXT,
  proposed_category_id BLOB AS CategoryId REFERENCES categories(id) ON DELETE SET NULL,
  confidence        INTEGER,                            -- 0–100
  status            TEXT    AS CaptureStatus  NOT NULL, -- DRAFT | FILED | DISMISSED | DUPLICATE | IGNORED
  created_at, updated_at
);
CREATE UNIQUE INDEX captures_hash ON captures(channel, content_hash);
CREATE INDEX captures_ref   ON captures(external_ref) WHERE external_ref IS NOT NULL;
CREATE INDEX captures_draft ON captures(status, occurred_at DESC) WHERE status = 'DRAFT';
```

**Duplicate rule** (A3, A4): the same reference → duplicate. Otherwise, the same amount and account
within a short window *from a different channel* → duplicate, unless the reported balances differ.
The same channel never merges unless the text is identical.

### 3.7 balance_checkpoints

```sql
CREATE TABLE balance_checkpoints (
  id               BLOB    AS CheckpointId NOT NULL PRIMARY KEY,
  account_id       BLOB    AS AccountId    NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
  observed_at      INTEGER AS Instant      NOT NULL,
  balance_minor    INTEGER                 NOT NULL,
  source           TEXT    AS CheckpointSource NOT NULL,   -- CAPTURE | COUNT
  capture_id       BLOB    AS CaptureId     REFERENCES captures(id) ON DELETE SET NULL,
  resolved_at      INTEGER AS Instant                       -- user accepted or fixed the difference
);
CREATE INDEX checkpoints_account ON balance_checkpoints(account_id, observed_at DESC);
```

Observations only: a checkpoint never changes a balance. Differences are fixed with explicit rows
(a found transaction, an expense, or an `ADJUSTMENT`), so history always explains the number.

### 3.8 The rest

| Table | Columns that matter | Ticket |
|---|---|---|
| `capture_rules` | match (sender, payee pattern, amount band) → category, envelope; `confirmations`, `auto_file`, `last_corrected_at` | FLO-81, FLO-104 |
| `attachments` | `group_id`, file path, mime, size | FLO-88 |
| `favourites` | the fields of an entry (amount optional), `display_order` | FLO-91 |
| `recurring_schedules` | + explicit `kind` (`INCOME` / `EXPENSE` / `ASSIGN`), + `envelope_id`, + `amount_is_estimate`. `ASSIGN` schedules write assignments. | FLO-62, FLO-103 |
| `schema_meta` | + `closed_through` | FLO-108 |

---

## 4. The numbers, defined

### 4.1 Account balance

```
balance(a) = a.opening_balance_minor
           + Σ amount  where to_account_id   = a AND recorded_at >= a.opening_balance_at
           − Σ amount  where from_account_id = a AND recorded_at >= a.opening_balance_at
```

### 4.2 Envelope balance

```
envelope(e) = Σ assignments to e − Σ assignments from e
            − Σ EXPENSE.amount   where envelope_id = e AND recorded_at >= e.started_at
            + Σ REFUND.amount    where envelope_id = e AND recorded_at >= e.started_at
            − Σ TRANSFER.amount  where envelope_id = e AND recorded_at >= e.started_at
```

Unspent money rolls over (the balance just continues). Monthly views ("spent this month") are a
date filter over the same rows.

### 4.3 Pool, Unassigned, safe to spend

```
pool        = Σ balance(a)  for active accounts with in_budget = 1 and the base currency
unassigned  = pool − Σ envelope(e)  for active envelopes   (signed; may be negative)
safe_to_spend = unassigned − Σ |envelope(e)| for envelopes below zero − unpaid bills due this month
```

**Check (the worked example):** pool 150,000; assign Food 20,000 → unassigned 130,000. Card spend
600 on Food → pool 149,400, Food 19,400, unassigned 130,000 (unchanged, correct: budgeted money was
spent). Unbudgeted spend 100 → unassigned 129,900. Assignments conserve Unassigned + envelopes;
only real money in or out of the pool changes their sum.

### 4.4 Balance check

For an account and its latest unresolved checkpoint:

```
expected = balance(a) as of observed_at  +  pending DRAFT captures for a before observed_at
difference = checkpoint.balance_minor − expected
```

Flag only when the difference is non-zero **and** either the next checkpoint shows the same
difference, or 24 hours have passed. This absorbs card holds (A14) and timing between a manual
entry and its SMS.

---

## 5. What this touches in the app

- **Removed concepts:** budget-as-account, `parent_account_id`, `ALLOCATION` / `REALLOCATION`
  kinds, the "same parent" trigger.
- **Rewritten queries:** account balances (opening date), budget status / progress (FLO-68),
  budget alerts (FLO-73), Home hero ("Allocated" → "Unassigned" and safe to spend), Reports
  (refunds net against spending; adjustments shown as "Unaccounted").
- **Forms:** Add transaction loses the budget-as-account choice and gains an envelope chip
  defaulted from the category. Add budget becomes Add envelope (name, target, which categories,
  optional monthly funding). Add account gains subtype, "include in budget", and a dated opening
  balance.
- **devtools seed scenarios** rewritten for the new tables.
- **Migration:** none. Pre-launch policy is a fresh install. After the first Play upload every
  change here needs a real `.sqm` migration, so this lands before it.

---

## 6. Decisions recorded

1. Envelopes are labels on the pool, not places money sits. (FLO-78)
2. The envelope is **stamped on the row** at write time; the category supplies the default.
3. Unspent envelope money rolls over.
4. Overspending is allowed and stays visible on the envelope until covered; it counts against
   safe-to-spend immediately.
5. Raw signals live in `captures`, not in the ledger. A draft is a capture.
6. Every ledger row belongs to a group; multi-row operations share one.
7. Checkpoints observe, they never set. Differences are fixed with explicit rows.
8. Opening balances are dated; earlier rows are history.
9. Raw message text is purged after 90 days.

---

## 7. Where the build differs from this design

Found while implementing; none changes a decision above.

- **Cash counts aren't captures.** `captures.channel` has no `COUNT`; a count is a
  `balance_checkpoints` row with `source = COUNT`, which is all it ever needed to be.
- **Adjustments don't count toward net change.** Like transfers they're excluded from
  `netChangeInRange` and the ledger's month net: they correct a balance, they aren't money
  coming or going. They still move the account's balance.
- **Funding schedules still wait to be paid.** An `ASSIGN` schedule shows as pending like
  before and fires an assignment when paid. Whether they belong in the Recurring tab at all is
  FLO-62.
- **Add budget asks which categories it covers**, instead of which account funds it. Choosing a
  category another budget covers moves it.
- **A recurring expense's budget comes from its category**; the form has no budget picker yet.
- **Budget detail reuses Account detail's screen.** The strip shows money assigned in this month
  against money spent; the funding history itself isn't listed yet (FLO-35).
- **Add account asks the type, "count toward my budget", and the balance's date** (FLO-109).
  Savings default out of the budget. Home's available balance counts only in-budget accounts;
  the account list and Accounts' total holdings count all of them. There's no Unassigned
  figure yet (FLO-95).
- **Seeds anchor openings to their history.** `:devtools` creates accounts and budgets "now"
  then writes months of rows behind them; two debug-only queries pull each opening and start
  back to the earliest seeded row so that history counts.
