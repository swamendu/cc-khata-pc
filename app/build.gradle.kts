import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("io.ktor:ktor-server-core-jvm:3.6.2")
    implementation("io.ktor:ktor-server-netty-jvm:3.6.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("org.json:json:20260814")
    // the same encoder the Android app uses, so the QR a customer scans is identical
    implementation("com.google.zxing:core:3.5.3")
    // a real PDF, so the bill can be sent to a customer the way the phone sends it
    implementation("org.apache.pdfbox:pdfbox:2.0.31")
    testImplementation(kotlin("test-junit"))
    // drives the real screens: types into fields, clicks buttons, reads what comes back
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
    testImplementation(compose.uiTest)
}

compose.desktop {
    application {
        mainClass = "com.swamendu.cckhata.pc.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            // jpackage's default runtime leaves out java.sql, so the bundled SQLite driver
            // could not load and the app died before its first window. Found by running the
            // packaged binary in CI, not by any unit test.
            modules(
                "java.sql",          // JDBC, for SQLite
                "java.naming",       // Netty
                "java.net.http",     // the update check and the connection doctor
                "jdk.unsupported",   // sun.misc.Unsafe, used by Netty
                "java.management",
                "jdk.crypto.ec",     // TLS cipher suites
                "java.security.jgss"
            )
            packageName = "cc-khata"
            packageVersion = "1.0.0"
            description = "cc khata - the shop till, on Windows"
            vendor = "cc khata"
            windows {
                menuGroup = "cc khata"
                shortcut = true
                perUserInstall = true
            }
        }
    }
}

/** Renders every screen to PNG offscreen, for CI where there is no display. */
tasks.register<JavaExec>("renderScreenshots") {
    group = "verification"
    description = "Renders each screen to a PNG without a window"
    mainClass.set("com.swamendu.cckhata.pc.MainKt")
    classpath = sourceSets["main"].runtimeClasspath
    args = listOf("--screenshots", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
    systemProperty("skiko.renderApi", "SOFTWARE")
}

tasks.register<JavaExec>("demoInvoice") {
    group = "verification"
    description = "Writes a real invoice using the app's own bill writer"
    mainClass.set("com.swamendu.cckhata.pc.MainKt")
    classpath = sourceSets["main"].runtimeClasspath
    args = listOf("--demo-invoice", layout.buildDirectory.dir("demo").get().asFile.absolutePath)
    systemProperty("skiko.renderApi", "SOFTWARE")
}
