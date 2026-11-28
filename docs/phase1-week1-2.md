# Phase 1 — weeks 1–2: local-first foundation

This work is the first slice of the 8–12 week Kitchen-First POS plan. It uses the repository's existing `com.skyplus.billdesk` application identity; the sample `com.skyplus.pos` package is intentionally adapted rather than changing the permanent application ID.

## Week 1: schema and invariants

- Add Room with SQLite WAL and schema export; keep local Room as the source of truth.
- Model stations, categories, menu items, stored KOT translations, orders, order lines, station-specific KOT tickets/lines, table leases, device sequence counters, and an append-only event log.
- Use stable UUID strings for cross-device entity/event IDs, integer paise for money, and tax basis points rather than floating-point percentages.
- Allocate each event's sequence within a database transaction. Event log rows are protected by SQLite triggers against update/delete; cancellations are higher-priority events and must never be represented by deleting an order line.
- Define a 10-second table-lease projection. Lease arbitration across devices requires the later local-network transport and deterministic expiry/conflict handling; a local SQLite row by itself is not a distributed lock.

## Week 2: order and KOT vertical slice

- Add repository/use-case transactions that append `OrderOpened`, `ItemAdded`, `KotDispatched`, and `ItemCancelled` events while updating the Room read projections atomically.
- Group active order lines by their snapshotted kitchen station and create one KOT ticket per station. Resolve translation by language tag (`ta`, `hi`, `en`, `ne`); on a missing/failed translation, print the item-name snapshot unchanged.
- Add tests for per-device sequence monotonicity, cancellation precedence, station grouping, and translation fallback.
- Add the first local-network event exchange between two devices only after the event contract and lease arbitration tests are in place.

## Deliberate Phase 1 exclusions

Voice-first order taking, ML ETA prediction, 3+ device mesh, delivery-platform integrations, and complex inventory are out of scope. Billing/printing, ETA, reports, and backups follow after this data model and order/KOT slice.

## Current implementation boundary

The first commit contains the Room schema, DAO primitives, and database setup only. It does not claim that multi-device Wi-Fi sync, lease arbitration, order workflows, or printing are implemented yet. Do not use destructive migrations after real sales data exists; schema changes require versioned Room migrations and migration tests.
