# Phase 9.1 — ZIP v2 quantity validation candidate

Independent of PR #52, based on merged #51. Pure pre-restore validation and tests only. Existing ZIP v1 remains unchanged. No production export/restore wiring, migration activation or new health access.

The manual-only quantity payload represents effective-dated goals, stable day IDs and frozen zones/targets, ordered entries and owned completion Action references. It excludes operation receipts, provider IDs and imported health metadata. Validate identity uniqueness, foreign keys, exact historical goal, supported unit/scale, ledger ordering and overflow, completion ownership and date membership before any restore writes. Reject suppressed days and non-manual provenance until the separate privacy/reconciliation design is agreed. Reject unowned Actions for configured quantitative habits because initial release creates new quantitative habits only; historical binary-to-quantity conversion remains deferred. Preserve unrelated binary actions.

Remaining gates: bounded/versioned ZIP parsing and deterministic serialization, strict required entry validation, v1 import compatibility, consistent snapshot and atomic replacement, corrupt archive/roundtrip tests, UI disclosure, legacy writer audit, v8/v9 schema validation. Notes and imported health quantities will need explicit format and privacy decisions before exposure.
