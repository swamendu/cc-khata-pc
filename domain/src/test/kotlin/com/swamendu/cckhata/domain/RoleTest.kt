package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoleTest {

    @Test fun theOwnerMayDoEverything() {
        Action.entries.forEach { assertTrue(Role.OWNER.can(it), "the owner may " + it.label) }
    }

    @Test fun aCashierMayOnlyBill() {
        assertTrue(Role.CASHIER.can(Action.BILL))
        assertEquals(false, Role.CASHIER.can(Action.CANCEL_BILL), "a cashier cannot cancel a bill")
        assertEquals(false, Role.CASHIER.can(Action.EDIT_PRICE), "or change a price")
        assertEquals(false, Role.CASHIER.can(Action.VIEW_MARGIN), "or read the margin")
        assertEquals(false, Role.CASHIER.can(Action.MANAGE_USERS))
    }

    @Test fun aManagerRunsTheShopButCannotAddPeople() {
        assertTrue(Role.MANAGER.can(Action.BILL))
        assertTrue(Role.MANAGER.can(Action.CANCEL_BILL))
        assertTrue(Role.MANAGER.can(Action.VIEW_MARGIN))
        assertTrue(Role.MANAGER.can(Action.BACKUP))
        assertEquals(false, Role.MANAGER.can(Action.MANAGE_USERS), "only the owner adds people")
    }

    @Test fun anAuditorCountsAndReadsButNeverBills() {
        assertTrue(Role.AUDITOR.can(Action.AUDIT))
        assertTrue(Role.AUDITOR.can(Action.VIEW_ALL_BILLS))
        assertEquals(false, Role.AUDITOR.can(Action.BILL), "an auditor who can bill is not an auditor")
        assertEquals(false, Role.AUDITOR.can(Action.EDIT_PRICE))
    }

    @Test fun dataEntryTouchesMasterDataOnly() {
        assertTrue(Role.DATA_ENTRY.can(Action.MANAGE_SCHEMES))
        assertTrue(Role.DATA_ENTRY.can(Action.RECEIVE_STOCK))
        assertTrue(Role.DATA_ENTRY.can(Action.EDIT_PRICE))
        assertEquals(false, Role.DATA_ENTRY.can(Action.BILL), "the data entry person does not bill")
        assertEquals(false, Role.DATA_ENTRY.can(Action.VIEW_MARGIN))
    }
}
