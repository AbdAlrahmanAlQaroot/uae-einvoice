plugins {
    kotlin("jvm") version "2.2.21"
    id("com.vanniktech.maven.publish") version "0.37.0"
    id("org.jetbrains.dokka") version "2.3.1"
}

group = "io.github.abdalrahmanalqaroot"
version = "0.1.0"

repositories {
    mavenCentral()
}

dependencies {
    implementation("net.sf.saxon:Saxon-HE:12.9")
    implementation("com.helger.ubl:ph-ubl21:10.3.0") {
        isTransitive = false
    }
    implementation("com.helger.xsd:ph-xsds-ccts-cct-schemamodule:4.1.2") {
        isTransitive = false
    }
    implementation("com.helger.xsd:ph-xsds-xmldsig:4.1.2") {
        isTransitive = false
    }
    testImplementation(kotlin("test"))
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

tasks.test {
    useJUnitPlatform()
    testLogging.showStandardStreams = false
}

mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("signingInMemoryKey").isPresent || providers.gradleProperty("signing.gnupg.keyName").isPresent) {
        signAllPublications()
    }
    coordinates("io.github.abdalrahmanalqaroot", project.name, project.version.toString())
    pom {
        name.set(project.name)
        description.set("Unofficial Kotlin/JVM library for UAE e-invoicing (Peppol PINT-AE): typed invoice and credit note builder, UBL 2.1 XML output, and validation against the official PINT-AE Schematron.")
        url.set("https://github.com/AbdAlrahmanAlQaroot/uae-einvoice")
        inceptionYear.set("2026")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("AbdAlrahmanAlQaroot")
                name.set("Abd Alrahman Qaroot")
                url.set("https://github.com/AbdAlrahmanAlQaroot")
            }
        }
        scm {
            url.set("https://github.com/AbdAlrahmanAlQaroot/uae-einvoice")
            connection.set("scm:git:git://github.com/AbdAlrahmanAlQaroot/uae-einvoice.git")
            developerConnection.set("scm:git:ssh://git@github.com/AbdAlrahmanAlQaroot/uae-einvoice.git")
        }
    }
}
