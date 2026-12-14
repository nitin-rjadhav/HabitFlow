# Phase 9 — manual progress transaction foundation

Baseline: main `e6118def8d41d7e28bc19fd3933751e5a26a2cde` after approved PR #49 (pure quantity calculation). PR #48 architecture merged first.

Terminology: the chat roadmap calls persistence/manual progress Phase 9.2; the merged architecture places that work in the remaining 9.1 delivery increment, before optional notes (architecture 9.2). This branch addresses the prerequisite transaction foundation, not the notes UI.

## Delivered in this increment
- Immutable habit/day/zone/goal identity, local-midnight boundaries using ZoneId.
- Pure manual mutation planner for increment, complete remaining and negative correction, using the merged QuantityProgress validation.
- Request-token replay and conflicting-payload validation; zero-delta receipts must be stored separately from quantity entries.
- Explicit create/remove-owned-projection transition only on threshold crossing. This does not delete an Action or access Room.
- Unit tests for crossing/overachievement, correction, replay, archived habits, mismatched goal snapshots and DST.

## Required before persisted progress is exposed
- [ ] Review concrete Room schema, effective-dated goal history and historical day policy; decide token receipt lifetime and correction reference rules.
- [ ] Add atomic transaction: query active habit, frozen goal, operation receipt and exact current total, persist nonzero delta, update owned Action and receipt. Check FK/uniqueness, concurrent requests, rollback and cancellation. Never treat planner replay as proof of durable idempotency.
- [ ] Add migration v8->v9, exported schema and legacy migration tests.
- [ ] Ship versioned v2 backup/restore with progress, config and frozen days alongside persisted progress; validate atomicity and legacy ZIP support. Decide privacy and health-derived-data retention before any import/export of sensitive metadata.
- [ ] Audit legacy Action and statistics/widget callers so quantitative habits cannot bypass ledger.
- [ ] UI and gesture disambiguation, notes, history and sync remain separate increments.

No schema changes, storage writes, app behavior changes, Health Connect permissions, telemetry or paid services in this increment. CI and separate explicit merge approval required. Physical-device release acceptance remains pending.
