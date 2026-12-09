package io.github.uaeeinvoice

import io.github.uaeeinvoice.Support.bd
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BuilderTest {
    private val base = Samples.standardInvoice()

    private fun line(
        cat: TaxCategory,
        pct: String?,
        code: String? = null,
        reason: String? = null,
        cls: ItemClassification? = ItemClassification(ItemType.GOODS, hsCode = "84713000"),
    ) = Line("1", bd("3"), "H87", Item("Thing", "Thing desc", TaxInfo(cat, pct?.let { bd(it) }, code, reason), cls), bd("33.33"))

    private fun assertValid(name: String, doc: PintAeDocument) {
        val r = Support.validator.validate(UblWriter.write(doc))
        assertTrue(r.isValid, "$name: ${r.findings.map { it.ruleId + " " + it.message }}")
        assertEquals(doc.kind, r.kind)
    }

    @Test
    fun totalsOfSampleInvoice() {
        val t = Calculator.compute(base)
        assertEquals(bd("490.00"), t.lineExtension)
        assertEquals(bd("24.50"), t.tax)
        assertEquals(bd("514.50"), t.payable)
        assertEquals(1, t.breakdown.size)
    }

    @Test
    fun transactionTypeFlagsRoundTrip() {
        val t = TransactionType(freeTradeZone = true, exports = true)
        assertEquals("10000001", t.toFlags())
        assertEquals(t, TransactionType.parse("10000001"))
        assertEquals(null, TransactionType.parse("1000001"))
    }

    @Test
    fun foreignCurrencyRequiresExchangeRate() {
        assertFailsWith<IllegalArgumentException> { UblWriter.write(base.copy(currency = "USD")) }
    }

    @Test
    fun scenarios() {
        val cases = linkedMapOf(
            "standard" to base,
            "credit note" to Samples.creditNote(),
            "zero rated" to base.copy(lines = listOf(line(TaxCategory.ZERO_RATED, "0"))),
            "exempt mixed" to base.copy(lines = listOf(line(TaxCategory.EXEMPT, null, "DL8.46.1", "Exempt supply"), base.lines[0].copy(id = "2"))),
            "exempt out of scope" to base.copy(
                typeCode = DocumentTypeCode.OUT_OF_SCOPE_INVOICE,
                lines = listOf(line(TaxCategory.EXEMPT, null, "DL8.46.1", "Exempt supply")),
            ),
            "reverse charge" to base.copy(
                lines = listOf(
                    line(TaxCategory.REVERSE_CHARGE, "5", null, null, ItemClassification(ItemType.GOODS, hsCode = "88098432", goodsOrServicesSubjectToReverseCharge = "DL8.48.3.1"))
                        .let { it.copy(item = it.item.copy(standardItemId = "324243424")) },
                ),
            ),
            "document allowance and charge" to base.copy(
                allowances = listOf(DocumentAdjustment(bd("5.00"), TaxCategory.STANDARD_RATED, bd("5"), reason = "Rebate", reasonCode = "95")),
                charges = listOf(DocumentAdjustment(bd("10.00"), TaxCategory.STANDARD_RATED, bd("5"), reason = "Freight", reasonCode = "FC")),
            ),
            "line allowance and charge" to base.copy(
                lines = listOf(base.lines[0].copy(allowances = listOf(Adjustment(bd("3.00"), "Disc", "95")), charges = listOf(Adjustment(bd("2.50"), "Pack", "ABL")))),
            ),
            "export in USD" to base.copy(
                transactionType = TransactionType(exports = true),
                currency = "USD",
                exchangeRate = ExchangeRate("USD", bd("3.6725")),
                delivery = DeliveryInfo(Address("Port 1", "Hamburg", null, "Hamburg", "DE"), "CIF"),
                buyer = base.buyer.copy(vatNumber = null, address = Address("Street 3", "Hamburg", null, "HH", "DE")),
                lines = listOf(line(TaxCategory.ZERO_RATED, "0")),
            ),
            "summary invoice" to base.copy(
                transactionType = TransactionType(summaryInvoice = true),
                period = Period(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
            ),
            "free trade zone" to base.copy(transactionType = TransactionType(freeTradeZone = true), beneficiary = PartyReference("189098765401003")),
            "disclosed agent" to base.copy(transactionType = TransactionType(disclosedAgentBilling = true), principal = PartyReference("155667745601003")),
            "seller with TIN" to base.copy(seller = base.seller.copy(tinNumber = "1357902468")),
            "rounding" to base.copy(payableRoundingAmount = bd("0.01")),
            "volume discount credit note" to Samples.creditNote().copy(creditNoteReason = CreditNoteReason.VOLUME_DISCOUNT, precedingInvoice = null),
        )
        for ((name, doc) in cases) assertValid(name, doc)
    }
}
