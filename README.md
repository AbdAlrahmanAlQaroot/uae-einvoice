# uae-einvoice

[![Maven Central](https://img.shields.io/maven-central/v/io.github.abdalrahmanalqaroot/uae-einvoice)](https://central.sonatype.com/artifact/io.github.abdalrahmanalqaroot/uae-einvoice)

Kotlin/JVM library and CLI to build and validate UAE e-invoices in the Peppol PINT-AE format (UBL 2.1 Invoice and CreditNote), using the official PINT-AE Schematron. For teams preparing documents for their Accredited Service Provider (ASP). Unofficial: it does not submit anything to the FTA or Peppol, and a pass here does not guarantee acceptance.

CLI: build with `./gradlew :uae-einvoice-cli:installDist`, then `uae-einvoice validate invoice.xml`. Requires JDK 21. Status: early (0.1.0), the API may change.

## What it does

- Typed model and UBL 2.1 XML builder for PINT-AE Invoice and CreditNote, fixed profile `urn:peppol:pint:billing-1@ae-1` with business process `urn:peppol:bis:billing`.
- Computes line amounts, VAT breakdown, document totals and, for non-AED documents, the AED tax total and the `aedtotal-incl-vat` reference the rules ask for.
- Tax categories S, E, O, AE, Z and N, transaction-type flags (free trade zone, deemed supply, margin scheme, summary, continuous supply, disclosed agent, e-commerce, exports), credit note reason codes, seller TIN, goods (HS) and services (SAC) classification, document and line allowances and charges.
- Validation: UBL 2.1 XSD, then the official PINT-AE Schematron (both the PINT UBL rules and the AE jurisdiction rules) run with Saxon-HE. Findings carry rule id, severity, location and message.
- Receive and validate: parse an incoming document, validate it and get a typed summary.
- CLI: `validate`, `receive`, `sample`, `fetch`.

## Not covered

- Self-billing documents (`urn:peppol:pint:selfbilling-1@ae-1`).
- Tax Data Document submission (the corner 5 report to the FTA): the public format was not confirmed from an official page, so it is not implemented.
- Oman, penalties logic, recipient inbox, signing, transport (Peppol AS4), PDF.
- Any ASP functionality.

## Official artefacts and licence

The PINT-AE Schematron, XSLT, code lists and examples are published by OpenPeppol at https://docs.peppol.eu/poac/ae/pint-ae/ as `resources.zip`. The page carries no licence. The BIS document inside the zip states that the copyright of PINT is owned by OpenPEPPOL and its members and that the document "may not be modified, re-distribute, sold or repackaged in any other way without the prior consent of OpenPEPPOL AISBL". For that reason none of these files are bundled in this repository or in the jar.

Instead the library downloads `resources.zip` on first use into a cache (`~/.cache/uae-einvoice`, or `UAE_EINVOICE_CACHE`) and checks it against a pinned SHA-256 (`PintAeResources.PINT_AE_1_0_4_SHA256`, PINT-AE Billing 1.0.4). If the checksum differs, nothing is extracted and `ChecksumMismatchException` is thrown. You can also point the library at a zip or an extracted directory you obtained yourself (`PintAeResources.fromPath`, optionally with an expected checksum).

The UBL 2.1 XSDs, the CCTS and XML Signature schema modules come from the Apache-2.0 `ph-ubl21`, `ph-xsds-ccts-cct-schemamodule` and `ph-xsds-xmldsig` artefacts as dependencies.

The code in this repository is Apache-2.0.

## Mandate dates

From the Ministry of Finance UAE Electronic Invoicing Guidelines, version V 2.1 dated 25 November 2026, section 8 (the current file at the MoF page, https://mof.gov.ae/en/about-us/initiatives/einvoicing/): the pilot starts on 1 July 2026 and voluntary e-invoicing is open to everyone from 1 July 2026. Persons with revenue of AED 50,000,000 or more appoint an ASP by 30 October 2026 and implement e-invoicing by 1 January 2027; persons below that threshold appoint an ASP by 31 March 2027 and go live on 1 July 2027; government entities appoint an ASP by 31 March 2027 and go live on 1 October 2027. Source: https://mof.gov.ae/wp-content/uploads/2026/10/UAE-Electronic-Invoicing-Guidelines_En.pdf (version V 2.1, 25 November 2026, checked on 10 December 2026). The MoF may publish later versions; confirm dates with the MoF and your ASP.

## Install

Available on Maven Central as `io.github.abdalrahmanalqaroot:uae-einvoice:0.1.0`.

Gradle (Kotlin DSL):

```kotlin
dependencies {
    implementation("io.github.abdalrahmanalqaroot:uae-einvoice:0.1.0")
}
```

Maven:

```xml
<dependency>
  <groupId>io.github.abdalrahmanalqaroot</groupId>
  <artifactId>uae-einvoice</artifactId>
  <version>0.1.0</version>
</dependency>
```

Or build from source:

```
git clone https://github.com/AbdAlrahmanAlQaroot/uae-einvoice.git
cd uae-einvoice
./gradlew build
```

## Library

```kotlin
val doc = Samples.standardInvoice().copy(id = "INV-1001")
val xml = UblWriter.write(doc)

val resources = PintAeResources.download()
val validator = PintAeValidator(resources)
val report = validator.validate(xml)
report.findings.forEach { println("${it.severity} ${it.ruleId} ${it.location}: ${it.message}") }

val received = PintAeReceiver(validator).receive(xml)
println(received.summary?.payableAmount)
```

Building a document from scratch uses `PintAeDocument`, `Party`, `Line`, `Item`, `TaxInfo` and the related data classes in `io.github.uaeeinvoice`.

## CLI

```
./gradlew :uae-einvoice-cli:installDist
uae-einvoice-cli/build/install/uae-einvoice/bin/uae-einvoice validate invoice.xml
uae-einvoice-cli/build/install/uae-einvoice/bin/uae-einvoice receive invoice.xml --json
uae-einvoice-cli/build/install/uae-einvoice/bin/uae-einvoice sample credit-note -o credit-note.xml
uae-einvoice-cli/build/install/uae-einvoice/bin/uae-einvoice fetch
```

Options: `--resources <zip|dir>`, `--sha256 <hex>` (verifies a `--resources` zip, or the downloaded zip when no `--resources` is given; a mismatch exits 2 and nothing is extracted), `--cache <dir>`, `--json`. Exit code 0 valid, 1 findings, 2 usage or runtime error. Requires JDK 21.

## Validation notes

- Validation is as strong as the official Schematron. Where a rule is masked or missing there, this library does not add to it.
- Rule `ibr-128-ae` (country subdivision must be AUH, DXB, SHJ, UAQ, FUJ, AJM or RAK) never fires for the Seller and Buyer postal addresses, so a value such as `XXX` there is accepted. Cause, in the official Schematron `PINT-jurisdiction-aligned-rules.sch`: the rule has context `cac:PostalAddress`, but the same pattern first declares more specific rules for `cac:AccountingCustomerParty/cac:Party/cac:PostalAddress` (ibr-144-ae) and `cac:AccountingSupplierParty/cac:Party/cac:PostalAddress` (ibr-143-ae). Schematron evaluates only the first matching rule per node in a pattern; in the compiled XSLT the specific templates have higher priority and only apply templates to child elements. The generic rule therefore only reaches other postal addresses. This validator runs the official rules unmodified, so the behaviour is kept.
- At least one official example (`Volume-discount-credit-note.xml`) fails UBL XSD validation because of element order; the Schematron accepts it.
- The sample data in `Samples` is synthetic.

## Build

```
./gradlew build
```

Gradle 8.14.3 wrapper, Kotlin 2.2.21, JDK 21 toolchain.

## FAQ

### How do I generate a UAE e-invoice (PINT-AE XML) in Kotlin?
Build a `PintAeDocument` (or start from `Samples.standardInvoice()`) and call `UblWriter.write(doc)` to get UBL 2.1 XML with the profile `urn:peppol:pint:billing-1@ae-1`. See the Library section.

### How do I validate a PINT-AE invoice against the official Schematron on the JVM?
Create `PintAeValidator(PintAeResources.download())` and call `validate(xml)`, or run `uae-einvoice validate invoice.xml` from the CLI. It runs the UBL 2.1 XSD and then the official PINT-AE Schematron with Saxon-HE, and each finding has a rule id, severity, location and message.

### Is there a Kotlin or Java library for UAE e-invoicing?
Yes, this one: a Kotlin/JVM library and CLI on Maven Central as `io.github.abdalrahmanalqaroot:uae-einvoice:0.1.0`, requiring JDK 21. It is early (0.1.0) and the API may change.

### Does it submit invoices to the FTA or Peppol, or replace an ASP?
No. It is unofficial, does not submit anything to the FTA or Peppol, and has no ASP functionality, so a pass here does not guarantee acceptance. It is meant for teams preparing documents for their Accredited Service Provider.

### Does it support credit notes, self-billing and other PINT-AE document types?
It supports Invoice and CreditNote, with credit note reason codes. Self-billing documents (`urn:peppol:pint:selfbilling-1@ae-1`) are not covered, nor is Tax Data Document submission, signing, Peppol AS4 transport or PDF.

### Where do the PINT-AE Schematron files come from?
They are published by OpenPeppol and are not bundled in this repository or the jar. The library downloads `resources.zip` on first use into `~/.cache/uae-einvoice` and checks it against a pinned SHA-256, or you can point it at your own copy with `PintAeResources.fromPath`.

## Licence

Apache-2.0, see `LICENSE`. The official PINT-AE artefacts are not covered by this licence and are not part of this repository.
