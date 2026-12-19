/*
 * The sky engine: astronomy, the catalogs and the OpenGL ES renderer, in plain Kotlin with no
 * Android dependencies. The app supplies the GL calls and the files (see app/.../sky/); the
 * tests here check the astronomy and render real frames on a computer through Mesa.
 *
 *   ./gradlew :sky:test               astronomy tests
 *   ./gradlew :sky:test -Psky         also renders the sky into sky/build/screens/
 */
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // Android has org.json built in; the tests bring their own copy.
    compileOnly("org.json:json:20240303")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    // Rendering the sky on a computer: OpenGL ES through LWJGL, WebP images through ImageIO.
    val lwjgl = "3.3.4"
    testImplementation("org.lwjgl:lwjgl:$lwjgl")
    testImplementation("org.lwjgl:lwjgl-egl:$lwjgl")
    testImplementation("org.lwjgl:lwjgl-opengles:$lwjgl")
    testRuntimeOnly("org.lwjgl:lwjgl:$lwjgl:natives-linux")
    testRuntimeOnly("org.lwjgl:lwjgl-opengles:$lwjgl:natives-linux")
    testImplementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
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
