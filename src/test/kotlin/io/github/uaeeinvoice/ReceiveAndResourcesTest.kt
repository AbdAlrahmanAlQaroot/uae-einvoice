package io.github.uaeeinvoice

import org.junit.jupiter.api.Assumptions
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReceiveAndResourcesTest {
    @Test
    fun receiveReturnsSummary() {
        val doc = Samples.standardInvoice()
        val received = PintAeReceiver(Support.validator).receive(UblWriter.write(doc))
        assertTrue(received.report.isValid)
        val s = assertNotNull(received.summary)
        assertEquals(DocumentKind.INVOICE, s.kind)
        assertEquals("INV-0001", s.id)
        assertEquals("380", s.typeCode)
        assertEquals("AED", s.currency)
        assertEquals(2, s.lineCount)
        assertEquals("135790246801003", s.seller?.vatNumber)
        assertEquals("Sample Buyer FZE", s.buyer?.name)
        assertEquals(Support.bd("514.50"), s.payableAmount)
        assertEquals(1, s.taxBreakdown.size)
        assertEquals("S", s.taxBreakdown[0].categoryCode)
        assertEquals(TransactionType.STANDARD, s.transactionType)
    }

    @Test
    fun receiveCreditNote() {
        val received = PintAeReceiver(Support.validator).receive(UblWriter.write(Samples.creditNote()))
        val s = assertNotNull(received.summary)
        assertEquals(DocumentKind.CREDIT_NOTE, s.kind)
        assertEquals("DL8.61.1.A", s.creditNoteReasonCode)
        assertEquals("INV-0001", s.precedingInvoiceId)
    }

    @Test
    fun receiveOfGarbageHasNoSummary() {
        val received = PintAeReceiver(Support.validator).receive("not xml")
        assertFalse(received.report.isValid)
        assertNull(received.summary)
    }

    @Test
    fun userSuppliedZipWithWrongChecksumFailsClosed() {
        Assumptions.assumeTrue(Support.resources != null)
        val dir = Files.createTempDirectory("uae-einvoice-test")
        val zip = dir.resolve("resources.zip")
        val bytes = java.net.URI.create(PintAeResources.PINT_AE_1_0_4_URL).toURL().openStream().use { it.readBytes() }
        Files.write(zip, bytes + byteArrayOf(0))
        val ex = assertFailsWith<ChecksumMismatchException> {
            PintAeResources.fromPath(zip, PintAeResources.PINT_AE_1_0_4_SHA256)
        }
        assertEquals(PintAeResources.PINT_AE_1_0_4_SHA256, ex.expected)
    }

    @Test
    fun downloadWithWrongPinFailsClosedAndCachesNothing() {
        Assumptions.assumeTrue(Support.resources != null)
        val cache = Files.createTempDirectory("uae-einvoice-cache")
        val wrong = "0".repeat(64)
        assertFailsWith<ChecksumMismatchException> { PintAeResources.download(cache, expectedSha256 = wrong) }
        assertFalse(Files.exists(cache.resolve("extracted").resolve(wrong)))
    }

    @Test
    fun downloadedArtefactsMatchPin() {
        Assumptions.assumeTrue(Support.resources != null)
        assertEquals(PintAeResources.PINT_AE_1_0_4_SHA256, Support.resources!!.sha256)
    }

    @Test
    fun validatorWorksOnExtractedDirectory() {
        Assumptions.assumeTrue(Support.resources != null)
        val viaDir = PintAeResources.fromPath(Support.resources!!.directory)
        assertTrue(PintAeValidator(viaDir).validate(UblWriter.write(Samples.standardInvoice())).isValid)
    }
}
