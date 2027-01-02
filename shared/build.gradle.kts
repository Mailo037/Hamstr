// Everything the phone, the desktop app and the iPhone app share: theme, components, screens, data and the
// engine's decisions. Code goes into src/jvmCommonMain (Android and the desktop are JVMs, so java.io,
// processes and org.json are there); iOS compiles the same sources against a small JDK stand-in in
// src/iosMain. src/androidMain, src/desktopMain and src/iosMain hold the few platform pieces.
// Strings, fonts and icons live in src/commonMain/composeResources.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

val composeVersion = "1.12.2"

kotlin {
    android {
        namespace = "app.hamstr.shared"
        compileSdk = 37
        minSdk = 26
        androidResources { enable = true }
    }
    jvm("desktop")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.compose.runtime:runtime:$composeVersion")
            api("org.jetbrains.compose.foundation:foundation:$composeVersion")
            api("org.jetbrains.compose.ui:ui:$composeVersion")
            api("org.jetbrains.compose.components:components-resources:$composeVersion")
            implementation("org.jetbrains.compose.ui:ui-backhandler:$composeVersion")
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            api("io.coil-kt.coil3:coil-compose:3.6.3")
        }
        // Shared by both JVM targets, with the JDK: where the code goes.
        val jvmCommonMain by creating { dependsOn(commonMain.get()) }
        androidMain.get().dependsOn(jvmCommonMain)
        androidMain.dependencies {
            implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
        }
        val desktopMain by getting {
            dependsOn(jvmCommonMain)
            dependencies {
                // Android has org.json built in.
                api("org.json:json:20260814")
                api("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
                implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                // Compose UI tests (mouse and touch input) on this computer's Skia.
                implementation(compose.desktop.currentOs)
                implementation(compose.desktop.uiTestJUnit4)
            }
        }
        // iOS compiles the same shared sources as the JVM apps, against a JDK stand-in.
        val iosJdkMain by creating {
            dependsOn(commonMain.get())
            kotlin.srcDir("src/jvmCommonMain/kotlin")
        }
        val iosMain by creating {
            dependsOn(iosJdkMain)
            dependencies {
                implementation("io.coil-kt.coil3:coil-network-ktor3:3.6.3")
                implementation("io.ktor:ktor-client-darwin:3.3.3")
            }
        }
        val iosArm64Main by getting { dependsOn(iosMain) }
        val iosSimulatorArm64Main by getting { dependsOn(iosMain) }
        // The JDK stand-in, checked on a simulator (GitHub's Mac).
        val iosSimulatorArm64Test by getting {
            kotlin.srcDir("src/iosTest/kotlin")
            dependencies { implementation(kotlin("test")) }
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "app.hamstr.res"
}

// The UI tests look for English words; Hamstr speaks the system's language since 0.9.0, so the
// tests run in English whatever this computer speaks (LanguageTest switches languages itself).
tasks.matching { it.name == "desktopTest" }.withType<Test>().configureEach {
    systemProperty("user.language", "en")
    systemProperty("user.country", "US")
}
