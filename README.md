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

## PP-8 - complete

All fourteen stages are built, tested and shipped. Each one was ported from the **Android source**,
not from screenshots; where a rule came from `createPdf`, `computeBill`, `saveWarrantyClaim`,
`billGateProblems` or `buildImportPlan` it passed its tests the first time.

| Stage | What was built | Android source |
|---|---|---|
| **PP-8.1** | Stock adjustment with a mandatory reason (`stock_adjust`) | `adjustStock` |
| **PP-8.2** | Effective-dated selling prices (`sku_price_history`) | `recordPrice` / `priceOn` |
| **PP-8.3** | HSN rates with effective dates; `rateOn` returns null rather than a silent 18 | `hsnRateOn` |
| **PP-8.4** | Purchases without a challan (`purchases`, `purchase_lines`) - stock goes on the shelf | `savePurchase` |
| **PP-8.5** | Warranty replacements (`warranty_claims`) - stock moves, no bill, no tax | `saveWarrantyClaim` |
| **PP-8.6** | Settlements against a UTR (`settlements`); a batch credit must add up | settle dialog |
| **PP-8.7** | Sales per day per brand (`sales_day`), distributor to brand (`dist_brands`) | `loadSalesDay` |
| **PP-8.8** | Import a sales register with a preview before anything is written | `buildImportPlan` |
| **PP-8.9** | Quotations - numbered and printed, never counted, goods stay on the shelf | `createPdf(isQuote = true)` |
| **PP-8.10** | Rule 46(e) and Rule 159 gates, PAN and Form 97, the trade-in margin line, the finance strip | `billGateProblems`, `computeBill` |
| **PP-8.11** | The nine customer segments and the MONEY / COUNTS matrix on financial-year spend | `CrmScreen` |
| **PP-8.12** | The twenty-hour automatic copy, seven kept, and merge from another PC | `autoBackupIfDue`, `mergeJson` |
| **PP-8.13** | The Installation Register as a real XLSX, written by hand | `buildRegisterXlsx` |
| **PP-8.14** | Price drops claimed on held stock, and sharing a bill on WhatsApp | `price_drops`, share button |

### Defects the tests found along the way

These were not new features. They were wrong, and the work above exposed them:

- **`Purchase.receive` lost the quantity of non-serialised lines.** Every stock value and margin
  figure was wrong for accessories. Fixed in PP-8.1 with a `units.qty` column.
- **The stock guard counted rows, not quantities.** Ten screen guards on one row looked like one,
  so selling two was refused. Fixed in PP-8.7.
- **`Stock.entries` ignored `qty`**, so the bill form could not see counted stock either.
- **The `.pkh` backup was missing every bill column added since PP-7** - the address lines, the
  pincode, the bill discount, the PAN and Form 97. A backup taken today would have lost them.
- **`users` had no phone column**, which the Installation Register needs for the salesman's mobile.
- **A warranty unit stayed on the shelf** and in the stock value, because the in-hand filter
  excluded only `SOLD` and `ADJUSTED`.
- **The demo's own six-lakh bill was illegal** - no buyer address, no PAN. The new gates refused it,
  which is how it was found.

### What PP-8 does not do

Honest gaps, kept so they are not mistaken for finished work:

- **The automatic copy never runs by itself.** `AutoBackup.runIfDue` is built and tested, but
  nothing calls it at startup, so a shop still presses the button.
- **The Installation Register has no export button.** The bytes are produced and tested; no screen
  writes the file.
- **The customer segment chips are not rendered.** The nine segments and their counts exist in the
  data layer; the screen shows the search box, the letters and the matrix.
- **Import reads CSV or TSV, not `.xlsx`.** Every spreadsheet saves to CSV in one step, but it is
  not the same file the Android app reads.
- **No batch settling in the UI**, no DOA or cancelled loan status.
- **Merge brings in customers, units and bills only** - not schemes, finance, settlements or
  warranty claims.
- **WhatsApp opens a browser tab**, not a desktop app.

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
