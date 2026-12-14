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

Sixteen phases, in the order they were built. Every stage was ported by reading the **Android
source**, never a screenshot; where a rule came from `createPdf`, `computeBill`, `saveWarrantyClaim`
or `autoBackupIfDue`, the function is named in the commit that ported it.

| Phase | What it covers | Status |
|---|---|---|
| **PP-1** | Foundation: domain ported, SQLite over JDBC, Compose shell, `.exe` pipeline | done |
| **PP-2** | The bill: integer paise, billing form, printing, `.pkh` backup | done |
| **PP-3** | The shop: GRN, stock, serials, schemes, margin | done |
| **PP-4** | The hub: embedded Ktor server, pairing | done except **PP-4.5** and **PP-4.6**, parked |
| **PP-5** | The platform: users and roles, firewall, signing | done |
| **PP-6 to PP-8** | Catalogue, price list, reports, ledger, finance, the 19-check self-test | done |
| **PP-9** | The correctness pass - formulas the Android app changed after this port first read it | done |
| **PP-10** | Multi-outlet, payment QR with a switch, scheme claims settled | done |
| **PP-11** | `.xlsx` import, quotation to bill, PDF sharing, barcode gun, distributor coverage | done |
| **PP-12** | Startup copy, repair tools, crash log, restore progress and safety, off-device reminder, PDF archive | done |
| **PP-13** | Returns against the payable, whole-book workbook, filed months, the period, credit notes in the margin, segment chips | done |
| **PP-14** | Rigorous testing: a week in the shop end to end, 200 random actions, a 27-year and a 5-lakh scale run | done |
| **PP-15** | Performance: every wall that ran out of memory, removed | done |
| **PP-16** | The accountant: Tally export, GSTR-9, double-entry journal, e-invoice seam | done |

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

## The P1 to P4 list - all four complete

This list was kept, worked in order, and finished in PP-10 to PP-13. It is left here as the record
of what was found by reading the Android source, and of the order it was fixed in. Nothing is
dropped; everything below now exists.

| Phase | Where it was delivered |
|---|---|
| **P1** | PP-10: multi-outlet, payment QR with a switch, scheme claims settled |
| **P2** | PP-11: `.xlsx` import, quotation to bill, PDF sharing, barcode gun, distributor coverage |
| **P3** | PP-12: startup copy, repair tools, crash log, restore progress and safety, off-device reminder, PDF archive |
| **P4** | PP-13: returns against the payable, whole-book workbook, filed months, the period, credit notes in the margin, segment chips |

The four sections below are the original list, unchanged.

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

## PP-15 - complete

The performance phase. A scale run on 5,00,000 bills found four things that did not work at all and
one that took six minutes. All five are fixed, and the numbers below are measured, not estimated.

| Operation at 5,00,000 bills | Before | After |
|---|---|---|
| Write a backup | **FAILED - Java heap space** | 21.2 MB in 22 s |
| Look at a backup before restoring | **FAILED - Java heap space** | 8.7 s |
| Restore a backup | **FAILED - Java heap space** | 59 s |
| Build the whole-book workbook | **FAILED - Java heap space** | 81.0 MB in 19 s |
| Rebuild customers from bills | 385 s | 1.2 s |
| GSTR-1 for one month | 94 ms | 84 ms |
| A page 300 deep in the bill list | grew with the page | flat |

| Stage | What changed |
|---|---|
| **PP-15.1** | The customer rebuild is one pass, not three questions per customer |
| **PP-15.2** | The numbering check compares within the outlet and the year, and asks the real question: no two bills share a number |
| **PP-15.3** | The database settings a shop can rely on, and a check that holds them |
| **PP-15.4** | A pen-drive copy made with `VACUUM INTO` - one file, no sidecars, checked before it replaces |
| **PP-15.5** | `Db.each`: a row at a time, typed, cancellable |
| **PP-15.6** | The backup streams JSON into the zip into the cipher into the file |
| **PP-15.7** | The restore reads the book a row at a time, and so does the peek |
| **PP-15.8** | Encrypted backups are chunked (PKH2), so they can be opened again at any size |
| **PP-15.9** | The workbook streams, one sheet per financial year, IMEIs kept as text |
| **PP-15.10** | Keyset pages, a quick check at startup, `PRAGMA optimize` on close |

### Defects the scale run found

- **The backup carried 10 of the 13 unit columns** - the outlet, the MRP and the count were dropped,
  so every restored unit belonged to no outlet and counted stock collapsed to one each.
- **Four more tables lost columns silently** - `branches` alone dropped nine, including the bank
  details and UPI id printed on every invoice.
- **A restore added to the book instead of replacing it.**
- **Encrypted backups could be written but never opened** at scale: AES-GCM carries one tag for the
  whole message, so the reader had to hold all of it.

### Still open after PP-15

- **An encrypted restore still buffers** for files written by the old single-tag format. New files
  are chunked; old ones open as they always did.

## PP-16 - complete

The accountant phase: what a shop needs so its books are accepted, not just its invoices printed.

