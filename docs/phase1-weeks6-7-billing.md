# Weeks 6–7: billing, GST, payments, and basic reports

- Added Room v2 billing projections (frozen bill headers/lines and payment rows) through a non-destructive 1→2 migration. Append-only event log remains unchanged and receives `BILL_CREATED` and `PAYMENT_RECORDED` events.
- Billing computes tax from integer paise and menu tax basis points, supports discount allocation and quantity-aware split bills, and records CASH/UPI/CARD payments.
- Added an ESC/POS tax-bill encoder and a dispatch adapter over the existing chunked transports. Its success status means bytes were sent to the printer, not that paper output was physically confirmed. This adapter reports failures; retry queue persistence for bill jobs is not yet implemented.
- Added EOD, item-sales and event-backed cancellation report queries plus a Compose billing/report screen and ViewModel.
- No Wi-Fi sync, inventory automation, ML, voice, delivery integrations, or printer-specific discovery were added.

Build/compile verification is not claimed in this environment. Validate with the repository's Gradle wrapper/Android SDK before release.
