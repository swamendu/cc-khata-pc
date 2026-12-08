plugins { kotlin("jvm") }
kotlin { jvmToolchain(21) }
dependencies {
    implementation(project(":domain"))
    implementation("org.xerial:sqlite-jdbc:3.54.1.0")
    testImplementation(kotlin("test-junit"))
}
