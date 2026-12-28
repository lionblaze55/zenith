/*
 * Getting pictures onto the GPU: the ordinary maps loaded at the start, and the large planet maps
 * that are only loaded while you're zoomed in on something.
 */
package io.github.lionblaze55.zenith.render

import io.github.lionblaze55.zenith.astro.Body
import java.nio.Buffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

internal class Textures(private val gl: Gl, private val platform: SkyPlatform) {
    /** Largest width or height the GPU takes. */
    val maxSize = gl.getInteger(Gl.MAX_TEXTURE_SIZE).takeIf { it > 0 } ?: 2048

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "zenith-pictures").apply { isDaemon = true } }

    /**
     * Runs a slow [job] off the GL thread, one at a time, and hands [done] the result, or null if
     * it failed. That's still on the background thread; uploading has to come back to the GL thread.
     */
    fun <T : Any> inBackground(what: String, job: () -> T, done: (T?) -> Unit) = worker.execute {
        done(runCatching(job).onFailure { platform.note(what, it) }.getOrNull())
    }

    /**
     * Decodes and uploads a picture from the assets, and returns its texture number.
     *
     * @param repeatS it wraps around sideways, like a globe's map
     * @param mipmaps also keep half size, quarter size and so on, so it stays smooth when drawn small
     */
    fun load(path: String, repeatS: Boolean, mipmaps: Boolean): Int = upload(platform.decodeImage(path), repeatS, mipmaps)

    /** Uploads a decoded picture. */
    fun upload(img: DecodedImage, repeatS: Boolean, mipmaps: Boolean): Int =
        upload(Gl.RGBA8, Gl.RGBA, img.width, img.height, img.rgba, repeatS, mipmaps)

    /** Uploads a picture with one byte per pixel. */
    fun uploadGrey(bytes: ByteArray, width: Int, height: Int, mipmaps: Boolean): Int =
        upload(Gl.R8, Gl.RED, width, height, byteBuffer(bytes), repeatS = false, mipmaps)

    private fun upload(internalFormat: Int, format: Int, width: Int, height: Int, data: Buffer, repeatS: Boolean, mipmaps: Boolean): Int {
        val texture = gl.genTexture()
        gl.bindTexture(Gl.TEXTURE_2D, texture)
        gl.pixelStorei(Gl.UNPACK_ALIGNMENT, 1)   // rows of any length; the default wants multiples of 4
        gl.texImage2D(Gl.TEXTURE_2D, 0, internalFormat, width, height, format, Gl.UNSIGNED_BYTE, data)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MIN_FILTER, if (mipmaps) Gl.LINEAR_MIPMAP_LINEAR else Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_S, if (repeatS) Gl.REPEAT else Gl.CLAMP_TO_EDGE)
        gl.texParameteri(Gl.TEXTURE_2D, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE)
        if (mipmaps) gl.generateMipmap(Gl.TEXTURE_2D)
        return texture
    }
}

/**
 * The large maps in textures/hd/. Asking for one with [get] starts decoding it in the background;
 * [update] uploads it on the GL thread when it's ready, and frees it 20 seconds after it was last
 * wanted.
 */
internal class DetailMaps(private val gl: Gl, private val platform: SkyPlatform, private val textures: Textures) {
    /** A loaded map. [fade] goes from 0 to 1 over half a second, so it doesn't pop in. */
    class Map(val texture: Int) {
        private val since = System.nanoTime()
        internal var lastWanted = since
        val fade get() = ((System.nanoTime() - since) / 0.5e9).coerceIn(0.0, 1.0).toFloat()
    }

    private val loaded = HashMap<Body, Map>()
    private val loading = HashSet<Body>()
    private val failed = HashSet<Body>()
    /** Finished decoding; null if it failed. Filled in the background. */
    private val decoded = ConcurrentLinkedQueue<Pair<Body, DecodedImage?>>()

    /** True while a map is on its way or still fading in. */
    val busy get() = loading.isNotEmpty() || loaded.values.any { it.fade < 1f }

    /** The large map of [body], if it's loaded. [wanted]: it's shown big enough to need it. */
    fun get(body: Body, wanted: Boolean): Map? {
        if (body !in BODIES || textures.maxSize < 4096) return null   // the maps are 4096 wide
        if (wanted) {
            loaded[body]?.lastWanted = System.nanoTime()
            if (body !in loaded && body !in failed && loading.add(body)) {
                textures.inBackground("large map of ${body.label}", { platform.decodeImage("textures/hd/${body.texture}.jpg") }) {
                    decoded += body to it
                }
            }
        }
        return loaded[body]
    }

    /** Call once per frame on the GL thread. */
    fun update() {
        while (true) {
            val (body, img) = decoded.poll() ?: break
            loading -= body
            if (img == null) failed += body
            else loaded[body] = Map(textures.upload(img, repeatS = true, mipmaps = true))
        }
        loaded.entries.removeAll { (_, map) ->
            val stale = System.nanoTime() - map.lastWanted > KEEP_NANOS
            if (stale) gl.deleteTexture(map.texture)
            stale
        }
    }

    private companion object {
        /** The ones with a file in textures/hd/. */
        val BODIES = setOf(Body.MOON, Body.JUPITER, Body.SATURN, Body.NEPTUNE)
        const val KEEP_NANOS = 20_000_000_000L
    }
}
