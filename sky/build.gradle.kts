/*
 * The sky engine: astronomy, the catalogs and the OpenGL ES renderer, in plain Kotlin with no
 * Android dependencies. The app supplies the GL calls and the files (see app/.../sky/); the
 * tests here check the astronomy and render real frames on a computer through Mesa.
 *
 *   ./gradlew :sky:test               astronomy tests
 *   ./gradlew :sky:test -Psky         also renders the sky into sky/build/screens/
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.serialization.json)
    // Android has org.json built in; the tests bring their own copy.
    compileOnly(libs.json)
    testImplementation(libs.json)
    testImplementation(libs.junit)
    // Rendering the sky on a computer: OpenGL ES through LWJGL, WebP images through ImageIO.
    testImplementation(libs.lwjgl)
    testImplementation(libs.lwjgl.egl)
    testImplementation(libs.lwjgl.opengles)
    testRuntimeOnly(variantOf(libs.lwjgl) { classifier("natives-linux") })
    testRuntimeOnly(variantOf(libs.lwjgl.opengles) { classifier("natives-linux") })
    testImplementation(libs.imageio.webp)
}

tasks.test {
    maxHeapSize = "3g"
    // Assets live with the app.
    systemProperty("zenith.assets", rootProject.file("app/src/main/assets").absolutePath)
    systemProperty("zenith.screens", layout.buildDirectory.dir("screens").get().asFile.absolutePath)
    environment("EGL_PLATFORM", "surfaceless")
    environment("LIBGL_ALWAYS_SOFTWARE", "1")
    if (!project.hasProperty("sky")) exclude("**/SkyShotTest*")
    testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
