package io.github.uaeeinvoice

import java.math.BigDecimal
import java.time.format.DateTimeFormatter

public object PintAeProfile {
    public const val CUSTOMIZATION_ID: String = "urn:peppol:pint:billing-1@ae-1"
    public const val PROFILE_ID: String = "urn:peppol:bis:billing"
    public const val ENDPOINT_SCHEME_TIN: String = "0235"
}

public object UblWriter {
    private const val CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
    private const val CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ssxxx")

    private fun amt(v: BigDecimal): String = Calculator.money(v).toPlainString()
    private fun num(v: BigDecimal): String = v.stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }

    public fun write(doc: PintAeDocument): String {
        require(doc.currency == "AED" || doc.exchangeRate != null) { "An exchange rate to AED is required when the document currency is ${doc.currency}" }
        require(doc.exchangeRate == null || doc.exchangeRate.sourceCurrency == doc.currency) { "Exchange rate source currency must equal the document currency" }
        require(doc.lines.isNotEmpty()) { "At least one line is required" }
        val totals = Calculator.compute(doc)
        val x = XmlBuilder()
        val kind = doc.kind
        val cur = doc.currency
        val c = "currencyID" to cur
        x.declaration()
        x.block(
            kind.rootElement,
            listOf("xmlns" to kind.namespace, "xmlns:cac" to CAC, "xmlns:cbc" to CBC),
        ) {
            x.leaf("cbc:CustomizationID", PintAeProfile.CUSTOMIZATION_ID)
            x.leaf("cbc:ProfileID", PintAeProfile.PROFILE_ID)
            x.leaf("cbc:ProfileExecutionID", doc.transactionType.toFlags())
            x.leaf("cbc:ID", doc.id)
            x.leaf("cbc:UUID", doc.uuid)
            x.leaf("cbc:IssueDate", doc.issueDate.toString())
            doc.issueTime?.let { x.leaf("cbc:IssueTime", it.format(TIME)) }
            if (kind == DocumentKind.INVOICE) {
                doc.dueDate?.let { x.leaf("cbc:DueDate", it.toString()) }
                x.leaf("cbc:InvoiceTypeCode", doc.typeCode.code)
                doc.note?.let { x.leaf("cbc:Note", it) }
                doc.taxPointDate?.let { x.leaf("cbc:TaxPointDate", it.toString()) }
            } else {
                doc.taxPointDate?.let { x.leaf("cbc:TaxPointDate", it.toString()) }
                x.leaf("cbc:CreditNoteTypeCode", doc.typeCode.code)
                doc.note?.let { x.leaf("cbc:Note", it) }
            }
            x.leaf("cbc:DocumentCurrencyCode", cur)
            if (cur != "AED" && doc.exchangeRate != null) x.leaf("cbc:TaxCurrencyCode", "AED")
            doc.buyerReference?.let { x.leaf("cbc:BuyerReference", it) }
            doc.period?.let { p ->
                x.block("cac:InvoicePeriod") {
                    x.leaf("cbc:StartDate", p.start.toString())
                    x.leaf("cbc:EndDate", p.end.toString())
                }
            }
            if (kind == DocumentKind.CREDIT_NOTE && doc.creditNoteReason != null) {
                x.block("cac:DiscrepancyResponse") { x.leaf("cbc:ResponseCode", doc.creditNoteReason.code) }
            }
            if (doc.orderReference != null || doc.salesOrderId != null) {
                x.block("cac:OrderReference") {
                    x.leaf("cbc:ID", doc.orderReference ?: "NA")
                    doc.salesOrderId?.let { x.leaf("cbc:SalesOrderID", it) }
                }
            }
            doc.precedingInvoice?.let { p ->
                x.block("cac:BillingReference") {
                    x.block("cac:InvoiceDocumentReference") {
                        x.leaf("cbc:ID", p.id)
                        p.issueDate?.let { x.leaf("cbc:IssueDate", it.toString()) }
                    }
                }
            }
            totals.taxInclusiveInAed?.let { v ->
                x.block("cac:AdditionalDocumentReference") {
                    x.leaf("cbc:ID", "AED")
                    x.leaf("cbc:DocumentTypeCode", "aedtotal-incl-vat")
                    x.leaf("cbc:DocumentDescription", "AED " + amt(v))
                }
            }
            x.block("cac:AccountingSupplierParty") { party(x, doc.seller) }
            x.block("cac:AccountingCustomerParty") { party(x, doc.buyer) }
            doc.beneficiary?.let { r ->
                x.block("cac:BuyerCustomerParty") {
                    x.block("cac:Party") { x.block("cac:PartyIdentification") { x.leaf("cbc:ID", r.id) } }
                }
            }
            doc.principal?.let { r ->
                x.block("cac:SellerSupplierParty") {
                    x.block("cac:Party") { x.block("cac:PartyIdentification") { x.leaf("cbc:ID", r.id) } }
                }
            }
            doc.delivery?.let { d ->
                x.block("cac:Delivery") {
                    d.address?.let { a ->
                        x.block("cac:DeliveryLocation") { x.block("cac:Address") { addressBody(x, a) } }
                    }
                    d.incoterms?.let { i ->
                        x.block("cac:DeliveryTerms") { x.leaf("cbc:ID", i, "schemeID" to "Incoterms") }
                    }
                }
            }
            doc.payment?.let { p ->
                x.block("cac:PaymentMeans") {
                    x.leaf("cbc:PaymentMeansCode", p.means.code, "name" to p.means.label)
                    p.accountId?.let { id ->
                        x.block("cac:PayeeFinancialAccount") {
                            x.leaf("cbc:ID", id, "schemeID" to p.accountScheme)
                            p.accountName?.let { n -> x.leaf("cbc:Name", n) }
                        }
                    }
                }
                p.terms?.let { t -> x.block("cac:PaymentTerms") { x.leaf("cbc:Note", t) } }
            }
            doc.allowances.forEach { documentAdjustment(x, it, false, cur) }
            doc.charges.forEach { documentAdjustment(x, it, true, cur) }
            if (cur != "AED" && doc.exchangeRate != null) {
                val r = doc.exchangeRate
                x.block("cac:TaxExchangeRate") {
                    x.leaf("cbc:SourceCurrencyCode", r.sourceCurrency)
                    x.leaf("cbc:TargetCurrencyCode", r.targetCurrency)
                    x.leaf("cbc:CalculationRate", num(r.rate))
                }
            }
            x.block("cac:TaxTotal") {
                x.leaf("cbc:TaxAmount", amt(totals.tax), c)
                x.leaf("cbc:TaxIncludedIndicator", "false")
                totals.breakdown.forEach { b ->
                    x.block("cac:TaxSubtotal") {
                        x.leaf("cbc:TaxableAmount", amt(b.taxable), c)
                        x.leaf("cbc:TaxAmount", amt(b.tax), c)
                        x.block("cac:TaxCategory") {
                            x.leaf("cbc:ID", b.category.code)
                            b.percent?.let { x.leaf("cbc:Percent", num(it)) }
                            b.exemptionReasonCode?.let { x.leaf("cbc:TaxExemptionReasonCode", it) }
                            b.exemptionReason?.let { x.leaf("cbc:TaxExemptionReason", it) }
                            x.block("cac:TaxScheme") { x.leaf("cbc:ID", "VAT") }
                        }
                    }
                }
            }
            totals.taxInAed?.let { v ->
                x.block("cac:TaxTotal") { x.leaf("cbc:TaxAmount", amt(v), "currencyID" to "AED") }
            }
            x.block("cac:LegalMonetaryTotal") {
                x.leaf("cbc:LineExtensionAmount", amt(totals.lineExtension), c)
                x.leaf("cbc:TaxExclusiveAmount", amt(totals.taxExclusive), c)
                x.leaf("cbc:TaxInclusiveAmount", amt(totals.taxInclusive), c)
                if (doc.allowances.isNotEmpty()) x.leaf("cbc:AllowanceTotalAmount", amt(totals.allowanceTotal), c)
                if (doc.charges.isNotEmpty()) x.leaf("cbc:ChargeTotalAmount", amt(totals.chargeTotal), c)
                if (doc.prepaidAmount != null) x.leaf("cbc:PrepaidAmount", amt(totals.prepaid), c)
                if (doc.payableRoundingAmount != null) x.leaf("cbc:PayableRoundingAmount", amt(totals.rounding), c)
                x.leaf("cbc:PayableAmount", amt(totals.payable), c)
            }
            doc.lines.forEachIndexed { i, line -> line(x, doc, line, totals.lines[i]) }
        }
        return x.toString()
    }

    private fun party(x: XmlBuilder, p: Party) {
        x.block("cac:Party") {
            x.leaf("cbc:EndpointID", p.endpointId, "schemeID" to p.endpointScheme)
            p.tradeName?.let { n -> x.block("cac:PartyName") { x.leaf("cbc:Name", n) } }
            x.block("cac:PostalAddress") { addressBody(x, p.address) }
            p.vatNumber?.let { v ->
                x.block("cac:PartyTaxScheme") {
                    x.leaf("cbc:CompanyID", v)
                    x.block("cac:TaxScheme") { x.leaf("cbc:ID", "VAT") }
                }
            }
            p.tinNumber?.let { v ->
                x.block("cac:PartyTaxScheme") {
                    x.leaf("cbc:CompanyID", v)
                    x.block("cac:TaxScheme") { x.leaf("cbc:ID", "TIN") }
                }
            }
            x.block("cac:PartyLegalEntity") {
                x.leaf("cbc:RegistrationName", p.legalName)
                p.legalId?.let { id ->
                    val attrs = buildList {
                        p.legalIdType?.let { add("schemeAgencyID" to it.code) }
                        p.legalIdAuthority?.let { add("schemeAgencyName" to it) }
                    }
                    x.leaf("cbc:CompanyID", id, *attrs.toTypedArray())
                }
                p.legalForm?.let { x.leaf("cbc:CompanyLegalForm", it) }
            }
            p.contact?.let { ct ->
                x.block("cac:Contact") {
                    ct.name?.let { x.leaf("cbc:Name", it) }
                    ct.phone?.let { x.leaf("cbc:Telephone", it) }
                    ct.email?.let { x.leaf("cbc:ElectronicMail", it) }
                }
            }
        }
    }

    private fun addressBody(x: XmlBuilder, a: Address) {
        x.leaf("cbc:StreetName", a.street)
        a.additionalStreet?.let { x.leaf("cbc:AdditionalStreetName", it) }
        x.leaf("cbc:CityName", a.city)
        a.postalCode?.let { x.leaf("cbc:PostalZone", it) }
        a.countrySubdivision?.let { x.leaf("cbc:CountrySubentity", it) }
        x.block("cac:Country") { x.leaf("cbc:IdentificationCode", a.countryCode) }
    }

    private fun documentAdjustment(x: XmlBuilder, a: DocumentAdjustment, charge: Boolean, cur: String) {
        val c = "currencyID" to cur
        x.block("cac:AllowanceCharge") {
            x.leaf("cbc:ChargeIndicator", charge.toString())
            a.reasonCode?.let { x.leaf("cbc:AllowanceChargeReasonCode", it) }
            a.reason?.let { x.leaf("cbc:AllowanceChargeReason", it) }
            a.percentage?.let { x.leaf("cbc:MultiplierFactorNumeric", num(it)) }
            x.leaf("cbc:Amount", amt(a.amount), c)
            a.baseAmount?.let { x.leaf("cbc:BaseAmount", amt(it), c) }
            x.block("cac:TaxCategory") {
                x.leaf("cbc:ID", a.taxCategory.code)
                val pct = when (a.taxCategory) {
                    TaxCategory.EXEMPT, TaxCategory.NOT_SUBJECT -> null
                    TaxCategory.ZERO_RATED -> BigDecimal.ZERO
                    else -> a.taxPercent
                }
                pct?.let { x.leaf("cbc:Percent", num(it)) }
                a.exemptionReasonCode?.let { x.leaf("cbc:TaxExemptionReasonCode", it) }
                a.exemptionReason?.let { x.leaf("cbc:TaxExemptionReason", it) }
                x.block("cac:TaxScheme") { x.leaf("cbc:ID", "VAT") }
            }
        }
    }

    private fun lineAdjustment(x: XmlBuilder, a: Adjustment, charge: Boolean, cur: String) {
        val c = "currencyID" to cur
        x.block("cac:AllowanceCharge") {
            x.leaf("cbc:ChargeIndicator", charge.toString())
            a.reasonCode?.let { x.leaf("cbc:AllowanceChargeReasonCode", it) }
            a.reason?.let { x.leaf("cbc:AllowanceChargeReason", it) }
            a.percentage?.let { x.leaf("cbc:MultiplierFactorNumeric", num(it)) }
            x.leaf("cbc:Amount", amt(a.amount), c)
            a.baseAmount?.let { x.leaf("cbc:BaseAmount", amt(it), c) }
        }
    }

    private fun line(x: XmlBuilder, doc: PintAeDocument, l: Line, amounts: LineAmounts) {
        val kind = doc.kind
        val cur = doc.currency
        val c = "currencyID" to cur
        x.block("cac:${kind.lineElement}") {
            x.leaf("cbc:ID", l.id)
            l.note?.let { x.leaf("cbc:Note", it) }
            x.leaf("cbc:${kind.quantityElement}", num(l.quantity), "unitCode" to l.unitCode)
            x.leaf("cbc:LineExtensionAmount", amt(amounts.net), c)
            l.allowances.forEach { lineAdjustment(x, it, false, cur) }
            l.charges.forEach { lineAdjustment(x, it, true, cur) }
            x.block("cac:Item") {
                x.leaf("cbc:Description", l.item.description)
                x.leaf("cbc:Name", l.item.name)
                l.item.buyersItemId?.let { x.block("cac:BuyersItemIdentification") { x.leaf("cbc:ID", it) } }
                l.item.sellersItemId?.let { x.block("cac:SellersItemIdentification") { x.leaf("cbc:ID", it) } }
                l.item.standardItemId?.let {
                    x.block("cac:StandardItemIdentification") { x.leaf("cbc:ID", it, "schemeID" to l.item.standardItemScheme) }
                }
                l.item.classification?.sacCode?.let {
                    x.block("cac:AdditionalItemIdentification") { x.leaf("cbc:ID", it, "schemeID" to "SAC") }
                }
                l.item.originCountry?.let { x.block("cac:OriginCountry") { x.leaf("cbc:IdentificationCode", it) } }
                l.item.classification?.let { k ->
                    x.block("cac:CommodityClassification") {
                        k.goodsOrServicesSubjectToReverseCharge?.let { x.leaf("cbc:NatureCode", it) }
                        x.leaf("cbc:CommodityCode", k.type.code)
                        k.hsCode?.let { x.leaf("cbc:ItemClassificationCode", it, "listID" to "HS") }
                    }
                }
                x.block("cac:ClassifiedTaxCategory") {
                    val t = l.item.tax
                    x.leaf("cbc:ID", t.category.code)
                    val pct = when (t.category) {
                        TaxCategory.EXEMPT, TaxCategory.NOT_SUBJECT -> null
                        TaxCategory.ZERO_RATED -> BigDecimal.ZERO
                        else -> t.percent
                    }
                    pct?.let { x.leaf("cbc:Percent", num(it)) }
                    t.exemptionReasonCode?.let { x.leaf("cbc:TaxExemptionReasonCode", it) }
                    t.exemptionReason?.let { x.leaf("cbc:TaxExemptionReason", it) }
                    x.block("cac:TaxScheme") { x.leaf("cbc:ID", "VAT") }
                }
            }
            x.block("cac:Price") {
                x.leaf("cbc:PriceAmount", num(l.netPrice), c)
                x.leaf("cbc:BaseQuantity", num(l.baseQuantity), "unitCode" to l.unitCode)
                x.block("cac:AllowanceCharge") {
                    x.leaf("cbc:ChargeIndicator", "false")
                    x.leaf("cbc:Amount", num(l.grossPrice - l.netPrice), c)
                    x.leaf("cbc:BaseAmount", num(l.grossPrice), c)
                }
            }
            x.block("cac:ItemPriceExtension") {
                x.leaf("cbc:Amount", amt(amounts.payable), c)
                if (l.item.tax.category != TaxCategory.EXEMPT) {
                    x.block("cac:TaxTotal") { x.leaf("cbc:TaxAmount", amt(amounts.tax), c) }
                }
            }
        }
    }
}
