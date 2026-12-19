plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** True when screenshot tests were asked for: ./gradlew testDebugUnitTest -Pscreens */
val screens = project.hasProperty("screens")

android {
    namespace = "io.github.lionblaze55.zenith"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.lionblaze55.zenith"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.3.0"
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
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    androidResources {
        // The star catalog and drawings are read straight from the APK; storing them uncompressed
        // lets Android map them instead of inflating them on every launch.
        noCompress += listOf("bin")
    }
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
        sourceSets["test"].java.srcDir("src/screens/java")
        sourceSets["test"].resources.srcDir("src/screens/resources")
    }
}

dependencies {
    // Astronomy, catalogs and the sky renderer (plain Kotlin, see sky/build.gradle.kts).
    implementation(project(":sky"))
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    // The real org.json (Android's is only a stub in plain unit tests), to read the sky data.
    testImplementation("org.json:json:20240303")
    // Screenshot tests (src/screens/) render the screens with Robolectric. They need large
    // downloads from Maven Central, so they only run with -Pscreens.
    if (screens) {
        testImplementation("org.robolectric:robolectric:4.17")
        // Robolectric's native graphics (a large download; -PnoNative skips it to just compile).
        if (!project.hasProperty("noNative")) testImplementation("org.robolectric:nativeruntime-dist-compat:1.0.17")
        testImplementation("androidx.compose.ui:ui-test-junit4")
        testImplementation("androidx.test:core:1.6.1")
    }
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
