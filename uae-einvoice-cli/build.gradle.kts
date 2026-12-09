plugins {
    kotlin("jvm")
    application
}

group = "io.github.abdalrahmanalqaroot"
version = rootProject.version

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":"))
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("io.github.uaeeinvoice.cli.MainKt")
    applicationName = "uae-einvoice"
}
