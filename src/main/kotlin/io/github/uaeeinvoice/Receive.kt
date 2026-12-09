package io.github.uaeeinvoice

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path

public data class PartySummary(
    val name: String?,
    val endpointScheme: String?,
    val endpointId: String?,
    val vatNumber: String?,
    val tinNumber: String?,
    val city: String?,
    val countrySubdivision: String?,
    val countryCode: String?,
)

public data class TaxBreakdownSummary(
    val categoryCode: String?,
    val percent: BigDecimal?,
    val taxable: BigDecimal?,
    val tax: BigDecimal?,
)

public data class DocumentSummary(
    val kind: DocumentKind,
    val typeCode: String?,
    val id: String?,
    val uuid: String?,
    val customizationId: String?,
    val profileId: String?,
    val transactionType: TransactionType?,
    val transactionTypeFlags: String?,
    val issueDate: String?,
    val dueDate: String?,
    val currency: String?,
    val creditNoteReasonCode: String?,
    val precedingInvoiceId: String?,
    val seller: PartySummary?,
    val buyer: PartySummary?,
    val lineCount: Int,
    val lineExtensionAmount: BigDecimal?,
    val taxExclusiveAmount: BigDecimal?,
    val taxAmount: BigDecimal?,
    val taxInclusiveAmount: BigDecimal?,
    val payableAmount: BigDecimal?,
    val taxBreakdown: List<TaxBreakdownSummary>,
)

public data class ReceivedDocument(
    val report: ValidationReport,
    val summary: DocumentSummary?,
)

public class PintAeReceiver(private val validator: PintAeValidator) {
    public fun receive(path: Path): ReceivedDocument = receive(Files.readAllBytes(path))

    public fun receive(xml: String): ReceivedDocument = receive(xml.toByteArray(Charsets.UTF_8))

    public fun receive(xml: ByteArray): ReceivedDocument {
        val report = validator.validate(xml)
        val summary = if (report.kind != null) {
            runCatching { summarise(PintAeValidator.parse(xml)) }.getOrNull()
        } else {
            null
        }
        return ReceivedDocument(report, summary)
    }

    public companion object {
        private const val CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
        private const val CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"

        public fun summarise(dom: Document): DocumentSummary? {
            val root = dom.documentElement ?: return null
            val kind = DocumentKind.entries.firstOrNull { it.rootElement == root.localName && it.namespace == root.namespaceURI }
                ?: return null
            val flags = cbc(root, "ProfileExecutionID")
            val total = child(root, CAC, "LegalMonetaryTotal")
            val taxTotals = children(root, CAC, "TaxTotal")
            val docCurrency = cbc(root, "DocumentCurrencyCode")
            val mainTax = taxTotals.firstOrNull { it.let { t -> child(t, CAC, "TaxSubtotal") != null } } ?: taxTotals.firstOrNull()
            return DocumentSummary(
                kind = kind,
                typeCode = cbc(root, kind.typeCodeElement),
                id = cbc(root, "ID"),
                uuid = cbc(root, "UUID"),
                customizationId = cbc(root, "CustomizationID"),
                profileId = cbc(root, "ProfileID"),
                transactionType = flags?.let { TransactionType.parse(it) },
                transactionTypeFlags = flags,
                issueDate = cbc(root, "IssueDate"),
                dueDate = cbc(root, "DueDate"),
                currency = docCurrency,
                creditNoteReasonCode = child(root, CAC, "DiscrepancyResponse")?.let { cbc(it, "ResponseCode") },
                precedingInvoiceId = child(root, CAC, "BillingReference")?.let { child(it, CAC, "InvoiceDocumentReference") }?.let { cbc(it, "ID") },
                seller = child(root, CAC, "AccountingSupplierParty")?.let { party(it) },
                buyer = child(root, CAC, "AccountingCustomerParty")?.let { party(it) },
                lineCount = children(root, CAC, kind.lineElement).size,
                lineExtensionAmount = total?.let { amount(it, "LineExtensionAmount") },
                taxExclusiveAmount = total?.let { amount(it, "TaxExclusiveAmount") },
                taxAmount = mainTax?.let { amount(it, "TaxAmount") },
                taxInclusiveAmount = total?.let { amount(it, "TaxInclusiveAmount") },
                payableAmount = total?.let { amount(it, "PayableAmount") },
                taxBreakdown = mainTax?.let { t ->
                    children(t, CAC, "TaxSubtotal").map { s ->
                        val cat = child(s, CAC, "TaxCategory")
                        TaxBreakdownSummary(
                            categoryCode = cat?.let { cbc(it, "ID") },
                            percent = cat?.let { cbc(it, "Percent") }?.toBigDecimalOrNull(),
                            taxable = amount(s, "TaxableAmount"),
                            tax = amount(s, "TaxAmount"),
                        )
                    }
                } ?: emptyList(),
            )
        }

        private fun party(wrapper: Element): PartySummary? {
            val p = child(wrapper, CAC, "Party") ?: return null
            val endpoint = child(p, CBC, "EndpointID")
            val taxSchemes = children(p, CAC, "PartyTaxScheme")
            fun taxId(scheme: String): String? = taxSchemes.firstOrNull { ts ->
                child(ts, CAC, "TaxScheme")?.let { cbc(it, "ID") } == scheme
            }?.let { cbc(it, "CompanyID") }
            val addr = child(p, CAC, "PostalAddress")
            return PartySummary(
                name = child(p, CAC, "PartyLegalEntity")?.let { cbc(it, "RegistrationName") },
                endpointScheme = endpoint?.getAttribute("schemeID")?.ifEmpty { null },
                endpointId = endpoint?.textContent?.trim(),
                vatNumber = taxId("VAT"),
                tinNumber = taxId("TIN"),
                city = addr?.let { cbc(it, "CityName") },
                countrySubdivision = addr?.let { cbc(it, "CountrySubentity") },
                countryCode = addr?.let { child(it, CAC, "Country") }?.let { cbc(it, "IdentificationCode") },
            )
        }

        private fun children(parent: Element, ns: String, local: String): List<Element> {
            val out = ArrayList<Element>()
            var n = parent.firstChild
            while (n != null) {
                if (n is Element && n.namespaceURI == ns && n.localName == local) out += n
                n = n.nextSibling
            }
            return out
        }

        private fun child(parent: Element, ns: String, local: String): Element? = children(parent, ns, local).firstOrNull()

        private fun cbc(parent: Element, local: String): String? = child(parent, CBC, local)?.textContent?.trim()

        private fun amount(parent: Element, local: String): BigDecimal? = cbc(parent, local)?.toBigDecimalOrNull()
    }
}
