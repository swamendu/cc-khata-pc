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

## Remaining - the PP-8 gap list (parked, do not delete)

Everything below exists in the **cc-khata Android app** and does **not** yet exist here.
Ordered by how much damage its absence does in a real shop, not by how easy it is.

Status: PP-8.1 (stock adjustment) and PP-8.2 (effective-dated prices) are **done**.

| Stage | What is missing | Android source |
|---|---|---|
| **PP-8.3** | HSN tax rates **with effective dates** (`hsn_tax_rates`) | `loadHsnRates`, the rate-change flow in the GST tab |
| **PP-8.4** | Purchases **without a GRN** (`purchases`, `purchase_lines`) | `PurchaseScreen` |
| **PP-8.5** | Warranty replacement claims (`warranty_claims`) | Schemes tab, warranty section |
| **PP-8.6** | Finance settlements as a record (`settlements`) | `FinanceScreen` |
| **PP-8.7** | Per-day per-brand sales aggregate (`sales_day`), distributor to brand mapping (`dist_brands`) | reporting and master screens |
| **PP-8.8** | **Import register** - load another system's sales register (XLSX) with a **preview before anything is written** | `ImportScreen` |
| **PP-8.9** | **Quotations** - raise and print a QUOTATION as well as a tax invoice | `createPdf(isQuote = true)` |
| **PP-8.10** | On the bill: **Buyer PAN above Rs 2 lakh + Form 97 declaration**, the **finance strip** (lender, months, EMI, loan id), and the **trade-in margin line** (`marginCost`) | billing screen and `createPdf` |
| **PP-8.11** | **Customer segments** (due, top, repeat, dormant, finance, GSTIN, lost) and the **MONEY / COUNTS** toggle on the matrix | `CrmScreen` |
| **PP-8.12** | **Automatic daily backup**, **restore from a zip**, **merge from another phone** (`mergeJson`) | `SettingsScreen`, backup tab |
| **PP-8.13** | **XLSX workbook export** (bills, lines, ledger, stock, expenses, settings) and the **installation register** | `exportWorkbook`, `buildRegisterXlsx` |
| **PP-8.14** | Settings UI for the **discount convention** (the column exists, nothing sets it), **text size**, **share to WhatsApp**, and `price_drops` (distributor price-drop claims) | `SettingsScreen`, `PriceListScreen` |

### Still open, and more important than any stage above

**The GST convention is unresolved.** The real invoice `MOBMAN/26-27/02435` implies rates are
**GST-exclusive** (48,498 - 7,398 = 41,100 taxable, +18% = 48,498 grand). The Android app's own
`computeBill` says in its comment that rates are **tax-inclusive**, and this repo follows that,
which produces taxable 34,830.51 and grand 41,100 for the same bill.

One of the two is wrong, and it changes every total, every GST return and every margin figure.
Decide this before billing a real shop.

### Also unproven

- **Nothing has been printed on real paper** - not the 80 mm thermal slip, not A4, not A5.
- **No screen has been typed into by a human.** Every screen is tested and rendered, none is used.
