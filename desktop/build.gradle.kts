import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Desktop preview of the equalizer. It reuses the Android app's sound math and preset code
// (no Android APIs) so the same curves and presets can be looked at on a computer.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    sourceSets {
        main {
            kotlin.srcDir("../eq/src/main/java")
            kotlin.include(
                "com/openeq/app/dsp/**",
                "com/openeq/app/data/Model.kt",
                "com/openeq/app/data/Presets.kt",
                "com/openeq/app/data/PresetIo.kt",
                "com/openeq/desktop/**",
            )
        }
    }
}

dependencies {
    implementation("org.json:json:20240303")
}

tasks.jar {
    archiveFileName.set("openeq-desktop.jar")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
    manifest { attributes("Main-Class" to "com.openeq.desktop.MainKt") }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().filter { it.name.endsWith(".jar") }.map { zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**/module-info.class", "module-info.class")
}
