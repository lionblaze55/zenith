/*
 * The field of view of the phone's main back camera, across the screen's short side. Zenith
 * opens at this zoom, so the sky on screen matches what the camera would see: holding the phone
 * up, things line up with the real sky at a natural size.
 */
package io.github.lionblaze55.zenith.sky

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import kotlin.math.atan
import kotlin.math.min

object CameraFov {
    /** Used when the phone has no back camera or doesn't say what it is. */
    const val FALLBACK = 55.0

    /**
     * Degrees across the shorter side of the camera's sensor (the screen's short side when the
     * phone is upright). Reading this needs no camera permission.
     */
    fun backCamera(context: Context): Double = runCatching {
        val manager = context.getSystemService(CameraManager::class.java)
        // The first back camera is the main one on nearly every phone.
        val main = manager.cameraIdList.map { manager.getCameraCharacteristics(it) }
            .first { it.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
        val sensor = main.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!                       // mm
        val focalLength = main.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.min()    // mm
        check(focalLength > 0)
        Math.toDegrees(2 * atan(min(sensor.width, sensor.height) / (2.0 * focalLength)))
    }.getOrDefault(FALLBACK).coerceIn(40.0, 70.0)
}
