# cc-khata-pc

The Windows PC till for cc khata. Kotlin + Compose Multiplatform (desktop JVM).

The billing logic, the money rules and the schema are cc-khata's. What changes is the
toolchain, the packaging and the platform APIs.

- **Port**: Kotlin + Compose Multiplatform, desktop JVM 21
- **Domain**: `domain/` - money, GST, invoice numbering. No UI, no database, no Android.
- **Data**: `data/` - SQLite over JDBC, replacing `android.database.sqlite`. Raw SQL unchanged.
- **App**: `app/` - the Compose window, packaged to `.exe` and `.msi` by `jpackage`
- **Money rules**: `money_test.py`, plus `domain/src/test` - both must agree before an exe ships

## How builds are named

```
cc-khata-pc-v<version>-<stage>-release.exe
cc-khata-pc-v<version>-<stage>-release.msi     e.g. cc-khata-pc-v1.0.0-PP1.1-release.exe
```

`PP` is Port Phase, kept separate from PenKhata's Phase 1-4 so "P2" always means PenKhata's
memory phase and "PP-1" always means a port step.

## Port plan

| Phase | Stage | What it does | Status |
|---|---|---|---|
| PP-1 Foundation | PP-1.0 | Project skeleton, domain ported, SQLite over JDBC, Compose shell, `.exe` pipeline | done - `1.0.0-PP1.0` |
| | PP-1.1 | Domain parity: finance, schemes, ageing, price list, GSTR-1, merge, cash limit, credit note | **current** - `1.0.0-PP1.1` |
| PP-2 The bill | PP-2.1 | Money to integer paise (the irreversible one) | pending |
| | PP-2.2 | Billing form and the printed bill | pending |
| | PP-2.3 | Thermal printer, ESC/POS | pending |
| | PP-2.4 | Backup and restore of `.pkh` files | pending |
| PP-3 The shop | PP-3.1 | GRN, purchases, stock, serials | pending |
| | PP-3.2 | Schemes, claims, margin screen parity | pending |
| | PP-3.3 | Trade-ins, CRM, stock audit | pending |
| PP-4 The hub | PP-4.1 | Embedded Ktor server, pairing, connect/disconnect | pending |
| | PP-4.2 | Android client sync | pending |
| PP-5 The platform | PP-5.1 | Users, roles, per-user login replacing the device PIN | pending |
| | PP-5.2 | Firewall rule at install, connection doctor | pending |
| | PP-5.3 | Code signing, signed auto-update | pending |

## Building

Windows, JDK 21:

```
gradle :domain:test
gradle :app:packageExe
```

No wrapper is committed yet: run `gradle wrapper` once on Windows to add one.

CI does this on every push and uploads `cc-khata-pc-v1.0.0-PP1.1-release.exe`.

## Parked - do not delete

These were planned and deliberately postponed, not dropped.

| Stage | What it is | Why parked |
|---|---|---|
| **PP-4.5** | Persist the hub certificate to disk and reuse it, so the fingerprint is stable | Small, in-repo, worth doing before any phone pins a certificate |
| **PP-4.6** | The Android client that pairs with the hub | Lives in the cc-khata repo, needs the Android toolchain |

PP-5.x was completed first because roles block a real shop going live; these two do not.
