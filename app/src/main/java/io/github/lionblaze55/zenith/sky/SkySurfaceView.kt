/*
 * The OpenGL view the sky is drawn in. The UI thread hands it a FrameInput with [submit];
 * the GL thread draws it and reports back through [onFrame]. It only draws when asked, so a
 * still sky costs almost no battery.
 */
package io.github.lionblaze55.zenith.sky

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.util.Log
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.SkyRenderer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

@SuppressLint("ViewConstructor")
class SkySurfaceView(context: Context, catalog: SkyCatalog, labelScale: Float, private val onFrame: (FrameOutput) -> Unit) : GLSurfaceView(context) {
    @Volatile private var input: FrameInput? = null

    private val sky = SkyRenderer(AndroidGl(), AndroidSkyPlatform(context.assets), catalog, resources.displayMetrics.density, labelScale)

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                runCatching { sky.init() }.onFailure { Log.e("Zenith", "renderer init failed", it) }
            }

            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = sky.resize(width, height)

            override fun onDrawFrame(gl: GL10?) {
                val i = input ?: return
                sky.draw(i)
                sky.lastFrame?.let { onFrame(it) }
                // Keep drawing while a large planet map or constellation art is still loading.
                if (sky.loadingDetail) requestRender()
            }
        })
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** Draws [frame] on the next vsync. */
    fun submit(frame: FrameInput) {
        input = frame
        requestRender()
    }
}
