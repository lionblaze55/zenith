/*
 * The OpenGL view the sky is drawn in. The UI thread hands it a FrameInput with [submit];
 * the GL thread draws it and reports back through [onFrame]. It only draws when asked, so a
 * still sky costs almost no battery.
 *
 * GLSurfaceView makes the GL thread and calls the three functions of the Renderer below on it.
 * SkyRenderer (in :sky) does the drawing.
 */
package io.github.lionblaze55.zenith.sky

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.SkyRenderer
import io.github.lionblaze55.zenith.report.BugReport
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

@SuppressLint("ViewConstructor")
class SkySurfaceView(
    context: Context, catalog: SkyCatalog, labelScale: Float,
    /** After each frame, on the GL thread. */
    private val onFrame: (FrameOutput) -> Unit,
    /** Once, on the UI thread, if the sky can't be drawn. Nothing more is drawn after that. */
    private val onFailure: (Throwable) -> Unit,
) : GLSurfaceView(context) {
    @Volatile private var input: FrameInput? = null
    private var failed = false

    private val sky = SkyRenderer(AndroidGl(), AndroidSkyPlatform(context.assets), catalog, resources.displayMetrics.density, labelScale)

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) = orFail {
                BugReport.graphics = "${GLES30.glGetString(GLES30.GL_RENDERER)}, ${GLES30.glGetString(GLES30.GL_VERSION)}"
                sky.init()
            }

            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = orFail { sky.resize(width, height) }

            override fun onDrawFrame(gl: GL10?) {
                val i = input ?: return
                orFail {
                    sky.draw(i)
                    sky.lastFrame?.let { onFrame(it) }
                    // Keep drawing while a large planet map or constellation art is still loading.
                    if (sky.loadingDetail) requestRender()
                }
            }
        })
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** Runs a step on the GL thread. If it fails, says so instead of leaving the screen black or crashing. */
    private inline fun orFail(step: () -> Unit) {
        if (failed) return
        try {
            step()
        } catch (e: Throwable) {   // running out of memory counts too
            failed = true
            Log.e("Zenith", "can't draw the sky", e)
            post { onFailure(e) }
        }
    }

    /** Draws [frame] on the next vsync. */
    fun submit(frame: FrameInput) {
        input = frame
        requestRender()
    }
}
