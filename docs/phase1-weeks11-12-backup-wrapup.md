# Weeks 11–12: local backup, restore, and Phase 1 wrap-up

- Daily periodic backups are scheduled with WorkManager (best-effort daily cadence; Android may defer execution for battery/doze constraints).
- A manual backup/restore Compose screen lists local app-private snapshots and requires confirmation before restore.
- Backups are encrypted with an AES-GCM key held in Android Keystore, include a format/version manifest and SHA-256 database digest, and are validated using SQLite `integrity_check` before restore.
- Snapshot creation checkpoints WAL and closes Room before copying the database file. Restore validates the archive and database first, closes Room, replaces the file, and reopens Room. Full database replacement preserves the event log, its append-only triggers, event sequence rows, cancellation events/priorities, active table leases, bills/payments, and KDS event state together.
- Backups are device-local: Android Keystore encryption keys are not exported with the file. A backup copied to a different device cannot be restored unless a future secure key migration/export design is implemented. Keep the device and app data safe; this is not an off-device disaster-recovery backup.
- Restore is destructive for current local state. Create/export a current backup before restoring an older snapshot. Run backup/restore tests on supported Android versions and verify a two-device sync + restore scenario before production release.

## Phase 1 scope wrap-up

Included across this branch: Room local data model, event-backed order/KOT workflows, 4-language station KOT preview, ESC/POS transports and dispatch status, GST/payment/basic reports, bounded two-device local event exchange, load ETA/KDS, and local encrypted backup/restore.

Explicitly not included: 3+ device mesh, cloud sync, advanced inventory, ML, voice ordering, and delivery-platform integration. Build/compile and hardware validation still require a configured Android SDK/Gradle wrapper environment; no build success is asserted by this documentation.
