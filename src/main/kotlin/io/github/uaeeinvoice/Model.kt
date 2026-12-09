package io.github.uaeeinvoice

import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetTime

public enum class DocumentKind(
    public val rootElement: String,
    public val namespace: String,
    public val typeCodeElement: String,
    public val lineElement: String,
    public val quantityElement: String,
) {
    INVOICE(
        "Invoice",
        "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2",
        "InvoiceTypeCode",
        "InvoiceLine",
        "InvoicedQuantity",
    ),
    CREDIT_NOTE(
        "CreditNote",
        "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2",
        "CreditNoteTypeCode",
        "CreditNoteLine",
        "CreditedQuantity",
    ),
}

public enum class DocumentTypeCode(public val code: String, public val kind: DocumentKind) {
    TAX_INVOICE("380", DocumentKind.INVOICE),
    OUT_OF_SCOPE_INVOICE("480", DocumentKind.INVOICE),
    TAX_CREDIT_NOTE("381", DocumentKind.CREDIT_NOTE),
    OUT_OF_SCOPE_CREDIT_NOTE("81", DocumentKind.CREDIT_NOTE),
    ;

    public companion object {
        public fun fromCode(code: String): DocumentTypeCode? = entries.firstOrNull { it.code == code }
    }
}

public enum class TaxCategory(public val code: String) {
    STANDARD_RATED("S"),
    EXEMPT("E"),
    NOT_SUBJECT("O"),
    REVERSE_CHARGE("AE"),
    ZERO_RATED("Z"),
    STANDARD_RATE_ADDITIONAL("N"),
    ;

    public companion object {
        public fun fromCode(code: String): TaxCategory? = entries.firstOrNull { it.code == code }
    }
}

public enum class RegistrationType(public val code: String) {
    TRADE_LICENSE("TL"),
    COMMERCIAL_LICENSE("CL"),
    EMIRATES_ID("EID"),
    PASSPORT("PAS"),
    CABINET_DECISION("CD"),
}

public enum class Emirate(public val code: String) {
    ABU_DHABI("AUH"),
    DUBAI("DXB"),
    SHARJAH("SHJ"),
    UMM_AL_QUWAIN("UAQ"),
    FUJAIRAH("FUJ"),
    AJMAN("AJM"),
    RAS_AL_KHAIMAH("RAK"),
}

public enum class CreditNoteReason(public val code: String) {
    A("DL8.61.1.A"),
    B("DL8.61.1.B"),
    C("DL8.61.1.C"),
    D("DL8.61.1.D"),
    E("DL8.61.1.E"),
    VOLUME_DISCOUNT("VD"),
}

public enum class ItemType(public val code: String) {
    GOODS("G"),
    SERVICES("S"),
    BOTH("B"),
}

public data class TransactionType(
    val freeTradeZone: Boolean = false,
    val deemedSupply: Boolean = false,
    val marginScheme: Boolean = false,
    val summaryInvoice: Boolean = false,
    val continuousSupply: Boolean = false,
    val disclosedAgentBilling: Boolean = false,
    val ecommerce: Boolean = false,
    val exports: Boolean = false,
) {
    public fun toFlags(): String = listOf(
        freeTradeZone,
        deemedSupply,
        marginScheme,
        summaryInvoice,
        continuousSupply,
        disclosedAgentBilling,
        ecommerce,
        exports,
    ).joinToString("") { if (it) "1" else "0" }

    public companion object {
        public val STANDARD: TransactionType = TransactionType()

        public fun parse(flags: String): TransactionType? {
            if (!Regex("^[01]{8}$").matches(flags)) return null
            val b = flags.map { it == '1' }
            return TransactionType(b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7])
        }
    }
}

public data class Address(
    val street: String,
    val city: String,
    val emirate: Emirate? = null,
    val countrySubdivision: String? = emirate?.code,
    val countryCode: String = "AE",
    val additionalStreet: String? = null,
    val postalCode: String? = null,
)

public data class Contact(
    val name: String? = null,
    val phone: String? = null,
    val email: String? = null,
)

public data class Party(
    val endpointId: String,
    val endpointScheme: String = "0235",
    val legalName: String,
    val address: Address,
    val vatNumber: String? = null,
    val tinNumber: String? = null,
    val tradeName: String? = null,
    val legalId: String? = null,
    val legalIdType: RegistrationType? = null,
    val legalIdAuthority: String? = null,
    val legalForm: String? = null,
    val contact: Contact? = null,
)

