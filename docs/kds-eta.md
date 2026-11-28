# Load-based ETA and basic KDS

Added a Room-backed kitchen display projection grouped by kitchen station and order. The KDS derives item states from immutable `KOT_STATUS_CHANGED` events; active order lines default to `PENDING`. `PREPARING` and `READY` are appended as events, while cancellation uses the existing `KitchenPosRepository.cancelItem` path (`ITEM_CANCELLED`, priority 100) and permanently overrides other KDS states.

Station load shows pending/preparing quantities and the number of orders with pending work. ETA is the simple workload-minutes divided by active staff formula. The calculator accepts per-menu-item `prepMinutes` overrides; because the current menu schema has no per-item prep-time column, the UI-backed repository currently falls back to each station's configured `averagePrepSeconds`. Persisting per-item prep minutes needs an explicit Room schema migration and menu event-contract extension, and is intentionally not smuggled into an existing column.

No mesh, cloud, ML, voice, delivery platform, or inventory functionality was added. Build/device verification is not claimed here.
