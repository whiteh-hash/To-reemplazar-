package com.example.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WeatherReport(
    val place: String,
    val tempC: Double,
    val feelsLikeC: Double,
    val humidityPct: Int,
    val windKmh: Double,
    val condition: String,
    val maxC: Double,
    val minC: Double,
    val fetchedAt: Long = System.currentTimeMillis()
)

class WeatherEngine(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun fetchWeather(cityOverride: String = ""): Result<WeatherReport> = withContext(Dispatchers.IO) {
        val coords = resolveCoordinates(cityOverride.trim())
            ?: return@withContext Result.failure(
                IllegalStateException("Indica una ciudad en Ajustes o concede permiso de ubicación para consultar el clima real.")
            )
        val (lat, lon, label) = coords
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
        val req = Request.Builder().url(url).get().build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Open-Meteo HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val current = json.getJSONObject("current")
                val daily = json.optJSONObject("daily")
                val maxC = daily?.optJSONArray("temperature_2m_max")?.optDouble(0, current.optDouble("temperature_2m")) ?: current.optDouble("temperature_2m")
                val minC = daily?.optJSONArray("temperature_2m_min")?.optDouble(0, current.optDouble("temperature_2m")) ?: current.optDouble("temperature_2m")
                WeatherReport(
                    place = label,
                    tempC = current.optDouble("temperature_2m"),
                    feelsLikeC = current.optDouble("apparent_temperature"),
                    humidityPct = current.optInt("relative_humidity_2m"),
                    windKmh = current.optDouble("wind_speed_10m"),
                    condition = wmoToSpanish(current.optInt("weather_code", -1)),
                    maxC = maxC,
                    minC = minC
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveCoordinates(city: String): Triple<Double, Double, String>? {
        if (city.isNotBlank()) {
            val encoded = URLEncoder.encode(city, "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=es&format=json"
            val req = Request.Builder().url(url).get().build()
            val geo = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@use null
                    val first = arr.optJSONObject(0) ?: return@use null
                    val name = first.optString("name")
                    val country = first.optString("country")
                    Triple(
                        first.getDouble("latitude"),
                        first.getDouble("longitude"),
                        listOf(name, country).filter { it.isNotBlank() }.joinToString(", ")
                    )
                }
            }.getOrNull()
            if (geo != null) return geo
        }

        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        val loc = providers.mapNotNull { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        }.maxByOrNull { it.time } ?: return null
        return Triple(loc.latitude, loc.longitude, "Ubicación actual")
    }

    private fun wmoToSpanish(code: Int): String = when (code) {
        0 -> "Despejado"
        1, 2 -> "Parcialmente nublado"
        3 -> "Nublado"
        45, 48 -> "Niebla"
        51, 53, 55 -> "Llovizna"
        61, 63, 65 -> "Lluvia"
        71, 73, 75 -> "Nieve"
        80, 81, 82 -> "Chubascos"
        95, 96, 99 -> "Tormenta"
        else -> "Condición variable"
    }
}
