plugins { kotlin("jvm") }
kotlin { jvmToolchain(21) }
dependencies {
    implementation(project(":domain"))
    implementation("org.xerial:sqlite-jdbc:3.54.1.0")
    implementation("org.json:json:20260814")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.87")
    testImplementation(kotlin("test-junit"))
}
