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

### The GST convention - settled

**Prices are GST-inclusive.** The shop types the price the customer pays; the app works backwards
to the taxable value and shows the break-up as CGST and SGST, or IGST when the buyer is in another
State. A retail counter sells at a price, not at a base price plus tax.

My earlier reading of `MOBMAN/26-27/02435` as proof of exclusive pricing was wrong. The invoice is
consistent with both, because the numbers happen to be exact:

    48498 / 1.18 = 41100.00      and      41100 * 1.18 = 48498

Both readings give the same answer on that bill. The convention is inclusive, as the shopkeeper
says it is, and `computeBillPaise` has always worked that way.

One fork is still open and belongs to the shop: **B2B sales are usually quoted exclusive.** The app
has one mode. If the shop ever quotes a registered buyer in base prices, a per-bill exclusive mode
would be needed - it has not been built.

## Parked - the P1 to P4 list (do not delete)

Everything below is **known, wanted, and deliberately postponed**. None of it is dropped. Each item
was found by reading the Android source, not by guessing, and each is listed with what it costs a
real shop while it is missing.

### P1 - a shop cannot run without these

| What | Why it blocks |
|---|---|
| **More than one outlet** | Nine places read `FROM branches ORDER BY code` and take the first, and the Settings screen edits only that branch. A shop with a second counter cannot use this build |
| **Payment QR on the invoice** | The UPI id prints as text; a customer cannot scan it |
| **Settling a scheme claim** | Claims can be recorded but never closed - there is no `UPDATE scheme_claims`, so the list only grows |

### P2 - costs time every week

| What | Note |
|---|---|
| **Reading `.xlsx`** | Import takes CSV or TSV only; the Android app reads the spreadsheet itself |
| **Quotation to bill** | Quotations are stored and cannot become a sale |
| **Sharing the bill PDF** | Only a WhatsApp text link is sent, not the invoice |
| **Barcode scanning** | Nothing built; a USB scanner typing into a field would work |
| **Distributor coverage screen** | `dist_brands` exists with no UI |

### P3 - safety and repair

| What | Why |
|---|---|
| **The automatic copy never runs by itself** | `AutoBackup.runIfDue` is built and tested; nothing calls it at startup |
| **Repair tools** | The 19 checks diagnose; nothing rebuilds customers, aggregates or claims |
| **Crash log** | A crash on a counter leaves no trace |
| **Restore progress** | A large restore looks frozen |
| **Off-device backup reminder** | A copy on the same disk is not a backup |
| **Stored PDF archive** | Reprints are regenerated, so they can differ from the original |

### P4 - reporting depth

| What |
|---|
| A returns screen on Purchases, and the debit note against the payable |
| Full multi-sheet workbook export |
| "Month filed" state and a financial-year switcher |
| Credit notes in the margin report |
| The nine customer segment chips drawn on the Customers screen |

## PP-9 - complete

The correctness pass. Every formula the Android app changed after the version this port first read
is now here. The local Android clone had been pinned at `90abbfa`, which is why the drift existed;
it was refreshed to `1d661e4` (PP-15) and all four formulas re-read before anything was changed.

| Stage | What changed |
|---|---|
| **PP-9.1** | Inter-state compares the buyer's State with the seller's, not with the constant 21; the B2C large limit is 2.5 lakh before the August-2024 return and 1 lakh after |
| **PP-9.2** | The margin report reads each line before GST; sales days are compared as numbers, not as `dd/MM/yyyy` text |
| **PP-9.3** | The distributor's GST is a credit, so cost and margin are measured before it, and the month says what is owed to the government |
| **PP-9.4** | Credit notes that reverse the bill's exact tax, in the month they are issued, in sixteen characters |
| **PP-9.5** | Expenses shared across brands by what each sold - a fair share, not a cost |
| **PP-9.6** | Returns to the distributor; the unit leaves the shelf |
| **PP-9.7** | Credit notes netted in the month summary and carried through the GSTR-1 CSV |

### Defects the correctness pass found

- **A shop outside Odisha billed every sale as IGST**, even to a buyer in its own State.
- **The B2C large threshold was two years out of date**, so every GSTR-1 from August 2024
  misclassified invoices between 1 and 2.5 lakh.
- **The margin report counted the government's GST as the shop's profit.**
- **A date range in the sales-per-day table pulled in the wrong months**, because `31/12/2026`
  sorts after `01/01/2027` as text.
- **Cost included the distributor's GST**, understating profit on every phone bought through one.
- **A returned unit would have stayed on the shelf**, the same defect the warranty unit had.

### Also unproven

- **Nothing has been printed on real paper** - not the 80 mm thermal slip, not A4, not A5.
- **No screen has been typed into by a human.** Every screen is tested and rendered, none is used.
