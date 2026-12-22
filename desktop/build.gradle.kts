import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.desktop)
}

// -PappVersion=1.0.0 builds an "old" app, to see the update banner.
val appVersion = providers.gradleProperty("appVersion").getOrElse("1.5.1")

// The scene, tasks and screens are the same source files the Android app compiles.
sourceSets.main {
    kotlin.setSrcDirs(listOf("src", "../shared/src"))
    resources.setSrcDirs(listOf("resources"))
}

sourceSets.test { kotlin.setSrcDirs(listOf("test")) }

kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
java { targetCompatibility = JavaVersion.VERSION_17; sourceCompatibility = JavaVersion.VERSION_17 }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(libs.desktop.material3)
    implementation(libs.json)
    implementation(libs.jna)
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "com.uphill.app.MainKt"
        jvmArgs += "-Duphill.version=$appVersion"
        // The Mac title bar follows the system's light or dark mode, like the rest of the window.
        jvmArgs += "-Dapple.awt.application.appearance=system"
        // A to-do list needs little: cap the graphics cache and the Java heap, which default to a share of RAM.
        jvmArgs += listOf("-Dskiko.gpu.resourceCacheLimit=33554432", "-Xmx256m", "-XX:+UseSerialGC")
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Uphill"
            packageVersion = appVersion
            description = "A to-do list you climb"
            vendor = "Ahmed Farook"
            // crypto.ec: without it, Java before 22 cannot open a secure connection to GitHub.
            modules("java.logging", "jdk.unsupported", "jdk.crypto.ec")
            macOS {
                bundleID = "com.uphill.desktop"
                iconFile = file("icons/icon.icns")
                appCategory = "public.app-category.productivity"
            }
            windows {
                iconFile = file("icons/icon.ico")
                menu = true
                shortcut = true
                perUserInstall = true
                // Fixed, so a newer installer replaces an older one instead of sitting beside it.
                upgradeUuid = "6f0c2c54-5f0b-4e0e-9a5d-3a1d2f1c7b42"
            }
        }
    }
}
