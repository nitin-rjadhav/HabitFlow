# Phase 9.1 — candidate quantity schema

Stacked on PR #50; do not merge before #50. Candidate entities and additive migration SQL only. AppDatabase stays at v8; no migration registration, DAO writes or UI exposure.

Proposed decisions for review:
- Effective-dated goal history, ISO local dates, immutable day zone and target snapshot. No config row means binary. Goal changes apply next local day; unit conversion deferred.
- Stable entry IDs independent of local operation tokens, so ZIP v2 can retain entries without exporting receipts. Receipts include no-op operations and are retained until day/habit deletion or explicit restore; retries across restore are not guaranteed.
- Correction is a signed daily delta, not an individual-entry reversal yet. Entry-specific reference and policy remain pending.
- Unique habit/day and owned Action indexes; deleting an Action clears the link. Transaction layer must validate Action ownership, prevent unrelated Action deletion, handle suppression and legacy callers, and reject invalid quantities/units/dates and overflow. SQL foreign keys alone do not enforce these semantic invariants.
- Existing tables untouched. Current tracked Room schema exports stop at v6; obtain generated v8 and v9 schema evidence rather than invent identity hashes.

Before activation: register entities and migration together only with generated schema validation, populated migration tests, transactional DAO and durable receipts, legacy caller audit and ZIP v2 atomic roundtrip/restore. No runtime changes or health permissions in this increment.

## Ledger replay prerequisite
A pure checked replay validator now rejects duplicate IDs, zero deltas, negative intermediate balances and overflow. The DAO and ZIP v2 must preserve durable application order, not timestamp order (clock changes and equal timestamps are possible). Candidate schema now includes a unique (day_id, sequence) index. Sequences start at 1 and must be contiguous; replay rejects gaps, duplicates and out-of-order input. Allocate the next sequence inside the same transaction as the entry and receipt; no-op receipts do not consume a sequence. Backup must preserve sequence and validate it before restore. This validator is not yet wired to Room or restore.