public data class PartyReference(val id: String)

public data class Adjustment(
    val amount: BigDecimal,
    val reason: String? = null,
    val reasonCode: String? = null,
    val percentage: BigDecimal? = null,
    val baseAmount: BigDecimal? = null,
)

public data class DocumentAdjustment(
    val amount: BigDecimal,
    val taxCategory: TaxCategory,
    val taxPercent: BigDecimal? = null,
    val exemptionReasonCode: String? = null,
    val exemptionReason: String? = null,
    val reason: String? = null,
    val reasonCode: String? = null,
    val percentage: BigDecimal? = null,
    val baseAmount: BigDecimal? = null,
)

public data class TaxInfo(
    val category: TaxCategory,
    val percent: BigDecimal? = null,
    val exemptionReasonCode: String? = null,
    val exemptionReason: String? = null,
)

public data class ItemClassification(
    val type: ItemType = ItemType.GOODS,
    val hsCode: String? = null,
    val sacCode: String? = null,
    val goodsOrServicesSubjectToReverseCharge: String? = null,
)

public data class Item(
    val name: String,
    val description: String = name,
    val tax: TaxInfo,
    val classification: ItemClassification? = null,
    val sellersItemId: String? = null,
    val buyersItemId: String? = null,
    val standardItemId: String? = null,
    val standardItemScheme: String = "0160",
    val originCountry: String? = null,
)

public data class Line(
    val id: String,
    val quantity: BigDecimal,
    val unitCode: String = "H87",
    val item: Item,
    val netPrice: BigDecimal,
    val grossPrice: BigDecimal = netPrice,
    val baseQuantity: BigDecimal = BigDecimal.ONE,
    val allowances: List<Adjustment> = emptyList(),
    val charges: List<Adjustment> = emptyList(),
    val note: String? = null,
)

public enum class PaymentMeans(public val code: String, public val label: String) {
    NOT_DEFINED("1", "Instrument Not Defined"),
    CASH("10", "In cash"),
    CREDIT_TRANSFER("30", "Credit transfer"),
    DEBIT_CARD("55", "Debit Card"),
    CREDIT_CARD("54", "Credit Card"),
    CHEQUE("20", "Cheque"),
    BANK_ACCOUNT("42", "Payment to bank account"),
}

public data class PaymentInfo(
    val means: PaymentMeans,
    val accountId: String? = null,
    val accountScheme: String = "IBAN",
    val accountName: String? = null,
    val terms: String? = null,
)

public data class DeliveryInfo(
    val address: Address? = null,
    val incoterms: String? = null,
)

public data class ExchangeRate(
    val sourceCurrency: String,
    val rate: BigDecimal,
    val targetCurrency: String = "AED",
)

public data class Period(val start: LocalDate, val end: LocalDate)

public data class PrecedingInvoice(val id: String, val issueDate: LocalDate? = null)

public data class PintAeDocument(
    val typeCode: DocumentTypeCode = DocumentTypeCode.TAX_INVOICE,
    val transactionType: TransactionType = TransactionType.STANDARD,
    val id: String,
    val uuid: String,
    val issueDate: LocalDate,
    val issueTime: OffsetTime? = null,
    val dueDate: LocalDate? = null,
    val taxPointDate: LocalDate? = null,
    val currency: String = "AED",
    val exchangeRate: ExchangeRate? = null,
    val note: String? = null,
    val buyerReference: String? = null,
    val orderReference: String? = null,
    val salesOrderId: String? = null,
    val period: Period? = null,
    val creditNoteReason: CreditNoteReason? = null,
    val precedingInvoice: PrecedingInvoice? = null,
    val seller: Party,
    val buyer: Party,
    val principal: PartyReference? = null,
    val beneficiary: PartyReference? = null,
    val payment: PaymentInfo? = null,
    val delivery: DeliveryInfo? = null,
    val allowances: List<DocumentAdjustment> = emptyList(),
    val charges: List<DocumentAdjustment> = emptyList(),
    val lines: List<Line>,
    val payableRoundingAmount: BigDecimal? = null,
    val prepaidAmount: BigDecimal? = null,
) {
    val kind: DocumentKind get() = typeCode.kind
}
