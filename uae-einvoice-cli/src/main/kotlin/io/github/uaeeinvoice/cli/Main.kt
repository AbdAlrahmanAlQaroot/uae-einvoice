package io.github.uaeeinvoice.cli

import io.github.uaeeinvoice.DocumentSummary
import io.github.uaeeinvoice.Finding
import io.github.uaeeinvoice.PintAeReceiver
import io.github.uaeeinvoice.PintAeResources
import io.github.uaeeinvoice.PintAeValidator
import io.github.uaeeinvoice.Samples
import io.github.uaeeinvoice.UblWriter
import io.github.uaeeinvoice.ValidationReport
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.system.exitProcess

private const val USAGE = """uae-einvoice: UAE PINT-AE e-invoice tooling (unofficial, not an Accredited Service Provider)

Usage:
  uae-einvoice validate <file> [options]    validate an Invoice or CreditNote XML file
  uae-einvoice receive <file> [options]     validate and print a typed summary
  uae-einvoice sample [invoice|credit-note] [-o <file>]
  uae-einvoice fetch [options]              download and cache the official PINT-AE artefacts

Options:
  --resources <zip|dir>   use a user-supplied PINT-AE resources zip or extracted directory
  --sha256 <hex>          require this SHA-256 for the resources zip (user-supplied or downloaded)
  --cache <dir>           cache directory (default ~/.cache/uae-einvoice or UAE_EINVOICE_CACHE)
  --json                  machine-readable output

Exit codes: 0 valid, 1 findings, 2 usage or runtime error"""

private class Options(
    val positional: List<String>,
    val resources: String?,
    val sha256: String?,
    val cache: String?,
    val json: Boolean,
    val output: String?,
)

private fun parse(args: List<String>): Options {
    val positional = ArrayList<String>()
    var resources: String? = null
    var sha: String? = null
    var cache: String? = null
    var json = false
    var output: String? = null
    var i = 0
    while (i < args.size) {
        when (val a = args[i]) {
            "--resources" -> resources = args.getOrNull(++i) ?: fail("--resources needs a value")
            "--sha256" -> sha = args.getOrNull(++i) ?: fail("--sha256 needs a value")
            "--cache" -> cache = args.getOrNull(++i) ?: fail("--cache needs a value")
            "-o", "--output" -> output = args.getOrNull(++i) ?: fail("-o needs a value")
            "--json" -> json = true
            else -> if (a.startsWith("--")) fail("Unknown option $a") else positional += a
        }
        i++
    }
    return Options(positional, resources, sha, cache, json, output)
}

private fun fail(msg: String): Nothing {
    System.err.println(msg)
    exitProcess(2)
}

private fun resolveResources(o: Options): PintAeResources {
    val envPath = System.getenv("UAE_EINVOICE_RESOURCES")
    val path = o.resources ?: envPath
    if (path != null) return PintAeResources.fromPath(Paths.get(path), o.sha256)
    val cache = o.cache?.let { Paths.get(it) } ?: PintAeResources.defaultCacheDirectory()
    if (o.sha256 != null) return PintAeResources.download(cache, expectedSha256 = o.sha256)
    return PintAeResources.download(cache)
}

private fun jsonString(s: String): String {
    val sb = StringBuilder("\"")
    for (c in s) {
        when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c.code < 0x20 -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
    }
    return sb.append('"').toString()
}

private fun findingJson(f: Finding): String =
    "{\"rule\":${jsonString(f.ruleId)},\"severity\":${jsonString(f.severity.name)},\"location\":${jsonString(f.location)},\"message\":${jsonString(f.message)},\"source\":${jsonString(f.source.name)}}"

