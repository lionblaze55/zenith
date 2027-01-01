plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/** True when screenshot tests were asked for: ./gradlew testDebugUnitTest -Pscreens */
val screens = project.hasProperty("screens")

android {
    namespace = "io.github.lionblaze55.zenith"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "io.github.lionblaze55.zenith"
        minSdk = 26
        // Raising this changes how Android treats the app: see docs/Keeping-up-to-date.md first.
        targetSdk = 35
        versionCode = 13
        versionName = "1.7.0"
    }

    // Release signing. CI passes the keystore through environment variables (repo secrets);
    // without them, release builds fall back to the debug key so they still install.
    // See docs/Releasing.md.
    val ksFile = System.getenv("ZENITH_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (ksFile != null) create("release") {
            storeFile = ksFile
            storePassword = System.getenv("ZENITH_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ZENITH_KEY_ALIAS")
            keyPassword = System.getenv("ZENITH_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // Its own app, called "Zenith debug" (src/debug/), next to the released one on your phone.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.maxHeapSize = "3g"
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    if (screens) {
        sourceSets["test"].kotlin.directories += "src/screens/java"
        sourceSets["test"].resources.directories += "src/screens/resources"
    }
}

dependencies {
    // Astronomy, catalogs and the sky renderer (plain Kotlin, see sky/build.gradle.kts).
    implementation(project(":sky"))
    implementation(platform(libs.compose.bom))
    implementation(libs.core)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.coroutines)
    implementation(libs.serialization.json)

    testImplementation(libs.junit)
    // The real org.json (Android's is only a stub in plain unit tests), to read the sky data.
    testImplementation(libs.json)
    // Screenshot tests (src/screens/) render the screens with Robolectric. They need large
    // downloads from Maven Central, so they only run with -Pscreens.
    if (screens) {
        testImplementation(libs.robolectric)
        // Robolectric's native graphics (a large download; -PnoNative skips it to just compile).
        if (!project.hasProperty("noNative")) testImplementation(libs.robolectric.native)
        testImplementation(libs.compose.test)
        testImplementation(libs.androidx.test)
    }
    debugImplementation(libs.compose.test.manifest)
}
