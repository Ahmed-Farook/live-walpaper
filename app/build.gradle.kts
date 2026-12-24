plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.uphill.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.uphill.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 20
        // -PappVersion=1.0.0 builds an "old" app, to see the update banner.
        versionName = providers.gradleProperty("appVersion").getOrElse("1.15.0")
        // -PupdateFeed=http://10.0.2.2:8000/update.json installs updates from there, to test that. Never set for a release.
        val feed = providers.gradleProperty("updateFeed").getOrElse("")
        buildConfigField("String", "UPDATE_FEED", "\"$feed\"")
        // -PgoogleTest=http://10.0.2.2:8000 syncs with a stand-in for Google there. Never set for a release.
        val google = providers.gradleProperty("googleTest").getOrElse("")
        buildConfigField("String", "GOOGLE_TEST", "\"$google\"")
        // Google knows this app by its signature; the id only tells that syncing has been set up there.
        val googleId = providers.gradleProperty("googleClientId").orElse(providers.environmentVariable("UPHILL_GOOGLE_ID")).getOrElse("")
        buildConfigField("boolean", "SYNC", "${googleId.isNotEmpty()}")
        manifestPlaceholders["openFeed"] = feed.startsWith("http:") || google.startsWith("http:")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Only the first of two signatures: tools/sign-android.sh adds Uphill's own key to what is released after 1.13.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Code shared with the desktop app.
    sourceSets["main"].kotlin.directories.add("../shared/src")

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.play.auth)
    implementation(libs.work)
}
