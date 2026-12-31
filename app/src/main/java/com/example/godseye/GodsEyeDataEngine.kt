package com.example.godseye

import com.example.brain.EventSeverity
import com.example.brain.EventSubsystem
import com.example.brain.OpenJarvisEventBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Real keyless telemetry fetcher for God's Eye 16:9 View.
 * Sources (all public, no API keys required):
 * - USGS Earthquake Hazards GeoJSON feed
 * - adsb.lol (with OpenSky Network fallback) for live ADS-B traffic
 * - CelesTrak orbital stations JSON (GP catalog)
 * - NASA EONET v3 open natural hazards
 * - Launch Library 2 upcoming orbital launches
 *
 * Strictly honest: never synthesizes fake points when a feed is offline or rate-limited.
 */
class GodsEyeDataEngine {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .build()

    private data class CachedFeed(
        val fetchedAtMs: Long,
        val entities: List<GodsEyeEntity>,
        val status: LayerStatus
    )

    private val cache = ConcurrentHashMap<String, CachedFeed>()

    data class FetchBundle(
        val entities: List<GodsEyeEntity>,
        val statuses: Map<GodsEyeLayer, LayerStatus>
    )

    suspend fun fetchLayers(
        region: GeoRegion,
        layers: Set<GodsEyeLayer>,
        forceRefresh: Boolean = false
    ): FetchBundle = coroutineScope {
        val jobs = layers.map { layer ->
            async(Dispatchers.IO) {
                fetchSingleLayer(layer, region, forceRefresh)
            }
        }
        val results = jobs.awaitAll()
        val allEntities = results.flatMap { it.entities }
        val statusMap = results.associate { it.status.layer to it.status }
        val okCount = statusMap.values.count { it.ok }
        OpenJarvisEventBus.emit(
            subsystem = EventSubsystem.GODSEYE,
            title = "Capas actualizadas (${region.code})",
            detail = "${allEntities.size} entidades · $okCount/${statusMap.size} feeds activos",
            severity = if (okCount > 0) EventSeverity.NOMINAL else EventSeverity.WARNING
        )
        FetchBundle(entities = allEntities, statuses = statusMap)
    }

    private fun fetchSingleLayer(
        layer: GodsEyeLayer,
        region: GeoRegion,
        forceRefresh: Boolean
    ): CachedFeed {
        val cacheKey = "${layer.name}:${if (layer == GodsEyeLayer.FLIGHTS) region.code else "GLOBAL"}"
        val ttl = when (layer) {
            GodsEyeLayer.FLIGHTS -> 90_000L
            GodsEyeLayer.QUAKES -> 3 * 60_000L
            GodsEyeLayer.HAZARDS, GodsEyeLayer.SATELLITES, GodsEyeLayer.LAUNCHES -> 10 * 60_000L
        }
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = cache[cacheKey]
            if (cached != null && now - cached.fetchedAtMs < ttl) {
                return cached.copy(status = cached.status.copy(fromCache = true))
            }
        }

        val start = System.currentTimeMillis()
        val result = runCatching {
            when (layer) {
                GodsEyeLayer.QUAKES -> fetchUsgsQuakes(region)
                GodsEyeLayer.FLIGHTS -> fetchFlights(region)
                GodsEyeLayer.SATELLITES -> fetchCelestrakStations()
                GodsEyeLayer.HAZARDS -> fetchNasaEonetHazards(region)
                GodsEyeLayer.LAUNCHES -> fetchUpcomingLaunches()
            }
        }
        val elapsed = System.currentTimeMillis() - start

        val feed = result.getOrElse { error ->
            val note = error.message?.take(80) ?: "Sin respuesta del proveedor"
            OpenJarvisEventBus.emit(
                subsystem = EventSubsystem.GODSEYE,
                title = "Feed ${layer.label} sin datos",
                detail = note,
                latencyMs = elapsed,
                severity = EventSeverity.WARNING
            )
            return CachedFeed(
                fetchedAtMs = now,
                entities = emptyList(),
                status = LayerStatus(
                    layer = layer,
                    count = 0,
                    ok = false,
                    latencyMs = elapsed,
                    note = note
                )
            )
        }

