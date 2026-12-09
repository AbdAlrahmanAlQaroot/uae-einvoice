package io.github.uaeeinvoice

import org.junit.jupiter.api.Assumptions
import java.math.BigDecimal

object Support {
    val resources: PintAeResources? by lazy {
        try {
            PintAeResources.download()
        } catch (e: java.io.IOException) {
            if (e is ChecksumMismatchException) throw e
            null
        }
    }

    val validator: PintAeValidator by lazy {
        Assumptions.assumeTrue(resources != null, "PINT-AE artefacts could not be downloaded (offline)")
        PintAeValidator(resources!!)
    }

    fun bd(s: String) = BigDecimal(s)

    fun ruleIds(r: ValidationReport): Set<String> = r.findings.map { it.ruleId }.toSet()
}
