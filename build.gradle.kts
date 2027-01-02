plugins {
    kotlin("jvm") version "2.2.20"
    kotlin("kapt") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.0"
    application
}

repositories {
    google()
    mavenCentral()
}

dependencies {
    implementation("org.apache.pdfbox:pdfbox:3.0.5")
    implementation("org.apache.poi:poi-scratchpad:5.4.1")
    implementation("org.apache.poi:poi-ooxml:5.4.1")
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.components.resources)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("me.friwi:jcefmaven:152.0.6")
    implementation("com.google.dagger:dagger:2.61")
    kapt("com.google.dagger:dagger-compiler:2.61")
}

kapt {
    correctErrorTypes = true
}

kotlin {
    jvmToolchain(17)
}

compose.resources {
    packageOfResClass = "tmapp.generated.resources"
}
application {
    mainClass.set("tmapp.MainKt")
}


distributions {
    main {
        contents {
            // Compose 1.9 publishes an empty JetBrains bridge with the same
            // filename as the AndroidX runtime. Ship the actual runtime jar.
            eachFile {
                if (name == "runtime-desktop-1.9.0.jar" && file.length() < 1024) exclude()
            }
        }
    }
}
