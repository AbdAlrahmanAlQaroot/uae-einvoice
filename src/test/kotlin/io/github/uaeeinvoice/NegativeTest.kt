package io.github.uaeeinvoice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NegativeTest {
    private val invoice = UblWriter.write(Samples.standardInvoice())
    private val creditNote = UblWriter.write(Samples.creditNote())

    private fun expectRule(xml: String, rule: String) {
        val r = Support.validator.validate(xml)
        assertFalse(r.isValid, "mutated document should be invalid")
        assertTrue(rule in Support.ruleIds(r), "expected $rule, got ${r.findings.map { it.ruleId }}")
    }

    private fun mutate(xml: String, from: String, to: String): String {
        assertTrue(xml.contains(from), "mutation target missing: $from")
        return xml.replace(from, to)
    }

    @Test
    fun cleanDocumentsAreValid() {
        assertTrue(Support.validator.validate(invoice).isValid)
        assertTrue(Support.validator.validate(creditNote).isValid)
    }

    @Test
    fun wrongCustomisationId() = expectRule(mutate(invoice, "urn:peppol:pint:billing-1@ae-1", "urn:wrong"), "aligned-ibrp-001-ae")

    @Test
    fun badSellerTrn() = expectRule(mutate(invoice, "135790246801003", "135790246801004"), "ibr-132-ae")

    @Test
    fun missingSellerCountrySubdivision() = expectRule(invoice.replace(Regex("\\s*<cbc:CountrySubentity>DXB</cbc:CountrySubentity>"), ""), "ibr-143-ae")

    @Test
    fun missingUuid() = expectRule(invoice.replace(Regex("\\s*<cbc:UUID>[^<]*</cbc:UUID>"), ""), "ibr-193-ae")

    @Test
    fun missingDueDate() = expectRule(invoice.replace(Regex("\\s*<cbc:DueDate>[^<]*</cbc:DueDate>"), ""), "ibr-127-ae")

    @Test
    fun missingCreditNoteReason() =
        expectRule(creditNote.replace(Regex("\\s*<cac:DiscrepancyResponse>.*?</cac:DiscrepancyResponse>", RegexOption.DOT_MATCHES_ALL), ""), "ibr-158-ae")

    @Test
    fun tamperedLineAmount() = expectRule(mutate(invoice, "<cbc:LineExtensionAmount currencyID=\"AED\">250.00<", "<cbc:LineExtensionAmount currencyID=\"AED\">251.00<"), "ibr-147-ae")

    @Test
    fun tamperedVatAmount() {
        val r = Support.validator.validate(mutate(invoice, "<cbc:TaxAmount currencyID=\"AED\">24.50</cbc:TaxAmount>\n    <cbc:TaxIncludedIndicator>", "<cbc:TaxAmount currencyID=\"AED\">30.00</cbc:TaxAmount>\n    <cbc:TaxIncludedIndicator>"))
        assertFalse(r.isValid)
    }

    @Test
    fun subtotalTaxMismatch() = expectRule(mutate(invoice, "<cbc:TaxAmount currencyID=\"AED\">24.50</cbc:TaxAmount>\n      <cac:TaxCategory>", "<cbc:TaxAmount currencyID=\"AED\">20.00</cbc:TaxAmount>\n      <cac:TaxCategory>"), "aligned-ibrp-s-09")

    @Test
    fun missingSupplierTrnTriggersIbr134() =
        expectRule(invoice.replace(Regex("\\s*<cac:PartyTaxScheme>\\s*<cbc:CompanyID>135790246801003</cbc:CompanyID>.*?</cac:PartyTaxScheme>", RegexOption.DOT_MATCHES_ALL), ""), "ibr-134-ae")

    @Test
    fun unknownElementFailsXsd() {
        val r = Support.validator.validate(mutate(invoice, "<cbc:DocumentCurrencyCode>", "<cbc:Bogus>x</cbc:Bogus><cbc:DocumentCurrencyCode>"))
        assertFalse(r.isValid)
        assertTrue("UBL-XSD" in Support.ruleIds(r))
    }

    @Test
    fun notWellFormed() {
        val r = Support.validator.validate("<Invoice")
        assertEquals(setOf("XML-PARSE"), Support.ruleIds(r))
        assertFalse(r.isValid)
    }

    @Test
    fun wrongRootElement() {
        val r = Support.validator.validate("<Foo xmlns=\"urn:x\"/>")
        assertEquals(setOf("XML-ROOT"), Support.ruleIds(r))
    }

    @Test
    fun doctypeIsRejected() {
        val r = Support.validator.validate("<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/hosts\">]><x>&e;</x>")
        assertEquals(setOf("XML-PARSE"), Support.ruleIds(r))
    }

    @Test
    fun findingsCarryLocationAndMessage() {
        val r = Support.validator.validate(mutate(invoice, "135790246801003", "135790246801004"))
        val f = r.findings.first { it.ruleId == "ibr-132-ae" }
        assertEquals(Severity.FATAL, f.severity)
        assertEquals(FindingSource.SCHEMATRON, f.source)
        assertTrue(f.location.startsWith("/Invoice/AccountingSupplierParty"))
        assertTrue(f.message.contains("15 digits"))
    }
}
