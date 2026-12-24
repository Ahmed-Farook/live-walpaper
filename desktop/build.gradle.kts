import java.time.Duration
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.desktop)
}

// -PappVersion=1.0.0 builds an "old" app, to see the update banner.
val appVersion = providers.gradleProperty("appVersion").getOrElse("1.13.1")

// For tests only. -PupdateFeed=http://localhost:8000/update.json installs updates from there; -PtestCopy=x
// makes a Mac app with an identity, tasks and widget of its own, to run beside the real one.
val updateFeed = providers.gradleProperty("updateFeed").orNull
// -PgoogleTest=http://localhost:8000 syncs with a stand-in for Google there.
val googleTest = providers.gradleProperty("googleTest").orNull
// Syncing needs a client id from Google: googleClientId and googleClientSecret in ~/.gradle/gradle.properties, or these variables.
val googleId = providers.gradleProperty("googleClientId").orElse(providers.environmentVariable("UPHILL_GOOGLE_ID")).getOrElse("")
val googleSecret = providers.gradleProperty("googleClientSecret").orElse(providers.environmentVariable("UPHILL_GOOGLE_SECRET")).getOrElse("")
val testCopy = providers.gradleProperty("testCopy").orNull
val bundle = "com.uphill." + (testCopy ?: "desktop")
val macFolder = "Uphill" + (testCopy?.let { "-$it" } ?: "")

// The scene, tasks and screens are the same source files the Android app compiles.
sourceSets.main {
    kotlin.setSrcDirs(listOf("src", "../shared/src"))
    resources.setSrcDirs(listOf("resources"))
}

sourceSets.test { kotlin.setSrcDirs(listOf("test")) }
// The app has one task list per process, so tests that use it must not share one.
tasks.withType<Test> {
    setForkEvery(1)
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    timeout = Duration.ofMinutes(10)
}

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
        if (updateFeed != null) jvmArgs += "-Duphill.feed=$updateFeed"
        if (googleTest != null) jvmArgs += "-Duphill.google.test=$googleTest"
        if (googleId.isNotEmpty()) jvmArgs += listOf("-Duphill.google.id=$googleId", "-Duphill.google.secret=$googleSecret")
        if (testCopy != null) jvmArgs += "-Duphill.folder=$macFolder"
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
                bundleID = bundle
                iconFile = file("icons/icon.icns")
                appCategory = "public.app-category.productivity"
                // Links from the widget. A test copy answers to its own, not to the real app's.
                infoPlist {
                    extraKeysRawXml = "<key>CFBundleURLTypes</key><array><dict><key>CFBundleURLName</key><string>$bundle</string>" +
                        "<key>CFBundleURLSchemes</key><array><string>${macFolder.lowercase()}</string></array></dict></array>"
                }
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

// ---------------------------------------------------------------- the Windows program