| Stage | What was built |
|---|---|
| **PP-16.1** | Sales and purchase vouchers in Tally's own XML - a debit written negative, the legs netting to zero, the date in `yyyymmdd` |
| **PP-16.2** | GSTR-9, the annual return, worked out from the same bills the monthly one uses |
| **PP-16.3** | **Purchases carry their GST.** Until this, every challan was stored with `gst = 0` |
| **PP-16.4** | Every bill and challan as a balanced journal entry, and a trial balance that nets to zero |
| **PP-16.5** | The repair that puts the GST back on challans written before PP-16.3 |
| **PP-16.6** | The e-invoice payload in NIC's schema, its four states, and an honest seam to a GSP |
| **PP-16.7** | The trial balance on screen, the repair button, credit and debit notes in the export |
| **PP-16.9** | A **For Tally** card: company name, sales ledger, and three buttons |

### The defect that mattered most

```sql
INSERT INTO grn(no, distributor, brand, date, docType, paperTotal, taxable, gst, total, ...)
VALUES(?,?,?,?, 'INVOICE', ?, ?, 0, ?, ?)
                                  ^
```

**Every purchase was recorded with no GST at all**, since the first challan this app ever wrote. The
consequence: no input tax credit, GSTR-9 section 10 always empty, and a net payable overstated by
the whole credit. A shop paying ₹1,800 of GST on every phone it bought was claiming none of it back.

It was found by chasing a failing test, not by looking for it.

### What PP-16 is honest about

- **The Tally XML has never been imported into TallyPrime.** It is parsed by a real XML parser in the
  tests; that is not the same as Tally accepting it.
- **E-invoicing cannot file.** An IRN is issued by the portal through a GSP; this app builds the
  payload, keeps the answer, and says plainly when no account is set up.
- **The journal is computed, not stored** - derived fresh each time, so it cannot drift, and cannot
  be edited.

## PP-18 - complete

The looking-better phase. Not a redesign: the same 27 screens, the same words, the same arithmetic,
made legible and calm. Every change was measured before it was made and re-measured after.

| Stage | What it changed |
|---|---|
| **PP-18.1** | The window fits a 1366x768 counter - 688 px of client height, not 800 |
| **PP-18.2b** | Four colour jobs, one owner each; Material 3's purple and lavender removed |
| **PP-18.3** | The type floor rose to 12 sp - 675 declarations |
| **PP-18.3b** | Body and tables reached 13 sp |
| **PP-18.4** | A focus ring on the rail, drawn outside the control so nothing shifts |
| **PP-18.5** | A guard that tells a barcode gun from a person, with ten tests |
| **PP-18.5c** | The guard wired to the window, with a switch in Settings |
| **PP-18.6** | A hairline on every card, so two cards never read as one |
| **PP-18.6c** | Tabular figures for every digit, set once through the text style |
| **PP-18.6d** | Money columns take their right edge in bills, stock and GSTR-1 |
| **PP-18.6f** | One scrollbar on the bill list - the table owns the height |
| **PP-18.6h** | Body reached 14 sp |
| **PP-18.7** | A light rail; twenty destinations fit a 688 px window |
| **PP-18.8** | Four states drawn once - empty, filtered-empty, failed, next step |
| **PP-18.9** | A second invoice template, additive; the current sheet untouched |
| **PP-18.10** | PP-18 written into this file |
| **PP-18.11** | 94 card titles lifted to 15 sp - the hierarchy the 14 sp step had flattened |
| **PP-18.12** | "Compare designs" - both invoice templates on one bill, side by side, printing nothing |
| **PP-18.13** | Twenty-seven hand-written outcome lines became one composable |

### What was measured before changing anything

**The type.** At 10 sp a shopkeeper 60 cm from an 18.5" screen sees capitals subtending 12.3
arcminutes; ISO 9241-303 puts the floor at 16. The app now runs at 14 sp, and the cost was paid in
advance: the bill list went from eight visible rows to thirteen, and the page stopped scrolling
inside itself, before the type grew.

**The colours.** Warning amber measured 3.97:1 on the page and 4.24:1 on white - both under the
4.5:1 floor, so every "a copy is due" was below AA. It is now #854D00 at 6.40:1. Secondary text went
from 3.73:1 to 6.76:1. The rail was a 98.9x luminance jump against the page; it is now 1.09x.

**The window.** 1366x768 is the commonest counter screen. Windows takes 48 px for the taskbar and 32
for the title bar, leaving 688. The app asked for 800, so the bottom 112 px - the pinned total on the
bill, the last row of every table - were off the glass on exactly the machine most shops own.

### The trap that cost a stage

PP-18.2 fixed the buttons and the rail, and the cards were **still lavender**. Material 3 does not
tint a Card through `surface`; it uses a separate set of container tokens. The mistake was found by
looking at the render, not by reading the diff. PP-18.2b overrides all five.

### What PP-18 did not do

- **It did not touch the invoice output.** The ledger frame is a second template behind a setting
  that defaults to off; with the default, the renderer produces the same sheet as before.
