package ru.orenburg.assistant.domain

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Геолокация для формы обращения: координаты по GPS/сети и обратное геокодирование
 * в читаемый адрес (улица, дом, город), который подставляется в поле «Местоположение».
 */
object Geo {
    private fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Последняя известная позиция из любого провайдера (берём самую свежую). */
    @SuppressLint("MissingPermission")
    fun lastKnown(ctx: Context): Location? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var best: Location? = null
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            val l = try {
                lm.getLastKnownLocation(p)
            } catch (e: Exception) {
                null
            } ?: continue
            if (best == null || l.time > best.time) best = l
        }
        return best
    }

    /**
     * Текущая позиция: свежий lastKnown (до 5 минут), иначе ждём одно обновление
     * от GPS/сети (до 7 секунд); в крайнем случае — устаревший lastKnown.
     */
    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context): Location? {
        val known = lastKnown(ctx)
        if (known != null && System.currentTimeMillis() - known.time < 5 * 60_000) return known
        if (!hasPermission(ctx)) return known
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return known
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return known
        }
        val fresh = withTimeoutOrNull(7_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        try {
                            lm.removeUpdates(this)
                        } catch (_: Exception) {
                        }
                        if (cont.isActive) cont.resume(location)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                try {
                    lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    cont.invokeOnCancellation {
                        try {
                            lm.removeUpdates(listener)
                        } catch (_: Exception) {
                        }
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
        return fresh ?: known
    }

    /** Координаты → адрес: «ул. Промысловая, 12, Оренбург, Оренбургская область». */
    @Suppress("DEPRECATION")
    suspend fun address(ctx: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext null
            val geocoder = Geocoder(ctx, Locale("ru", "RU"))
            val a = geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() ?: return@withContext null

            // thoroughfare = улица, subThoroughfare = номер дома
            val street = a.thoroughfare
            val house = a.subThoroughfare
            val streetLine = if (street != null && house != null) {
                "$street, $house"
            } else {
                street
            }

            val city = a.locality ?: a.subAdminArea

            listOfNotNull(streetLine, city, a.adminArea)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(", ")
        } catch (e: Exception) {
            null
        }
    }
}