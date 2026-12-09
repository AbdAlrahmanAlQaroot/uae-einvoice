package io.github.uaeeinvoice

import net.sf.saxon.s9api.Processor
import net.sf.saxon.s9api.QName
import net.sf.saxon.s9api.XdmDestination
import net.sf.saxon.s9api.XdmNode
import net.sf.saxon.s9api.XsltExecutable
import org.w3c.dom.Document
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.Schema
import javax.xml.validation.SchemaFactory

public enum class Severity { FATAL, ERROR, WARNING }

public enum class FindingSource { XML, XSD, SCHEMATRON }

public data class Finding(
    val ruleId: String,
    val severity: Severity,
    val location: String,
    val message: String,
    val source: FindingSource,
)

public data class ValidationReport(
    val kind: DocumentKind?,
    val findings: List<Finding>,
) {
    public val errors: List<Finding> get() = findings.filter { it.severity != Severity.WARNING }
    public val warnings: List<Finding> get() = findings.filter { it.severity == Severity.WARNING }
    public val isValid: Boolean get() = kind != null && errors.isEmpty()
}

public class PintAeValidator(private val resources: PintAeResources) {
    private val processor = Processor(false)
    private val executables = ConcurrentHashMap<Path, XsltExecutable>()
    private val schemas = ConcurrentHashMap<DocumentKind, Schema>()

    public fun validate(path: Path): ValidationReport = validate(Files.readAllBytes(path))

    public fun validate(xml: String): ValidationReport = validate(xml.toByteArray(Charsets.UTF_8))

    public fun validate(xml: ByteArray): ValidationReport {
        val dom = try {
            parse(xml)
        } catch (e: SAXParseException) {
            return ValidationReport(null, listOf(Finding("XML-PARSE", Severity.FATAL, "line ${e.lineNumber}, column ${e.columnNumber}", e.message ?: "Not well-formed XML", FindingSource.XML)))
        } catch (e: SAXException) {
            return ValidationReport(null, listOf(Finding("XML-PARSE", Severity.FATAL, "", e.message ?: "Not well-formed XML", FindingSource.XML)))
        }
        val kind = detectKind(dom)
            ?: return ValidationReport(
                null,
                listOf(
                    Finding(
                        "XML-ROOT",
                        Severity.FATAL,
                        "/",
                        "Root element must be Invoice (${DocumentKind.INVOICE.namespace}) or CreditNote (${DocumentKind.CREDIT_NOTE.namespace})",
                        FindingSource.XML,
                    ),
                ),
            )
        val findings = ArrayList<Finding>()
        findings += validateXsd(xml, kind)
        findings += validateSchematron(dom, kind)
        return ValidationReport(kind, findings)
    }

    private fun validateXsd(xml: ByteArray, kind: DocumentKind): List<Finding> {
        val out = ArrayList<Finding>()
        val handler = object : ErrorHandler {
            override fun warning(e: SAXParseException) {
                out += xsdFinding(e, Severity.WARNING)
            }

            override fun error(e: SAXParseException) {
                out += xsdFinding(e, Severity.ERROR)
            }

            override fun fatalError(e: SAXParseException) {
                out += xsdFinding(e, Severity.FATAL)
            }
        }
        try {
            val validator = schema(kind).newValidator()
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
            validator.errorHandler = handler
            validator.validate(StreamSource(ByteArrayInputStream(xml)))
        } catch (e: SAXParseException) {
            if (out.none { it.severity == Severity.FATAL }) out += xsdFinding(e, Severity.FATAL)
        } catch (e: SAXException) {
            out += Finding("XSD-ERROR", Severity.FATAL, "", e.message ?: "XSD validation failed", FindingSource.XSD)
        }
        return out
    }

    private fun xsdFinding(e: SAXParseException, severity: Severity): Finding =
        Finding("UBL-XSD", severity, "line ${e.lineNumber}, column ${e.columnNumber}", e.message ?: "", FindingSource.XSD)

