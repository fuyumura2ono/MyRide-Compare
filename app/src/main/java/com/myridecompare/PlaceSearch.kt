package com.myridecompare

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.LocationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.*

data class PlaceSuggestion(
    val name: String,
    val subtitle: String,
    val distanceKm: Double?,
) {
    /** Exact short label sent to Grab / Maxim / Bolt / inDrive search bars. */
    val searchQuery: String
        get() = name
}

object PlaceSearch {
    // Default bias: Kuala Lumpur city center if GPS last-known location is unavailable
    private const val DEFAULT_LAT = 3.1390
    private const val DEFAULT_LON = 101.6869

    @SuppressLint("MissingPermission")
    fun getBiasLocation(context: Context): Pair<Double, Double> {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (loc != null) loc.latitude to loc.longitude else DEFAULT_LAT to DEFAULT_LON
        } catch (_: Exception) {
            DEFAULT_LAT to DEFAULT_LON
        }
    }

    suspend fun search(context: Context, query: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 3) return@withContext emptyList()
        val (lat, lon) = getBiasLocation(context)

        // Primary: Photon (OpenStreetMap) — free, no API key, typo-tolerant, GPS-biased
        val photonResults = queryPhoton(trimmed, lat, lon)
        if (photonResults.isNotEmpty()) return@withContext photonResults

        // Fallback: Android built-in Geocoder
        queryGeocoder(context, trimmed, lat, lon)
    }

    private fun queryPhoton(query: String, biasLat: Double, biasLon: Double): List<PlaceSuggestion> {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://photon.komoot.io/api/?q=$encoded&limit=6&lang=en&lat=$biasLat&lon=$biasLon")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", "MyRideCompare/1.0")
            }
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val features = JSONObject(body).optJSONArray("features") ?: return emptyList()
            val out = mutableListOf<PlaceSuggestion>()
            for (i in 0 until features.length()) {
                val feat = features.optJSONObject(i) ?: continue
                val props = feat.optJSONObject("properties") ?: continue
                val coords = feat.optJSONObject("geometry")?.optJSONArray("coordinates")
                val country = props.optString("countrycode", "").uppercase(Locale.US)
                if (country.isNotBlank() && country != "MY") continue

                val streetLine = listOf(props.optString("housenumber"), props.optString("street"))
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                val name = props.optString("name").ifBlank { streetLine }
                if (name.isBlank()) continue

                val subtitle = listOf(
                    if (name != streetLine) streetLine else "",
                    props.optString("district"),
                    props.optString("city"),
                    props.optString("state"),
                ).filter { it.isNotBlank() }.distinct().joinToString(", ")

                val distKm = if (coords != null && coords.length() >= 2) {
                    haversineKm(biasLat, biasLon, coords.getDouble(1), coords.getDouble(0))
                } else null

                out.add(PlaceSuggestion(name = name, subtitle = subtitle, distanceKm = distKm))
            }
            out.distinctBy { it.name.lowercase() to it.subtitle.lowercase() }
                .sortedBy { it.distanceKm ?: Double.MAX_VALUE }
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun queryGeocoder(
        context: Context,
        query: String,
        biasLat: Double,
        biasLon: Double,
    ): List<PlaceSuggestion> {
        return try {
            val list = Geocoder(context, Locale.ENGLISH).getFromLocationName("$query, Malaysia", 5)
                ?: return emptyList()
            list.mapNotNull { addr ->
                val name = addr.featureName?.takeIf { it.isNotBlank() } ?: addr.thoroughfare ?: return@mapNotNull null
                val sub = listOfNotNull(addr.subLocality, addr.locality, addr.adminArea)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(", ")
                val dist = if (addr.hasLatitude() && addr.hasLongitude()) {
                    haversineKm(biasLat, biasLon, addr.latitude, addr.longitude)
                } else null
                PlaceSuggestion(name = name, subtitle = sub, distanceKm = dist)
            }.sortedBy { it.distanceKm ?: Double.MAX_VALUE }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}
