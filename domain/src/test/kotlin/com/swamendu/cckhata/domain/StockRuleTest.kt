package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StockRuleTest {

    private val stock = listOf(
        StockEntry("REDMI NOTE 15", "350600000000310\n350600000000311", 2.0, "8/256"),
        StockEntry("SCREEN GUARD", "", 5.0, ""),
        StockEntry("OLD NOKIA", "350600000000999", 0.0, "")
    )

    @Test fun aSerialInStockMayBeBilled() {
        assertNull(billLineProblem(stock, "mobile", "350600000000310", "REDMI NOTE 15 8/256", 1.0))
        assertNull(billLineProblem(stock, "mobile", "350600000000311", "REDMI NOTE 15 8/256", 1.0),
            "the second handset in the same row too")
    }

    @Test fun aSerialNeverReceivedIsRefused() {
        assertEquals(LineProblem.NOT_IN_STOCK,
            billLineProblem(stock, "mobile", "350600000000123", "REDMI NOTE 15 8/256", 1.0))
    }

    @Test fun aSerialDressedUpAsAnotherModelIsRefused() {
        assertEquals(LineProblem.WRONG_MODEL,
            billLineProblem(stock, "mobile", "350600000000310", "iPhone 15", 1.0),
            "a handset cannot be billed under a model it was not received as")
    }

    @Test fun aSerialOutOfStockIsRefused() {
        assertEquals(LineProblem.NOT_IN_STOCK,
            billLineProblem(stock, "mobile", "350600000000999", "OLD NOKIA", 1.0),
            "zero quantity is not stock")
    }

    @Test fun aSerialIsRequiredForIdentifiedGoods() {
        assertEquals(LineProblem.SERIAL_NEEDED,
            billLineProblem(stock, "mobile", "", "REDMI NOTE 15 8/256", 1.0))
        assertEquals(LineProblem.ONE_PER_LINE,
            billLineProblem(stock, "mobile", "350600000000310", "REDMI NOTE 15 8/256", 2.0))
    }

    @Test fun accessoriesAreCountedNotSerialised() {
        assertNull(billLineProblem(stock, "accessories", "", "SCREEN GUARD", 3.0))
        assertEquals(LineProblem.OVER_QTY,
            billLineProblem(stock, "accessories", "", "SCREEN GUARD", 6.0))
        assertEquals(LineProblem.NOT_IN_STOCK,
            billLineProblem(stock, "accessories", "", "UNKNOWN ITEM", 1.0))
    }

    @Test fun aZeroOrNegativeQuantityIsRefused() {
        assertEquals(LineProblem.QTY, billLineProblem(stock, "accessories", "", "SCREEN GUARD", 0.0))
    }

    @Test fun theCategoryDecidesWhatIdentifiesAUnit() {
        assertEquals(Ident.IMEI, identFor("mobile"))
        assertEquals(Ident.IMEI, identFor("Watch"))
        assertEquals(Ident.SERIAL2, identFor("AC"))
        assertEquals(Ident.NONE, identFor("accessories"))
        assertEquals(Ident.NONE, identFor("earbuds"))
        assertEquals(Ident.SERIAL, identFor("television"))
    }
}
