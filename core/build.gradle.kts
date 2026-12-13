plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.bouncycastle:bctls-jdk18on:1.87")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.87")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
tasks.test {
    useJUnitPlatform()
    // Tests gegen einen laufenden Test-Director: BAREOS_IT=23|25|26
    inputs.property("it", System.getenv("BAREOS_IT") ?: "")
    inputs.property("tls", System.getenv("BAREOS_TLS") ?: "")
    if (!System.getenv("BAREOS_IT").isNullOrBlank()) { outputs.upToDateWhen { false }; outputs.cacheIf { false } }
    testLogging { events("failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