- **It did not remove the nested scroll on Stock.** That screen is a dashboard of cards, and its
  page scroll is legitimate.
- **It did not leave title hierarchy broken.** Body and card titles were both 14 sp after PP-18.6h,
  separated only by weight. PP-18.11 lifted 94 literal titles to 15 sp - a literal string told a title
  from a bold data cell, so no amount, date or invoice number moved.

## PP-17 - complete

The looking-closer phase. It began as "test the buttons" and ended as a real audit of all 27
screens and of the arithmetic a shop depends on.

| Stage | What it built |
|---|---|
| **PP-17.1 to 17.4** | A cosmetic suite: every clickable visible, sized, labelled, never drawn over another, and every long screen scrolls |
| **PP-17.5** | Seven screens that could not scroll, now can |
| **PP-17.11 to 17.12** | **Five cards were siblings of their Column**, so they drew at the window origin over the whole screen |
| **PP-17.15, 17.16** | **27 controls with no name** - 22 matrix cells and 5 switches - now say what they are |
| **PP-17.20** | The scaffolding that found the bug taken down; the fix stays |
| **PP-17.23 to 17.32** | Eighteen invariant probes on the money, the stock, the names and the year |

### The five floating cards

A closing brace one line too early left `AutoBackupCard`, `CreditNotesCard`, `WarrantyCard`,
`PriceDropsCard` and `ImportCard` **outside their screen's Column**. A Column lays its children
out one below another; a sibling of the Column is drawn at the same origin as the Column itself.
So on Backup the automatic-backup card covered the "Backup" heading and sat on the password field,
and on GSTR-1 the credit-note card sat on the period bar.

The code looked right at a glance. What settled it was rendering the Backup screen **on its own**,
without the sidebar and the window shell: it still overlapped, which ruled out the shell, and the
missing heading was the clue - a card drawn at y=20 over a heading at y=20.

### The four defects the probes found

| Defect | What it did to a shop |
|---|---|
| **An empty bill was accepted and numbered** | pressing Save on a blank form burned an invoice number out of the annual series, put a zero-rupee bill in the day's takings, and landed in GSTR-1 as a B2C supply of nothing |
| **A sale never added the customer** | the `customers` table was written only by a repair that runs after a restore, so a new shop billed all day and still saw an empty Customers screen |
| **One person became four customers** | `9820000001` and `+91 9820000001` were separate customers, splitting their history and spend band; the key is now the last ten digits |
| **The round-off was applied and thrown away** | every bill is rounded to the nearest rupee, and the paisa difference was computed and never stored - so a bill's parts never added up to what the customer paid, and a CA could not say why |

### Seven false alarms in the suite itself

Every one of these was reported as an app defect and was not. They are listed because a test that
cries wolf is worse than no test.

| Reported | What it really was |
|---|---|
| "210 pixels cut off" on every screen | the dark sidebar counted as clipped content |
| "8 table cells overlap by 2 px" | adjacent cells rounding onto the same pixel |
| "35 controls never laid out" | sidebar items below the fold in a scrolling panel |
| "9 invisible clickables" | text fields - a field's label lives beside it, not on it |
| Overlaps that appeared and vanished | `setContent` called once per screen layered the screens on top of each other |
| "The bill does not add up" | the round-off was real, but so was the probe's omission of it |
| "A sale does not create a customer" | the first version queried the wrong table |

### What the suite is now

One composition per screen, 27 audits, four checks each, findings printed by the workflow on every
run whether the build passes or fails. Beside it, eighteen invariant probes that ask questions with
one right answer: does the bill add up, can the same phone be sold twice, does a cancelled sale
return the unit, does a name in Devanagari survive, does the year come from the invoice.

### Still not proven by any of it

- **No human has typed into the app.** Every screen is rendered, none is used.
- **Nothing has been printed** on real paper.
- **No Tally file has been imported** into TallyPrime.
- **The round-off is stored but not printed.** The invoice still shows no Round Off line, because
  adding one would change a design the Android app fixed.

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

## What is built, and what is still unproven

The distinction matters more than the feature list.

| Built and tested | Never proven |
|---|---|
| 567 automated tests, a golden corpus of 467 cases, a 19-check self-test on the packaged and the installed app | **No human has ever billed on it.** Every screen is rendered, none is used |
| 27 screens rendered on every build | **Nothing has been printed** - not the 80 mm slip, not A4, not A5 |
| A week in the shop end to end, and 200 random actions against five invariants | **No barcode gun has been fired at it.** The gun must be focused on the serial box; there is no global listener |
| 5,00,000 bills through backup, restore, workbook, GSTR-1 and the journal | **No Tally file has been imported into TallyPrime** |
| The invoice matched against the Android app's own `createPdf` | **No e-invoice has been registered** - that needs a GSP account |
| A restore that replaces rather than adds, verified | **No real printer driver has been exercised**, only FILE: output |

A shop can run this. What cannot be claimed yet is that a shop *has*.
