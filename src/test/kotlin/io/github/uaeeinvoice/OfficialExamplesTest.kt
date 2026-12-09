package io.github.uaeeinvoice

import org.junit.jupiter.api.Assumptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OfficialExamplesTest {
    private val knownXsdIssues = setOf("Volume-discount-credit-note.xml")

    @Test
    fun officialExamplesValidate() {
        val validator = Support.validator
        Assumptions.assumeTrue(Support.resources != null, "PINT-AE artefacts could not be downloaded (offline)")
        val res = Support.resources!!
        var checked = 0
        val failures = ArrayList<String>()
        for (kind in DocumentKind.entries) {
            for (p in res.examples(kind)) {
                if (p.fileName.toString() in knownXsdIssues) continue
                val r = validator.validate(p)
                checked++
                if (!r.isValid) failures += "${p.fileName}: ${r.errors.map { it.ruleId }}"
            }
        }
        assertTrue(checked >= 25, "expected at least 25 official examples, found $checked")
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun knownOfficialExampleWithXsdOrderingErrorIsReported() {
        Assumptions.assumeTrue(Support.resources != null, "PINT-AE artefacts could not be downloaded (offline)")
        val res = Support.resources!!
        val p = res.examples(DocumentKind.CREDIT_NOTE).first { it.fileName.toString() in knownXsdIssues }
        val r = Support.validator.validate(p)
        assertEquals(setOf("UBL-XSD"), Support.ruleIds(r))
    }

    @Test
    fun skippedWhenOffline() {
        Assumptions.assumeTrue(Support.resources != null)
    }
}