        val cached = CachedFeed(
            fetchedAtMs = now,
            entities = feed.first,
            status = LayerStatus(
                layer = layer,
                count = feed.first.size,
                ok = true,
                latencyMs = elapsed,
                fromCache = false,
                note = feed.second
            )
        )
        cache[cacheKey] = cached
        return cached
    }

    private fun fetchUsgsQuakes(region: GeoRegion): Pair<List<GodsEyeEntity>, String> {
        val url = "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/all_day.geojson"
        val body = httpGet(url)
        val features = JSONObject(body).optJSONArray("features") ?: JSONArray()
        val regional = mutableListOf<GodsEyeEntity>()
        val globalNotable = mutableListOf<GodsEyeEntity>()

        for (i in 0 until features.length()) {
            val feat = features.optJSONObject(i) ?: continue
            val props = feat.optJSONObject("properties") ?: continue
            val geom = feat.optJSONObject("geometry") ?: continue
            val coords = geom.optJSONArray("coordinates") ?: continue
            if (coords.length() < 2) continue
            val lon = coords.optDouble(0, Double.NaN)
            val lat = coords.optDouble(1, Double.NaN)
            val depthKm = coords.optDouble(2, 0.0)
            if (lon.isNaN() || lat.isNaN()) continue
            val mag = props.optDouble("mag", 0.0)
            val place = props.optString("place").ifBlank { "Ubicación sísmica" }
            val id = feat.optString("id").ifBlank { "quake_$i" }
            val link = props.optString("url")
            val timeMs = props.optLong("time", 0L)

            val entity = GodsEyeEntity(
                id = "usgs_$id",
                layer = GodsEyeLayer.QUAKES,
                label = "M${"%.1f".format(mag)}",
                detail = place,
                lat = lat,
                lon = lon,
                altitudeKm = -depthKm.coerceAtLeast(0.0),
                sourceName = "USGS",
                sourceUrl = link,
                magnitudeOrSpeed = "M${"%.1f".format(mag)} · ${"%.0f".format(depthKm)} km prof.",
                timestampMs = timeMs
            )

            if (isInsideBbox(lat, lon, region.bbox, padDeg = 3.0)) {
                regional += entity
            } else if (mag >= 4.2) {
                globalNotable += entity
            }
        }

        val combined = if (region.code == "WORLD") {
            (regional + globalNotable).sortedByDescending { it.label.drop(1).toDoubleOrNull() ?: 0.0 }.take(60)
        } else {
            val sortedLocal = regional.sortedByDescending { it.label.drop(1).toDoubleOrNull() ?: 0.0 }.take(40)
            val extra = if (sortedLocal.size < 8) globalNotable.take(15) else emptyList()
            sortedLocal + extra
        }

        val note = if (region.code == "WORLD") {
            "${combined.size} sismos (24h)"
        } else {
            "${regional.size} en ${region.name} (24h)"
        }
        return combined to note
    }

    private fun fetchFlights(region: GeoRegion): Pair<List<GodsEyeEntity>, String> {
        val lat = region.lat
        val lon = region.lon
        val distNm = if (region.code == "WORLD") 250 else 250
        val adsbResult = runCatching {
            val url = "https://api.adsb.lol/v2/lat/$lat/lon/$lon/dist/$distNm"
            val body = httpGet(url)
            parseAdsbLol(body)
        }
        if (adsbResult.isSuccess && adsbResult.getOrNull().orEmpty().isNotEmpty()) {
            val list = adsbResult.getOrThrow().take(45)
            return list to "${list.size} vuelos vía adsb.lol"
        }

        // OpenSky Network fallback using region bbox
        val (lomin, lamin, lomax, lamax) = region.bbox
        val openSkyUrl = if (region.code == "WORLD") {
            "https://opensky-network.org/api/states/all"
        } else {
            "https://opensky-network.org/api/states/all?lamin=$lamin&lomin=$lomin&lamax=$lamax&lomax=$lomax"
        }
        val body = httpGet(openSkyUrl)
        val states = JSONObject(body).optJSONArray("states") ?: JSONArray()
        val list = mutableListOf<GodsEyeEntity>()
        for (i in 0 until states.length()) {
            if (list.size >= 45) break
            val row = states.optJSONArray(i) ?: continue
            val callsign = row.optString(1).trim().ifBlank { row.optString(0).trim() }
            val country = row.optString(2).trim()
            val fLon = row.optDouble(5, Double.NaN)
            val fLat = row.optDouble(6, Double.NaN)
            val baroAltM = row.optDouble(7, 0.0)
            val velMs = row.optDouble(9, 0.0)
            if (fLat.isNaN() || fLon.isNaN()) continue
            val kts = (velMs * 1.94384).toInt()
            list += GodsEyeEntity(
                id = "osky_${row.optString(0)}_$i",
                layer = GodsEyeLayer.FLIGHTS,
                label = callsign.ifBlank { "FLT" },
                detail = if (country.isNotBlank()) "Origen: $country" else "Aeronave en vuelo",
                lat = fLat,
                lon = fLon,
                altitudeKm = baroAltM / 1000.0,
                sourceName = "OpenSky",
                sourceUrl = "https://opensky-network.org",
                magnitudeOrSpeed = "${(baroAltM / 1000.0).let { "%.1f".format(it) }} km · $kts kt"
            )
        }
        return list to "${list.size} vuelos vía OpenSky"
    }

    private fun parseAdsbLol(body: String): List<GodsEyeEntity> {
        val ac = JSONObject(body).optJSONArray("ac") ?: return emptyList()
        val out = mutableListOf<GodsEyeEntity>()
        for (i in 0 until ac.length()) {
            if (out.size >= 45) break
            val obj = ac.optJSONObject(i) ?: continue
            val lat = obj.optDouble("lat", Double.NaN)
            val lon = obj.optDouble("lon", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) continue
            val flight = obj.optString("flight").trim().ifBlank { obj.optString("hex").uppercase() }
            val altFt = obj.optDouble("alt_baro", Double.NaN)
            val gsKt = obj.optDouble("gs", 0.0)
            val desc = obj.optString("desc").trim().ifBlank { obj.optString("t").trim() }
            val altKm = if (altFt.isNaN()) 0.0 else altFt * 0.0003048
            out += GodsEyeEntity(
                id = "adsb_${obj.optString("hex")}_$i",
                layer = GodsEyeLayer.FLIGHTS,
                label = flight,
                detail = desc.ifBlank { "Tráfico ADS-B en vivo" },
                lat = lat,
                lon = lon,
                altitudeKm = altKm,
                sourceName = "adsb.lol",
                sourceUrl = "https://adsb.lol",
                magnitudeOrSpeed = if (altFt.isNaN()) "${gsKt.toInt()} kt" else "${altFt.toInt()} ft · ${gsKt.toInt()} kt"
            )
        }
        return out
    }

    private fun fetchCelestrakStations(): Pair<List<GodsEyeEntity>, String> {
        val url = "https://celestrak.org/NORAD/elements/gp.php?GROUP=stations&FORMAT=json"
        val body = httpGet(url)
        val arr = JSONArray(body)
        val out = mutableListOf<GodsEyeEntity>()
        val count = minOf(arr.length(), 14)
        for (i in 0 until count) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("OBJECT_NAME").trim().ifBlank { "STATION" }
            val norad = obj.optString("NORAD_CAT_ID").trim()
            val incDeg = obj.optDouble("INCLINATION", 51.6)
            val raanDeg = obj.optDouble("RA_OF_ASC_NODE", 0.0)
            val meanAnom = obj.optDouble("MEAN_ANOMALY", 0.0)
            val epoch = obj.optString("EPOCH")

            // Note: Honest approximate ground-track seed from GP inclination/RAAN for visualization.
            val phaseRad = Math.toRadians((meanAnom + (System.currentTimeMillis() / 15_000L) % 360))
            val approxLat = (incDeg * kotlin.math.sin(phaseRad)).coerceIn(-78.0, 78.0)
            val rawLon = ((raanDeg + meanAnom - (System.currentTimeMillis() / 240_000L) % 360) % 360.0)
            val approxLon = if (rawLon > 180.0) rawLon - 360.0 else if (rawLon < -180.0) rawLon + 360.0 else rawLon

            out += GodsEyeEntity(
                id = "cel_$norad",
                layer = GodsEyeLayer.SATELLITES,
                label = name.take(18),
                detail = "NORAD $norad · Inc ${"%.1f".format(incDeg)}° · Época ${epoch.take(16)} (proyección orbital aprox.)",
                lat = approxLat,
                lon = approxLon,
                altitudeKm = 408.0,
                sourceName = "CelesTrak",
                sourceUrl = "https://celestrak.org/NORAD/elements/gp.php?CATNR=$norad&FORMAT=TLE",
                magnitudeOrSpeed = "LEO · ~${"%.1f".format(incDeg)}°"
            )
        }
        return out to "${out.size} estaciones orbitales"
    }

    private fun fetchNasaEonetHazards(region: GeoRegion): Pair<List<GodsEyeEntity>, String> {
        val url = "https://eonet.gsfc.nasa.gov/api/v3/events?status=open&limit=30"
        val body = httpGet(url)
        val events = JSONObject(body).optJSONArray("events") ?: JSONArray()
        val out = mutableListOf<GodsEyeEntity>()
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val title = ev.optString("title").trim().ifBlank { "Evento natural" }
            val cats = ev.optJSONArray("categories")
            val category = cats?.optJSONObject(0)?.optString("title").orEmpty().ifBlank { "Amenaza" }
            val geomArr = ev.optJSONArray("geometry") ?: continue
            if (geomArr.length() == 0) continue
            val latest = geomArr.optJSONObject(geomArr.length() - 1) ?: continue
            val coords = latest.optJSONArray("coordinates") ?: continue
            if (coords.length() < 2) continue
            val lon = coords.optDouble(0, Double.NaN)
            val lat = coords.optDouble(1, Double.NaN)
            if (lon.isNaN() || lat.isNaN()) continue
            val id = ev.optString("id").ifBlank { "eonet_$i" }
            val link = ev.optString("link")

            out += GodsEyeEntity(
                id = "eonet_$id",
                layer = GodsEyeLayer.HAZARDS,
                label = category.take(18),
                detail = title,
                lat = lat,
                lon = lon,
                sourceName = "NASA EONET",
                sourceUrl = link,
                magnitudeOrSpeed = category
            )
        }
        val regional = out.filter { isInsideBbox(it.lat, it.lon, region.bbox, padDeg = 6.0) }
        val final = if (region.code == "WORLD" || regional.isEmpty()) out.take(28) else (regional + out.filter { it !in regional }.take(10))
        return final to "${final.size} eventos EONET abiertos"
    }

    private fun fetchUpcomingLaunches(): Pair<List<GodsEyeEntity>, String> {
        val url = "https://ll.thespacedevs.com/2.2.0/launch/upcoming/?limit=8"
        val body = httpGet(url)
        val results = JSONObject(body).optJSONArray("results") ?: JSONArray()
        val out = mutableListOf<GodsEyeEntity>()
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val name = item.optString("name").trim().ifBlank { "Lanzamiento" }
            val net = item.optString("net").take(16).replace("T", " ")
            val pad = item.optJSONObject("pad") ?: continue
            val lat = pad.optString("latitude").toDoubleOrNull() ?: continue
            val lon = pad.optString("longitude").toDoubleOrNull() ?: continue
            val locName = pad.optJSONObject("location")?.optString("name").orEmpty()
            val statusName = item.optJSONObject("status")?.optString("abbrev").orEmpty()
            out += GodsEyeEntity(
                id = "ll2_${item.optString("id")}",
                layer = GodsEyeLayer.LAUNCHES,
                label = name.substringBefore("|").trim().take(20),
                detail = "$name · NET $net UTC · $locName",
                lat = lat,
                lon = lon,
                sourceName = "Launch Library 2",
                sourceUrl = item.optString("url"),
                magnitudeOrSpeed = statusName.ifBlank { net }
            )
        }
        return out to "${out.size} próximos lanzamientos"
    }

    private fun httpGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "CAPITAIN-Android/1.0")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun isInsideBbox(lat: Double, lon: Double, bbox: List<Double>, padDeg: Double): Boolean {
        if (bbox.size < 4) return true
        val minLon = bbox[0] - padDeg
        val minLat = bbox[1] - padDeg
        val maxLon = bbox[2] + padDeg
        val maxLat = bbox[3] + padDeg
        if (abs(maxLon - minLon) >= 340.0) return true
        return lat in minLat..maxLat && lon in minLon..maxLon
    }
}
