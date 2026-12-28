/*
 * Where you are. Zenith asks Android for an approximate location (city-level is plenty for
 * the sky) without Google Play Services, names it with the Geocoder when the phone has one,
 * and until then guesses from the time zone so the first launch already shows a sensible sky.
 */
package io.github.lionblaze55.zenith.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class Locator(private val context: Context) {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    /** True if you've let Zenith see the phone's approximate location. */
    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** A fresh location if one comes within 15 seconds, else the last known one. Null without permission. */
    @SuppressLint("MissingPermission")
    suspend fun current(): Location? {
        if (!hasPermission()) return null
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 30 * 60_000L) return last
        val provider = providers.firstOrNull { it != LocationManager.PASSIVE_PROVIDER } ?: return last
        val fresh = withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val cancel = CancellationSignal()
                    cont.invokeOnCancellation { cancel.cancel() }
                    lm.getCurrentLocation(provider, cancel, context.mainExecutor) { cont.resume(it) }
                } else {
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(provider, { cont.resume(it) }, context.mainLooper)
                }
            }
        }
        return fresh ?: last
    }

    /** A short name for a place ("Brooklyn, New York"), or null if the phone can't look it up. */
    suspend fun nameOf(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        runCatching {
            @Suppress("DEPRECATION")
            Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()?.let(::shortName)
        }.getOrNull()
    }

    /** Places matching [query], for choosing a location by hand. Empty if the Geocoder isn't available. */
    suspend fun search(query: String): List<Place> = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent() || query.isBlank()) return@withContext emptyList()
        runCatching {
            @Suppress("DEPRECATION")
            Geocoder(context, Locale.getDefault()).getFromLocationName(query, 8).orEmpty()
                .map { Place(it.latitude, it.longitude, shortName(it) ?: query) }
        }.getOrDefault(emptyList())
    }

    private fun shortName(a: Address): String? {
        val parts = listOfNotNull(a.locality ?: a.subAdminArea, a.adminArea ?: a.countryName).distinct()
        return parts.joinToString(", ").ifEmpty { null }
    }

    companion object {
        /** A rough location from the phone's time zone, for before we know better. Add a city to [ZONES] to improve it. */
        fun guessFromTimeZone(): Place {
            val id = TimeZone.getDefault().id
            ZONES[id]?.let { return it }
            // Unknown zone: a point at the zone's longitude, at a typical populated latitude.
            val offsetH = TimeZone.getDefault().rawOffset / 3_600_000.0
            return Place(40.0, offsetH * 15, id.substringAfter('/').replace('_', ' '))
        }

        private val ZONES = mapOf(
            "America/New_York" to Place(40.71, -74.01, "New York"),
            "America/Chicago" to Place(41.88, -87.63, "Chicago"),
            "America/Denver" to Place(39.74, -104.99, "Denver"),
            "America/Phoenix" to Place(33.45, -112.07, "Phoenix"),
            "America/Los_Angeles" to Place(34.05, -118.24, "Los Angeles"),
            "America/Anchorage" to Place(61.22, -149.90, "Anchorage"),
            "Pacific/Honolulu" to Place(21.31, -157.86, "Honolulu"),
            "America/Toronto" to Place(43.65, -79.38, "Toronto"),
            "America/Vancouver" to Place(49.28, -123.12, "Vancouver"),
            "America/Mexico_City" to Place(19.43, -99.13, "Mexico City"),
            "America/Sao_Paulo" to Place(-23.55, -46.63, "São Paulo"),
            "America/Argentina/Buenos_Aires" to Place(-34.60, -58.38, "Buenos Aires"),
            "Europe/London" to Place(51.51, -0.13, "London"),
            "Europe/Dublin" to Place(53.35, -6.26, "Dublin"),
            "Europe/Paris" to Place(48.86, 2.35, "Paris"),
            "Europe/Berlin" to Place(52.52, 13.40, "Berlin"),
            "Europe/Madrid" to Place(40.42, -3.70, "Madrid"),
            "Europe/Rome" to Place(41.90, 12.50, "Rome"),
            "Europe/Amsterdam" to Place(52.37, 4.90, "Amsterdam"),
            "Europe/Stockholm" to Place(59.33, 18.07, "Stockholm"),
            "Europe/Warsaw" to Place(52.23, 21.01, "Warsaw"),
            "Europe/Athens" to Place(37.98, 23.73, "Athens"),
            "Europe/Istanbul" to Place(41.01, 28.98, "Istanbul"),
            "Europe/Moscow" to Place(55.76, 37.62, "Moscow"),
            "Africa/Cairo" to Place(30.04, 31.24, "Cairo"),
            "Africa/Johannesburg" to Place(-26.20, 28.05, "Johannesburg"),
            "Africa/Lagos" to Place(6.52, 3.38, "Lagos"),
            "Africa/Nairobi" to Place(-1.29, 36.82, "Nairobi"),
            "Asia/Dubai" to Place(25.20, 55.27, "Dubai"),
            "Asia/Kolkata" to Place(28.61, 77.21, "New Delhi"),
            "Asia/Bangkok" to Place(13.76, 100.50, "Bangkok"),
            "Asia/Singapore" to Place(1.35, 103.82, "Singapore"),
            "Asia/Shanghai" to Place(31.23, 121.47, "Shanghai"),
            "Asia/Hong_Kong" to Place(22.32, 114.17, "Hong Kong"),
            "Asia/Tokyo" to Place(35.68, 139.69, "Tokyo"),
            "Asia/Seoul" to Place(37.57, 126.98, "Seoul"),
            "Asia/Manila" to Place(14.60, 120.98, "Manila"),
            "Australia/Sydney" to Place(-33.87, 151.21, "Sydney"),
            "Australia/Melbourne" to Place(-37.81, 144.96, "Melbourne"),
            "Australia/Perth" to Place(-31.95, 115.86, "Perth"),
            "Pacific/Auckland" to Place(-36.85, 174.76, "Auckland"),
        )
    }
}