if (System.getProperty("os.name").startsWith("Windows")) {
    tasks.matching { it.name == "createDistributable" }.configureEach {
        val script = file("manifest.ps1").path
        val program = layout.buildDirectory.file("compose/binaries/main/app/Uphill/Uphill.exe").get().asFile.path
        doLast {
            val command = listOf("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script, program)
            val run = ProcessBuilder(command).redirectErrorStream(true).start()
            println(run.inputStream.bufferedReader().readText())
            check(run.waitFor() == 0) { "manifest.ps1 failed" }
        }
    }
}

// ---------------------------------------------------------------- the Mac widget

// macOS only takes widgets written with its own tools, so this one is a small Swift extension. It goes
// inside the app, which is then signed again, as anything added breaks the signature.
if (System.getProperty("os.name").startsWith("Mac")) {
    val source = file("widget")
    val output = layout.buildDirectory.dir("widget").get().asFile
    val arch = if (System.getProperty("os.arch") == "aarch64") "arm64" else "x86_64"

    val widgetExtension = tasks.register<Exec>("widgetExtension") {
        inputs.dir(source)
        inputs.property("identity", "$bundle $macFolder $appVersion $arch")
        outputs.dir(File(output, "Release"))
        workingDir = source
        commandLine(
            "xcodebuild", "-quiet", "-project", "UphillWidget.xcodeproj", "-target", "UphillWidget", "-configuration", "Release",
            "ARCHS=$arch", "APP_ID=$bundle", "UPHILL_FOLDER=$macFolder", "MARKETING_VERSION=$appVersion", "CURRENT_PROJECT_VERSION=$appVersion",
            "SYMROOT=$output", "OBJROOT=$output/objects",
        )
    }
    val widgetReload = tasks.register<Exec>("widgetReload") {
        val code = listOf("Reload.swift", "Notify.swift").map { File(source, it) }
        inputs.files(code)
        outputs.file(File(output, "libUphillReload.dylib"))
        commandLine(
            "xcrun", "swiftc", "-O", "-parse-as-library", "-emit-library", "-module-name", "UphillReload", "-target", "$arch-apple-macos11.0",
            "-Xlinker", "-install_name", "-Xlinker", "@rpath/libUphillReload.dylib",
            "-o", File(output, "libUphillReload.dylib").path, *code.map { it.path }.toTypedArray(),
        )
    }
    fun run(vararg command: String) = check(ProcessBuilder(*command).inheritIO().start().waitFor() == 0) { "${command[0]} failed" }

    tasks.matching { it.name == "createDistributable" }.configureEach {
        dependsOn(widgetExtension, widgetReload)
        val contents = layout.buildDirectory.dir("compose/binaries/main/app/Uphill.app/Contents").get().asFile
        doLast {
            listOf("PlugIns", "Frameworks").forEach { File(contents, it).mkdirs() }
            run("ditto", File(output, "Release/UphillWidget.appex").path, File(contents, "PlugIns/UphillWidget.appex").path)
            run("ditto", File(output, "libUphillReload.dylib").path, File(contents, "Frameworks/libUphillReload.dylib").path)
            run("codesign", "--force", "--sign", "-", File(contents, "Frameworks/libUphillReload.dylib").path)
            run("codesign", "--force", "--sign", "-", contents.parent)
            run("codesign", "--verify", "--deep", "--strict", contents.parent)
        }
    }

    // Making the disk image signs the app once more, which strips the widget of its sandbox, and macOS then
    // ignores the widget without a word. So the app is put back into the image as it was.
    tasks.matching { it.name == "packageDmg" }.configureEach {
        val app = layout.buildDirectory.dir("compose/binaries/main/app/Uphill.app").get().asFile
        val image = layout.buildDirectory.file("compose/binaries/main/dmg/Uphill-$appVersion.dmg").get().asFile
        doLast {
            val open = File(temporaryDir, "open.dmg").apply { delete() }
            val mounted = File(temporaryDir, "image").apply { mkdirs() }
            run("hdiutil", "convert", image.path, "-quiet", "-format", "UDRW", "-o", open.path)
            run("hdiutil", "attach", "-quiet", "-nobrowse", "-noautoopen", "-mountpoint", mounted.path, open.path)
            try {
                val inside = File(mounted, "Uphill.app")
                run("rm", "-rf", inside.path)
                run("ditto", app.path, inside.path)
                run("codesign", "--verify", "--deep", "--strict", inside.path)
                val widget = File(inside, "Contents/PlugIns/UphillWidget.appex").path
                val rights = ProcessBuilder("codesign", "-d", "--entitlements", "-", "--xml", widget).start().inputStream.bufferedReader().readText()
                check("com.apple.security.app-sandbox" in rights) { "The widget lost its sandbox" }
            } finally {
                run("hdiutil", "detach", "-quiet", "-force", mounted.path)
            }
            image.delete()
            run("hdiutil", "convert", open.path, "-quiet", "-format", "UDZO", "-imagekey", "zlib-level=9", "-o", image.path)
            open.delete()
        }
    }
}