private fun summaryJson(s: DocumentSummary): String {
    fun opt(v: Any?): String = if (v == null) "null" else jsonString(v.toString())
    return "{\"kind\":${opt(s.kind)},\"typeCode\":${opt(s.typeCode)},\"id\":${opt(s.id)},\"uuid\":${opt(s.uuid)}," +
        "\"issueDate\":${opt(s.issueDate)},\"currency\":${opt(s.currency)},\"transactionType\":${opt(s.transactionTypeFlags)}," +
        "\"seller\":${opt(s.seller?.name)},\"sellerVat\":${opt(s.seller?.vatNumber)},\"buyer\":${opt(s.buyer?.name)}," +
        "\"buyerVat\":${opt(s.buyer?.vatNumber)},\"lines\":${s.lineCount},\"lineExtension\":${opt(s.lineExtensionAmount)}," +
        "\"tax\":${opt(s.taxAmount)},\"taxInclusive\":${opt(s.taxInclusiveAmount)},\"payable\":${opt(s.payableAmount)}}"
}

private fun printReport(report: ValidationReport, summary: DocumentSummary?, json: Boolean) {
    if (json) {
        println(
            "{\"valid\":${report.isValid},\"kind\":${report.kind?.let { jsonString(it.name) } ?: "null"}," +
                "\"summary\":${summary?.let { summaryJson(it) } ?: "null"}," +
                "\"findings\":[${report.findings.joinToString(",") { findingJson(it) }}]}",
        )
        return
    }
    summary?.let {
        println("${it.kind} ${it.id} (type ${it.typeCode}, ${it.currency}) issued ${it.issueDate}")
        println("  seller: ${it.seller?.name} VAT ${it.seller?.vatNumber ?: "-"}")
        println("  buyer:  ${it.buyer?.name} VAT ${it.buyer?.vatNumber ?: "-"}")
        println("  lines: ${it.lineCount}, excl. tax ${it.taxExclusiveAmount}, tax ${it.taxAmount}, incl. tax ${it.taxInclusiveAmount}, payable ${it.payableAmount}")
    }
    for (f in report.findings) {
        println("${f.severity} ${f.ruleId} [${f.source}] ${f.message}")
        if (f.location.isNotEmpty()) println("    at ${f.location}")
    }
    println(if (report.isValid) "VALID (${report.warnings.size} warnings)" else "INVALID (${report.errors.size} errors, ${report.warnings.size} warnings)")
}

public fun main(args: Array<String>) {
    if (args.isEmpty() || args[0] in setOf("-h", "--help", "help")) {
        println(USAGE)
        exitProcess(if (args.isEmpty()) 2 else 0)
    }
    val command = args[0]
    val o = parse(args.drop(1))
    try {
        when (command) {
            "validate", "receive" -> {
                val file = o.positional.firstOrNull() ?: fail("Missing <file>")
                val path: Path = Paths.get(file)
                if (!Files.isRegularFile(path)) fail("Not a file: $file")
                val validator = PintAeValidator(resolveResources(o))
                if (command == "validate") {
                    val r = validator.validate(path)
                    printReport(r, null, o.json)
                    exitProcess(if (r.isValid) 0 else 1)
                } else {
                    val r = PintAeReceiver(validator).receive(path)
                    printReport(r.report, r.summary, o.json)
                    exitProcess(if (r.report.isValid) 0 else 1)
                }
            }
            "sample" -> {
                val doc = when (o.positional.firstOrNull() ?: "invoice") {
                    "invoice" -> Samples.standardInvoice()
                    "credit-note" -> Samples.creditNote()
                    else -> fail("Sample type must be invoice or credit-note")
                }
                val xml = UblWriter.write(doc)
                if (o.output != null) Files.writeString(Paths.get(o.output), xml) else print(xml)
            }
            "fetch" -> {
                val r = resolveResources(o)
                println("PINT-AE artefacts ready at ${r.directory}")
                println("sha256 ${r.sha256 ?: "not computed (directory)"}")
            }
            else -> fail("Unknown command $command\n$USAGE")
        }
    } catch (e: io.github.uaeeinvoice.ChecksumMismatchException) {
        System.err.println("Refusing to use artefacts: ${e.message}")
        exitProcess(2)
    } catch (e: Exception) {
        System.err.println("Error: ${e.message}")
        exitProcess(2)
    }
}
