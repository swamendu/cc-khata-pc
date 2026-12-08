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
}

compose.desktop {
    application {
        mainClass = "com.swamendu.cckhata.pc.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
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