    private fun schema(kind: DocumentKind): Schema = schemas.computeIfAbsent(kind) {
        val name = if (kind == DocumentKind.INVOICE) "UBL-Invoice-2.1.xsd" else "UBL-CreditNote-2.1.xsd"
        val url = PintAeValidator::class.java.classLoader.getResource("external/schemas/ubl21/maindoc/$name")
            ?: error("UBL 2.1 schema $name not found on the classpath")
        val factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "jar:file,file")
        val ccts = PintAeValidator::class.java.classLoader.getResource("schemas/CCTS_CCT_SchemaModule.xsd")
            ?: error("CCTS schema module not found on the classpath")
        val dsig = PintAeValidator::class.java.classLoader.getResource("schemas/xmldsig-core-schema.xsd")
            ?: error("XML signature schema not found on the classpath")
        factory.newSchema(
            arrayOf(
                StreamSource(ccts.openStream(), ccts.toExternalForm()),
                StreamSource(dsig.openStream(), dsig.toExternalForm()),
                StreamSource(url.openStream(), url.toExternalForm()),
            ),
        )
    }

    private fun validateSchematron(dom: Document, kind: DocumentKind): List<Finding> {
        val findings = ArrayList<Finding>()
        val seen = HashSet<Triple<String, String, String>>()
        for (xslt in resources.schematronXslt(kind)) {
            try {
                val exec = executables.computeIfAbsent(xslt) {
                    val compiler = processor.newXsltCompiler()
                    compiler.setErrorReporter { }
                    compiler.compile(StreamSource(it.toFile()))
                }
                val input = processor.newDocumentBuilder().build(DOMSource(dom))
                val dest = XdmDestination()
                val transformer = exec.load30()
                transformer.applyTemplates(input, dest)
                for (f in readSvrl(dest.xdmNode)) {
                    if (seen.add(Triple(f.ruleId, f.location, f.message))) findings += f
                }
            } catch (e: Exception) {
                findings += Finding("SCHEMATRON-ERROR", Severity.FATAL, xslt.fileName.toString(), e.message ?: e.javaClass.simpleName, FindingSource.SCHEMATRON)
            }
        }
        return findings
    }

    private fun readSvrl(root: XdmNode): List<Finding> {
        val xp = processor.newXPathCompiler()
        xp.declareNamespace("svrl", SVRL)
        val nodes = xp.evaluate("//svrl:failed-assert | //svrl:successful-report", root)
        val out = ArrayList<Finding>()
        for (item in nodes) {
            val n = item as XdmNode
            val id = n.getAttributeValue(QName("id")) ?: ""
            val flag = n.getAttributeValue(QName("flag"))?.lowercase()
            val severity = when (flag) {
                "warning", "info" -> Severity.WARNING
                "fatal" -> Severity.FATAL
                else -> Severity.ERROR
            }
            val location = tidyLocation(n.getAttributeValue(QName("location")) ?: "")
            val text = xp.evaluateSingle("normalize-space(string(svrl:text))", n).toString()
            out += Finding(id, severity, location, stripRuleIdPrefix(text, id), FindingSource.SCHEMATRON)
        }
        return out
    }

    private fun tidyLocation(raw: String): String =
        raw.replace(Regex("\\[namespace-uri\\(\\)='[^']*'\\]"), "").replace("*:", "").replace("[1]", "")

    private fun stripRuleIdPrefix(text: String, id: String): String {
        val prefix = "[$id]-"
        return if (text.startsWith(prefix, ignoreCase = true)) text.substring(prefix.length).trim() else text
    }

    internal companion object {
        const val SVRL: String = "http://purl.oclc.org/dsdl/svrl"

        fun parse(xml: ByteArray): Document {
            val f = DocumentBuilderFactory.newInstance()
            f.isNamespaceAware = true
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            f.isXIncludeAware = false
            f.isExpandEntityReferences = false
            val b = f.newDocumentBuilder()
            b.setErrorHandler(org.xml.sax.helpers.DefaultHandler())
            return b.parse(InputSource(ByteArrayInputStream(xml)))
        }

        fun detectKind(dom: Document): DocumentKind? {
            val root = dom.documentElement ?: return null
            return DocumentKind.entries.firstOrNull { it.rootElement == root.localName && it.namespace == root.namespaceURI }
        }
    }
}
