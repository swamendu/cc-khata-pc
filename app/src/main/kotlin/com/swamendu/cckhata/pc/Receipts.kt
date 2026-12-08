package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.NewBill
import com.swamendu.cckhata.domain.BillTotalsPaise
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.Receipt
import com.swamendu.cckhata.domain.ReceiptLine

object Receipts {

    fun of(inv: String, date: String, outletName: String, gstin: String, bill: NewBill, t: BillTotalsPaise): Receipt =
        Receipt(
            outletName = outletName,
            gstin = gstin,
            inv = inv,
            date = date,
            buyer = bill.buyerName,
            buyerPhone = bill.buyerPhone,
            buyerGst = bill.buyerGst,
            lines = bill.lines.filter { it.model.isNotBlank() || it.rate > 0 }.map {
                ReceiptLine(it.model, it.qty, Paise.of(it.rate), Paise.of(it.qty * it.rate))
            },
            taxable = t.taxable,
            cgst = t.cgst,
            sgst = t.sgst,
            igst = t.igst,
            roundOff = t.roundOff,
            total = t.grand,
            paid = t.paid,
            balance = t.balance
        )
}
