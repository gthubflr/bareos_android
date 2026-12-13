plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.jvm") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}

// Build-Ausgaben ausserhalb von D: (drvfs ist langsam).
System.getenv("BAREOS_BUILD_DIR")?.let { base ->
    allprojects { layout.buildDirectory.set(file("$base/${project.name}")) }
}
