plugins {
    kotlin("jvm") version "2.2.20"
    kotlin("kapt") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.0"
    application
}

val mainSourceSet = sourceSets.named("main").get()
val devEnvSourceSet = sourceSets.create("devEnv") {
    compileClasspath += mainSourceSet.output
    runtimeClasspath += mainSourceSet.output
}

configurations.named(devEnvSourceSet.implementationConfigurationName) {
    extendsFrom(configurations.named("implementation").get())
}
configurations.named(devEnvSourceSet.runtimeOnlyConfigurationName) {
    extendsFrom(configurations.named("runtimeOnly").get())
}

tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileDevEnvKotlin") {
    friendPaths.from(mainSourceSet.output)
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
    add("kaptDevEnv", "com.google.dagger:dagger-compiler:2.61")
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

val devEnvJar by tasks.registering(Jar::class) {
    archiveBaseName.set("TMApp-DevEnv")
    from(devEnvSourceSet.output)
    dependsOn(tasks.named(devEnvSourceSet.classesTaskName))
}

tasks.register<Sync>("installDevEnvDist") {
    dependsOn(tasks.named("installDist"), devEnvJar)
    into(layout.buildDirectory.dir("install/TMApp-DevEnv"))
    from(layout.buildDirectory.dir("install/TMApp/lib")) {
        into("lib")
    }
    from(devEnvJar) {
        into("lib")
    }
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
