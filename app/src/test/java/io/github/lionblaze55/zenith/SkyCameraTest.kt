package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.astro.Mat3
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.Projector
import io.github.lionblaze55.zenith.sky.SkyCamera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyCameraTest {
    private val camera = SkyCamera(defaultFov = 55.0).apply { lookAt(180.0, 30.0, 55.0) }

    /** Runs [seconds] at 60 frames a second, with [each] after every frame. */
    private fun run(seconds: Double, sensor: Mat3? = null, each: () -> Unit = {}) = repeat((seconds * 60).toInt()) {
        camera.projector = projector()
        camera.advance(1 / 60.0, sensor)
        each()
    }

    private fun projector() = Projector(Mat3.IDENTITY, camera.view, camera.fov, 1080, 2340, refraction = false)
    private fun direction(azimuth: Double, altitude: Double) = Camera.forward(Camera.lookAt(azimuth, altitude))
    private fun offBy(d: Vec3) = angleBetween(Camera.forward(camera.view), d) * RAD

    @Test fun `a flight ends on its target and follows it`() {
        var azimuth = 40.0
        var arrived = 0
        camera.flyTo({ direction(azimuth, 60.0) }, toFov = 0.5) { arrived++ }
        run(4.0) { azimuth += 0.01 }
        assertEquals(1, arrived)
        assertTrue(camera.following)
        assertEquals(0.5, camera.fov, 1e-9)
        assertTrue("off by ${offBy(direction(azimuth, 60.0))} degrees", offBy(direction(azimuth, 60.0)) < 0.02)
    }

    @Test fun `a flight never jumps`() {
        camera.flyTo({ direction(300.0, 10.0) }, toFov = 0.02)
        var view = Camera.forward(camera.view)
        var fov = camera.fov
        run(4.0) {
            assertTrue(angleBetween(view, Camera.forward(camera.view)) * RAD < 12)
            assertTrue(camera.fov / fov in 0.6..1.4)
            view = Camera.forward(camera.view); fov = camera.fov
        }
    }

    @Test fun `dragging or losing the target stops following`() {
        var target: Vec3? = direction(170.0, 30.0)
        camera.flyTo({ target }, toFov = 20.0)
        run(3.0)
        assertTrue(camera.following)
        camera.drag(20f, 0f)
        assertFalse(camera.following)
        camera.flyTo({ target }, toFov = 20.0)
        run(3.0)
        target = null
        run(0.1)
        assertFalse(camera.following)
    }

    @Test fun `zooming in on something followed keeps following it through a pinch`() {
        val target = { direction(170.0, 30.0) }
        camera.flyTo(target, toFov = 30.0)
        run(3.0)
        camera.flyTo(target, toFov = 1.0)
        run(0.3)
        camera.pinch(1.2f, 300f, 300f)
        run(1.0)
        assertTrue(camera.following)
        assertTrue(offBy(target()) < 0.01)
    }

    @Test fun `what's under the fingers stays there while pinching`() {
        for (altitude in listOf(-30.0, 0.0, 30.0, 50.0)) for ((x, y) in listOf(250f to 600f, 900f to 2000f, 540f to 200f)) {
            camera.lookAt(180.0, altitude, 55.0)
            val under = projector().horizonAt(x.toDouble(), y.toDouble())
            repeat(10) {
                camera.projector = projector()
                camera.pinch(1.1f, x, y)
                camera.advance(0.0, null)
            }
            val moved = angleBetween(under, projector().horizonAt(x.toDouble(), y.toDouble())) * RAD
            assertTrue("moved $moved degrees at ($x, $y), altitude $altitude", moved < 0.01)
            assertTrue(camera.fov < 25)
        }
    }

    @Test fun `reset returns to the default zoom`() {
        camera.lookAt(180.0, 30.0, 2.0)
        run(0.1)
        assertTrue(camera.zoomedAway)
        camera.resetZoom()
        run(1.0)
        assertEquals(55.0, camera.fov, 1e-9)
        assertFalse(camera.zoomedAway)
        assertFalse(camera.moving)
    }

    @Test fun `a fling coasts to a stop`() {
        run(0.1)
        camera.fling(-2000f, 0f)
        run(0.5)
        assertTrue(camera.azimuth > 190)
        run(6.0)
        assertFalse(camera.moving)
    }

    @Test fun `pointing blends to the phone's view, then shows exactly that`() {
        val phone = Camera.lookAt(90.0, 50.0)
        camera.setPointing(true)
        run(0.1, phone)
        assertTrue(offBy(direction(90.0, 50.0)) > 1)
        run(1.0, phone)
        assertTrue(offBy(direction(90.0, 50.0)) < 1e-6)
        assertEquals(90.0, camera.azimuth, 1e-6)
    }
}
