/*
 * What fingers do on the sky: drag to look around, pinch to zoom, tap to select, double-tap to fly in.
 *
 * Compose has ready-made detectors for each of these, but they get in each other's way (a pinch
 * starts as a drag), so this follows the fingers itself. It only tells them apart; what they do to
 * the sky is in SkyController and SkyCamera.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.ViewConfiguration
import io.github.lionblaze55.zenith.sky.SkyController

/** [density]: pixels per dp. [onTouch] runs after every change, so the sky is redrawn. */
fun Modifier.skyGestures(sky: SkyController, view: ViewConfiguration, density: Float, onTouch: () -> Unit) = pointerInput(sky) {
    var lastTapAt = 0L
    var lastTapPos = Offset.Zero

    /** A second tap soon after the first, near it, is a double tap. */
    fun tapped(down: PointerInputChange) {
        val p = down.position
        if (down.uptimeMillis - lastTapAt < view.doubleTapTimeoutMillis && (p - lastTapPos).getDistance() < 48 * density) {
            sky.doubleTap(p.x, p.y, density)
            lastTapAt = 0L
        } else {
            sky.tap(p.x, p.y, density)
            lastTapAt = down.uptimeMillis
            lastTapPos = p
        }
    }

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        sky.camera.hold()
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        var dragged = false
        var pinched = false    // two fingers at any point: not a tap or a drag any more
        var pinching = false   // two fingers right now
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val pressed = event.changes.filter { it.pressed }
            // Fingers came apart: let the zoom coast to a stop.
            if (pinching && pressed.size < 2) {
                sky.camera.endPinch()
                pinching = false
            }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2) {
                pinched = true
                pinching = true
                val zoom = event.calculateZoom()
                val centre = event.calculateCentroid()
                if (zoom != 1f) sky.camera.pinch(zoom, centre.x, centre.y)
                // Two-finger panning only when not following (zooming keeps the lock).
                val pan = event.calculatePan()
                if (!sky.pointing && !sky.camera.following && pan.getDistance() > 1.5f) sky.drag(pan.x, pan.y)
            } else if (!pinched) {
                val c = pressed[0]
                if ((c.position - down.position).getDistance() > view.touchSlop) dragged = true
                if (dragged) sky.drag(c.positionChange().x, c.positionChange().y)
                tracker.addPosition(c.uptimeMillis, c.position)
            }
            event.changes.forEach { it.consume() }
            onTouch()
        }
        if (dragged && !pinched) tracker.calculateVelocity().let { sky.fling(it.x, it.y) }
        if (!dragged && !pinched) tapped(down)
        onTouch()
    }
}
