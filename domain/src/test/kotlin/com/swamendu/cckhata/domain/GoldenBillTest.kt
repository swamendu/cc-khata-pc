package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The bill engine against a corpus produced by the Android app's own reference implementation.
 *
 * `money_test.py` in the cc-khata repo is a second, independent implementation of the same rules -
 * 643 checks that run on every Android build. Its `compute_bill` was used to produce these cases,
 * so this test is not the PC agreeing with itself: it is the PC agreeing with the Android app.
 *
 * The two work differently - Android keeps rupees as doubles and rounds once at the end, the PC
 * carries integer paise and rounds at each step - so a few paise of difference is expected and
 * legitimate. Anything more is a real disagreement, and the message says which case and how far.
 */
class GoldenBillTest {

    private data class Case(
        val line: Int, val items: List<BillItem>, val billDiscount: Double, val exchange: Double,
        val cash: Double, val upi: Double, val card: Double, val seller: String, val buyer: String,
        val divisor: Boolean, val financed: Double,
        val gross: Double, val itemDiscount: Double, val billDiscountOut: Double, val taxable: Double,
        val cgst: Double, val sgst: Double, val igst: Double, val tax: Double, val roundOff: Double,
        val grand: Double, val paid: Double, val balance: Double, val interState: Boolean
    )

    private fun load(): List<Case> {
        val stream = javaClass.getResourceAsStream("/golden-bills.csv")
            ?: fail("golden-bills.csv is missing from the test resources")
        return stream.bufferedReader().readLines().drop(1).filter { it.isNotBlank() }.mapIndexed { i, raw ->
            val f = raw.split(";")
            val items = f[0].split(",").map { spec ->
                val p = spec.split("|")
                BillItem(qty = p[0].toDouble(), rate = p[1].toDouble(), discount = p[2].toDouble(), taxRate = p[3].toDouble())
            }
            Case(i + 2, items, f[1].toDouble(), f[2].toDouble(), f[3].toDouble(), f[4].toDouble(),
                f[5].toDouble(), f[6], f[7], f[8] == "1", f[9].toDouble(),
                f[10].toDouble(), f[11].toDouble(), f[12].toDouble(), f[13].toDouble(),
                f[14].toDouble(), f[15].toDouble(), f[16].toDouble(), f[17].toDouble(),
                f[18].toDouble(), f[19].toDouble(), f[20].toDouble(), f[21].toDouble(), f[22] == "1")
        }
    }

    private fun rupees(p: Paise) = p.value / 100.0

    @Test fun theEngineAgreesWithTheAndroidReferenceOnEveryCase() {
        val cases = load()
        assertTrue(cases.size >= 400, "the corpus should be substantial, found " + cases.size)

        // The two round at different points: the PC rounds each line to paise and sums, Android
        // sums doubles and rounds once. Measured over this corpus the worst difference is 2 paise,
        // so 3 paise is the tolerance - tight enough that a real disagreement cannot hide in it.
        val tolerance = 0.03
        val failures = mutableListOf<String>()
        var worst = 0.0
        var worstAt = 0
        var halfRupeeCases = 0

        for (c in cases) {
            val t = computeBillPaise(
                items = c.items, billDiscountRupees = c.billDiscount, exchangeRupees = c.exchange,
                cashRupees = c.cash, upiRupees = c.upi, cardRupees = c.card,
                sellerState = c.seller, buyerState = c.buyer, divisor = c.divisor,
                financedRupees = c.financed
            )
            // Where the two can legitimately part company: the PC rounds the taxable value to
            // paise BEFORE spreading the bill discount, the reference keeps full precision. On a
            // bill whose pre-round total lands on an exact half rupee, that paise decides which
            // way the rupee rounds, and the grand can differ by one rupee. Those cases are
            // allowed one rupee and counted, so the tolerance everywhere else stays at 3 paise.
            val preRupees = (t.taxable.value + t.tax.value) / 100.0
            val onAHalfRupee = Math.abs((preRupees * 100.0) % 100.0 - 50.0) <= 2.0

            fun cmp(name: String, got: Double, want: Double) {
                val d = Math.abs(got - want)
                if (d > worst) { worst = d; worstAt = c.line }
                val limit = if (onAHalfRupee && (name == "grand" || name == "balance")) 1.0 else tolerance
                if (d > limit) failures.add("line ${c.line}: $name got $got want $want (diff $d)")
                else if (d > tolerance) halfRupeeCases++
            }
            cmp("taxable", rupees(t.taxable), c.taxable)
            cmp("cgst", rupees(t.cgst), c.cgst)
            cmp("sgst", rupees(t.sgst), c.sgst)
            cmp("igst", rupees(t.igst), c.igst)
            cmp("tax", rupees(t.tax), c.tax)
            cmp("grand", rupees(t.grand), c.grand)
            cmp("paid", rupees(t.paid), c.paid)
            cmp("balance", rupees(t.balance), c.balance)
            if (t.interState != c.interState) {
                failures.add("line ${c.line}: interState got ${t.interState} want ${c.interState}")
            }
        }

        // Gradle hides a test's stdout on failure, so the disagreements are also written to a
        // file the workflow prints. A test that fails without saying why is not a test.
        try {
            val f = java.io.File("build/golden-failures.txt")
            f.parentFile?.mkdirs()
            f.writeText(failures.joinToString("\n") + "\nworst " + worst + " at line " + worstAt + "\n")
        } catch (e: Exception) { }

        if (failures.isNotEmpty()) {
            fail(failures.take(12).joinToString("\n") +
                "\n... ${failures.size} disagreement(s) over ${cases.size} cases; worst was ${worst} at line $worstAt")
        }
        println("golden: ${cases.size} cases agreed, worst difference ${worst} at line $worstAt, " +
            "${halfRupeeCases / 2} bill(s) landed on a half rupee where a rupee may part company")
    }

    @Test fun theTotalsAlwaysBalance() {
        // every bill the shop prints must satisfy these, whatever the numbers
        for (c in load()) {
            val t = computeBillPaise(
                items = c.items, billDiscountRupees = c.billDiscount, exchangeRupees = c.exchange,
                cashRupees = c.cash, upiRupees = c.upi, cardRupees = c.card,
                sellerState = c.seller, buyerState = c.buyer, divisor = c.divisor,
                financedRupees = c.financed
            )
            assertTrue(t.taxable.value >= 0, "line ${c.line}: a taxable value cannot be negative")
            assertTrue(t.tax.value >= 0, "line ${c.line}: tax cannot be negative")
            if (t.interState) {
                assertTrue(t.cgst.value == 0L && t.sgst.value == 0L,
                    "line ${c.line}: an inter-state bill carries no CGST or SGST")
            } else {
                assertTrue(t.igst.value == 0L, "line ${c.line}: an intra-state bill carries no IGST")
                assertTrue(t.cgst.value + t.sgst.value == t.tax.value,
                    "line ${c.line}: the two halves must add to the tax exactly, " +
                        "got ${t.cgst.value} + ${t.sgst.value} against ${t.tax.value}")
            }
            // the printed rows must add up: taxable + tax + roundOff = grand + exchange
            val expected = t.taxable.value + t.tax.value + t.roundOff.value
            assertTrue(expected == t.grand.value + Math.round(c.exchange * 100),
                "line ${c.line}: taxable + tax + roundOff must equal the grand plus the exchange, " +
                    "got $expected against ${t.grand.value + Math.round(c.exchange * 100)}")
        }
    }
}
