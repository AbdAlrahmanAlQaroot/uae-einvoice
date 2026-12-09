package io.github.uaeeinvoice

import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetTime
import java.time.ZoneOffset
import java.util.UUID

public object Samples {
    private val seller = Party(
        endpointId = "1357902468",
        legalName = "Example Trading LLC",
        tradeName = "Example Trading",
        address = Address(street = "Street 1", city = "Dubai", emirate = Emirate.DUBAI),
        vatNumber = "135790246801003",
        legalId = "100000000000001",
        legalIdType = RegistrationType.TRADE_LICENSE,
        legalIdAuthority = "Dubai Economy and Tourism",
        contact = Contact(name = "Accounts", email = "accounts@example.invalid"),
    )

    private val buyer = Party(
        endpointId = "1345678901",
        legalName = "Sample Buyer FZE",
        address = Address(street = "Street 2", city = "Abu Dhabi", emirate = Emirate.ABU_DHABI),
        vatNumber = "134567890123003",
        legalId = "100000000000002",
        legalIdType = RegistrationType.TRADE_LICENSE,
        legalIdAuthority = "Department of Economic Development",
    )

    public fun standardInvoice(): PintAeDocument = PintAeDocument(
        id = "INV-0001",
        uuid = UUID.randomUUID().toString(),
        issueDate = LocalDate.of(2026, 12, 1),
        issueTime = OffsetTime.of(9, 30, 0, 0, ZoneOffset.ofHours(4)),
        dueDate = LocalDate.of(2026, 12, 31),
        seller = seller,
        buyer = buyer,
        payment = PaymentInfo(PaymentMeans.CREDIT_TRANSFER, accountId = "AE070331234567890123456", accountName = "Operating account", terms = "Net 30"),
        lines = listOf(
            Line(
                id = "1",
                quantity = BigDecimal("10"),
                unitCode = "H87",
                item = Item(
                    name = "Widget",
                    description = "Widget, standard size",
                    tax = TaxInfo(TaxCategory.STANDARD_RATED, BigDecimal("5")),
                    classification = ItemClassification(ItemType.GOODS, hsCode = "84713000"),
                ),
                netPrice = BigDecimal("25.00"),
            ),
            Line(
                id = "2",
                quantity = BigDecimal("2"),
                unitCode = "HUR",
                item = Item(
                    name = "Installation",
                    description = "Installation labour",
                    tax = TaxInfo(TaxCategory.STANDARD_RATED, BigDecimal("5")),
                    classification = ItemClassification(ItemType.SERVICES, sacCode = "995411"),
                ),
                netPrice = BigDecimal("120.00"),
                grossPrice = BigDecimal("130.00"),
            ),
        ),
    )

    public fun creditNote(): PintAeDocument = standardInvoice().copy(
        typeCode = DocumentTypeCode.TAX_CREDIT_NOTE,
        id = "CN-0001",
        uuid = UUID.randomUUID().toString(),
        issueDate = LocalDate.of(2026, 12, 15),
        dueDate = null,
        creditNoteReason = CreditNoteReason.A,
        precedingInvoice = PrecedingInvoice("INV-0001", LocalDate.of(2026, 12, 1)),
        payment = null,
        lines = listOf(standardInvoice().lines.first().copy(quantity = BigDecimal("2"))),
    )
}
