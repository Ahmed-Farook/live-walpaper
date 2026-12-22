import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.desktop)
}

val appVersion = "1.4.0"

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
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "com.uphill.app.MainKt"
        jvmArgs += "-Duphill.version=$appVersion"
        // The Mac title bar follows the system's light or dark mode, like the rest of the window.
        jvmArgs += "-Dapple.awt.application.appearance=system"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Uphill"
            packageVersion = appVersion
            description = "A to-do list you climb"
            vendor = "Ahmed Farook"
            modules("java.logging", "jdk.unsupported")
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
