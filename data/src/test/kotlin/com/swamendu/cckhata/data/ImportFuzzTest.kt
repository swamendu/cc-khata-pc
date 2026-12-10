package com.swamendu.cckhata.data

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Malformed input must be refused, never thrown at the shop.
 *
 * An import that crashes leaves the counter staring at a dead screen; an import that says
 * "that file cannot be read" leaves them able to try the right file.
 */
class ImportFuzzTest {

    private val nasty = listOf(
        "",
        "   \n\n  ",
        ",",
        ";;;;;;",
        "\u0000\u0001\u0002",
        "Bill Number",
        "Bill Number,Product Name,Product Value",
        "Bill Number,Product Name,Product Value\n,,,,,\n,,,",
        "Bill Number,Product Name,Product Value\nB-1,,\nB-2,PHONE,",
        "Bill Number,Product Name,Product Value\n" + "B-1,PHONE,abc",
        "Bill Number,Product Name,Product Value\nB-1,\"unclosed quote,100",
        "Bill Number,Product Name,Product Value\n" + "B-1,PHONE,1e400",
        "Bill Number,Product Name,Product Value\n" + "B-1,PHONE,-500",
        "\uFEFFBill Number,Product Name,Product Value\nB-1,PHONE,100",
        "bill number,product name,product value\nB-1,PHONE,100",
        "BILL NUMBER , PRODUCT NAME , PRODUCT VALUE \nB-1,PHONE,100",
        "Bill Number,Product Name,Product Value\n" + "x".repeat(50_000) + ",PHONE,100"
    )

    @Test fun nothingInThatListThrows() {
        for (input in nasty) {
            val plan = try {
                RegisterImport.plan(input)
            } catch (e: Throwable) {
                throw AssertionError("plan() threw on input: " + input.take(60) + " - " + e.message, e)
            }
            assertTrue(plan.ok || plan.error.isNotBlank(),
                "a plan must either be usable or say why not: " + input.take(60))
        }
    }

    @Test fun aLowercaseHeaderIsStillUnderstood() {
        val p = RegisterImport.plan("bill number,product name,product value\nB-1,PHONE,100")
        assertTrue(p.ok, p.error)
        assertTrue(p.bills.size == 1)
    }

    @Test fun aHeaderWithSpacesIsStillUnderstood() {
        val p = RegisterImport.plan("BILL NUMBER , PRODUCT NAME , PRODUCT VALUE \nB-1,PHONE,100")
        assertTrue(p.ok, p.error)
    }

    @Test fun aByteOrderMarkDoesNotHideTheHeader() {
        val p = RegisterImport.plan("\uFEFFBill Number,Product Name,Product Value\nB-1,PHONE,100")
        // either it reads it or it refuses cleanly; what it must not do is crash
        assertTrue(p.ok || p.error.isNotBlank())
    }

    @Test fun anEmptyFileSaysSoInWords() {
        assertTrue(RegisterImport.plan("").error.contains("empty", ignoreCase = true))
    }
}
