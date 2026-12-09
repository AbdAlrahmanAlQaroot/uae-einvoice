# uae-einvoice

Kotlin/JVM library and CLI for UAE e-invoicing documents in the Peppol PINT-AE format (UBL 2.1 Invoice and CreditNote).

Unofficial and pre-release (`0.1.0`, not published). This is not an Accredited Service Provider (ASP), it does not submit anything to the Federal Tax Authority (FTA) or to any Peppol access point, and a document that passes here is not a guarantee of acceptance. Use it to build and check documents before they go to your ASP.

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

From the Ministry of Finance Electronic Invoicing Guidelines V1.0 (23 February 2026), section 8: persons with revenue of AED 50,000,000 or more appoint an ASP by 31 July 2026 and implement e-invoicing by 1 January 2027; persons below that threshold appoint an ASP by 31 March 2027 and go live on 1 July 2027; government entities appoint an ASP by 31 March 2027 and go live on 1 October 2027. The pilot starts on 1 July 2026. Source: https://mof.gov.ae/wp-content/uploads/2026/02/UAE-Electronic-Invoicing-Guidelines_V-1.0-23Feb2026.pdf. A later guideline version exists and was not checked; confirm dates with the MoF and your ASP.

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

Options: `--resources <zip|dir>`, `--sha256 <hex>`, `--cache <dir>`, `--json`. Exit code 0 valid, 1 findings, 2 usage or runtime error. Requires JDK 21.

## Validation notes

- Validation is as strong as the official Schematron. Where a rule is masked or missing there, this library does not add to it.
- At least one official example (`Volume-discount-credit-note.xml`) fails UBL XSD validation because of element order; the Schematron accepts it.
- The sample data in `Samples` is synthetic.

## Build

```
./gradlew build
```

Gradle 8.14.3 wrapper, Kotlin 2.2.21, JDK 21 toolchain.
