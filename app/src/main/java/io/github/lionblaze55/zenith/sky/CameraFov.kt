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
        val cm = context.getSystemService(CameraManager::class.java) ?: return FALLBACK
        // The first back camera is the main one on nearly every phone.
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
            ?: return FALLBACK
        val c = cm.getCameraCharacteristics(id)
        val size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return FALLBACK
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: return FALLBACK
        if (focal <= 0f) return FALLBACK
        Math.toDegrees(2 * atan(min(size.width, size.height) / (2.0 * focal)))
    }.getOrDefault(FALLBACK).coerceIn(40.0, 70.0)
}
