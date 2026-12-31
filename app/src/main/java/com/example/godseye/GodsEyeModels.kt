package com.example.godseye

import androidx.compose.runtime.Immutable
import java.text.Normalizer
import java.util.Locale

@Immutable
enum class GodsEyeLayer(
    val label: String,
    val shortLabel: String,
    val sourceLabel: String
) {
    QUAKES("Sismos", "SIS", "USGS"),
    FLIGHTS("Vuelos", "VUE", "adsb.lol / OpenSky"),
    SATELLITES("Órbita", "SAT", "CelesTrak"),
    HAZARDS("Amenazas", "AME", "NASA EONET"),
    LAUNCHES("Lanzamientos", "LAN", "Launch Library 2")
}

@Immutable
enum class GodsEyeShaderMode(val label: String) {
    NORMAL("Táctico"),
    FLIR("FLIR"),
    NVG("NVG"),
    CRT("CRT")
}

@Immutable
data class GeoRegion(
    val code: String,
    val name: String,
    val aliases: List<String>,
    val lat: Double,
    val lon: Double,
    val zoom: Float,
    /** [minLon, minLat, maxLon, maxLat] */
    val bbox: List<Double>,
    /** Simplified polygon ring in (lon, lat) degrees */
    val outline: List<Pair<Double, Double>>
)

@Immutable
data class GodsEyeEntity(
    val id: String,
    val layer: GodsEyeLayer,
    val label: String,
    val detail: String,
    val lat: Double,
    val lon: Double,
    val altitudeKm: Double = 0.0,
    val sourceName: String,
    val sourceUrl: String = "",
    val magnitudeOrSpeed: String = "",
    val timestampMs: Long = 0L
)

@Immutable
data class LayerStatus(
    val layer: GodsEyeLayer,
    val count: Int = 0,
    val ok: Boolean = true,
    val latencyMs: Long = 0L,
    val fromCache: Boolean = false,
    val note: String = ""
)

@Immutable
data class GodsEyeState(
    val active: Boolean = false,
    val region: GeoRegion = GeoCatalog.GLOBAL,
    val activeLayers: Set<GodsEyeLayer> = setOf(
        GodsEyeLayer.QUAKES,
        GodsEyeLayer.FLIGHTS,
        GodsEyeLayer.HAZARDS
    ),
    val shaderMode: GodsEyeShaderMode = GodsEyeShaderMode.NORMAL,
    val entities: List<GodsEyeEntity> = emptyList(),
    val layerStatuses: Map<GodsEyeLayer, LayerStatus> = emptyMap(),
    val selectedEntity: GodsEyeEntity? = null,
    val isLoading: Boolean = false,
    val isExpanded: Boolean = false,
    val use3DGlobe: Boolean = true,
    val lastUpdatedMs: Long = 0L,
    val statusBanner: String = "",
    val styleUrlName: String = "normal"
) {
    val visibleEntities: List<GodsEyeEntity>
        get() = entities.filter { it.layer in activeLayers }

    /**
     * Exact official God's Eye View share-link format verified from
     * bilawalsidhu/gods-eye-view (src/sharelink.js & src/view/index.js).
     */
    val officialUrl: String
        get() {
            val altMeters = when {
                region.code == "WORLD" -> 16_500_000
                region.zoom >= 6.0f -> 850_000
                region.zoom >= 4.5f -> 2_100_000
                else -> 4_800_000
            }
            val safeStyle = styleUrlName.takeIf {
                it in setOf("normal", "crt", "nvg", "flir", "anime", "noir")
            } ?: "normal"
            return "https://app.godseyeview.ai/#lat=${"%.4f".format(java.util.Locale.US, region.lat)}" +
                "&lon=${"%.4f".format(java.util.Locale.US, region.lon)}" +
                "&alt=$altMeters&heading=0&pitch=-75&style=$safeStyle&hud=tactical&hv=1&map=esri-imagery"
        }
}

object GeoCatalog {
    val GLOBAL = GeoRegion(
        code = "WORLD",
        name = "Panorama Global",
        aliases = listOf("mundo", "global", "planeta", "tierra", "world", "gods eye", "god's eye", "god eye"),
        lat = 20.0,
        lon = -15.0,
        zoom = 1.0f,
        bbox = listOf(-170.0, -55.0, 175.0, 72.0),
        outline = emptyList()
    )

    val REGIONS: List<GeoRegion> = listOf(
        GeoRegion(
            code = "USA",
            name = "Estados Unidos",
            aliases = listOf("estados unidos", "eeuu", "ee.uu", "usa", "us", "united states", "norteamerica", "norte america"),
            lat = 39.5,
            lon = -98.35,
            zoom = 3.2f,
            bbox = listOf(-125.0, 24.4, -66.9, 49.4),
            outline = listOf(
                -124.7 to 48.4, -117.0 to 49.0, -95.0 to 49.0, -83.0 to 45.8,
                -75.0 to 45.0, -67.0 to 47.0, -70.0 to 41.5, -75.5 to 36.0,
                -80.2 to 25.1, -82.7 to 27.5, -89.2 to 29.0, -97.1 to 26.0,
                -106.5 to 31.8, -117.1 to 32.5, -122.4 to 37.8, -124.5 to 43.0,
                -124.7 to 48.4
            )
        ),
        GeoRegion(
            code = "MEX",
            name = "México",
            aliases = listOf("mexico", "méxico", "cdmx", "ciudad de mexico"),
            lat = 23.6,
            lon = -102.5,
            zoom = 3.8f,
            bbox = listOf(-118.4, 14.5, -86.7, 32.7),
            outline = listOf(
                -117.1 to 32.5, -106.5 to 31.8, -97.1 to 26.0, -96.0 to 19.2,
                -90.5 to 21.0, -86.8 to 21.1, -88.5 to 18.0, -92.2 to 14.5,
                -105.0 to 19.5, -110.5 to 24.5, -114.8 to 31.5, -117.1 to 32.5
            )
        ),
        GeoRegion(
            code = "HTI",
            name = "Haití",
            aliases = listOf("haiti", "haití", "puerto principe", "port au prince"),
            lat = 18.97,
            lon = -72.28,
            zoom = 7.0f,
            bbox = listOf(-74.5, 18.0, -71.6, 20.1),
            outline = listOf(
                -74.4 to 18.4, -73.4 to 19.9, -71.7 to 19.9, -71.7 to 18.0,
                -72.6 to 18.2, -74.4 to 18.4
            )
        ),
        GeoRegion(
            code = "DOM",
            name = "República Dominicana",
            aliases = listOf("republica dominicana", "república dominicana", "santo domingo", "dominicana", "rd"),
            lat = 18.74,
            lon = -70.16,
            zoom = 6.8f,
            bbox = listOf(-72.0, 17.5, -68.3, 19.95),
            outline = listOf(
                -71.7 to 19.9, -68.3 to 18.7, -68.6 to 18.2, -71.7 to 17.6, -71.7 to 19.9
            )
        ),
        GeoRegion(
            code = "CUB",
            name = "Cuba",
            aliases = listOf("cuba", "la habana", "habana"),
            lat = 21.52,
            lon = -77.78,
            zoom = 5.4f,
            bbox = listOf(-85.0, 19.8, -74.1, 23.3),
            outline = listOf(
                -84.9 to 21.9, -82.3 to 23.1, -77.0 to 21.8, -74.2 to 20.2,
                -77.6 to 19.8, -81.8 to 22.0, -84.9 to 21.9
            )
        ),
        GeoRegion(
            code = "COL",
            name = "Colombia",
            aliases = listOf("colombia", "bogota", "bogotá", "medellin"),
            lat = 4.57,
            lon = -74.29,
            zoom = 4.6f,
            bbox = listOf(-79.0, -4.2, -66.8, 12.5),
            outline = listOf(
                -77.8 to 8.4, -71.1 to 12.4, -67.0 to 2.0, -69.9 to -4.2,
                -75.0 to -0.1, -79.0 to 1.4, -77.8 to 8.4
            )
        ),
        GeoRegion(
            code = "VEN",
            name = "Venezuela",
            aliases = listOf("venezuela", "caracas"),
            lat = 6.42,
            lon = -66.59,
            zoom = 4.7f,
            bbox = listOf(-73.4, 0.6, -59.8, 12.2),
            outline = listOf(
                -72.8 to 11.8, -62.0 to 10.6, -60.0 to 7.8, -61.5 to 4.5,
                -66.9 to 1.2, -73.0 to 7.0, -72.8 to 11.8
            )
        ),
        GeoRegion(
            code = "PER",
            name = "Perú",
            aliases = listOf("peru", "perú", "lima"),
            lat = -9.19,
            lon = -75.01,
            zoom = 4.3f,
            bbox = listOf(-81.4, -18.4, -68.6, 0.0),
            outline = listOf(
                -81.3 to -4.5, -75.0 to -0.1, -69.9 to -4.2, -68.7 to -14.0,
                -70.5 to -18.3, -76.5 to -14.0, -81.3 to -4.5
            )
        ),
        GeoRegion(
            code = "CHL",
            name = "Chile",
            aliases = listOf("chile", "santiago"),
            lat = -35.67,
            lon = -71.54,
            zoom = 3.6f,
            bbox = listOf(-75.7, -55.9, -66.4, -17.5),
            outline = listOf(
                -70.4 to -18.3, -67.0 to -23.0, -70.0 to -33.5, -72.0 to -45.0,
                -68.0 to -55.0, -74.5 to -52.0, -73.0 to -36.0, -70.4 to -18.3
            )
        ),
        GeoRegion(
            code = "ARG",
            name = "Argentina",
            aliases = listOf("argentina", "buenos aires"),
            lat = -38.42,
            lon = -63.62,
            zoom = 3.4f,
            bbox = listOf(-73.6, -55.1, -53.6, -21.8),
            outline = listOf(
                -66.5 to -22.0, -54.0 to -26.0, -57.5 to -35.0, -64.0 to -42.0,
                -67.5 to -55.0, -72.0 to -50.0, -70.0 to -33.5, -66.5 to -22.0
            )
        ),
        GeoRegion(
            code = "BRA",
            name = "Brasil",
            aliases = listOf("brasil", "brazil", "rio", "sao paulo", "brasilia"),
            lat = -14.23,
            lon = -51.92,
            zoom = 3.1f,
            bbox = listOf(-73.9, -33.7, -34.8, 5.2),
            outline = listOf(
                -60.0 to 5.0, -50.0 to 1.5, -35.0 to -6.0, -38.5 to -13.0,
                -41.0 to -22.9, -53.5 to -33.5, -58.0 to -25.0, -69.9 to -10.5,
                -73.0 to -4.0, -60.0 to 5.0
            )
        ),
        GeoRegion(
            code = "CAN",
            name = "Canadá",
            aliases = listOf("canada", "canadá", "toronto", "ottawa"),
            lat = 56.13,
            lon = -106.35,
            zoom = 2.6f,
            bbox = listOf(-141.0, 41.7, -52.6, 75.0),
            outline = listOf(
                -141.0 to 69.5, -95.0 to 70.0, -64.0 to 60.0, -53.0 to 47.0,
                -67.0 to 45.0, -83.0 to 42.5, -95.0 to 49.0, -124.7 to 49.0,
                -141.0 to 60.0, -141.0 to 69.5
            )
        ),
        GeoRegion(
            code = "ESP",
            name = "España",
            aliases = listOf("espana", "españa", "spain", "madrid", "barcelona"),
            lat = 40.46,
            lon = -3.75,
            zoom = 5.0f,
            bbox = listOf(-9.3, 35.9, 4.3, 43.8),
            outline = listOf(
                -9.2 to 43.0, -1.8 to 43.4, 3.2 to 42.4, -0.4 to 38.0,
                -5.6 to 36.0, -7.4 to 37.2, -9.2 to 43.0
            )
        ),
        GeoRegion(
            code = "FRA",
            name = "Francia",
            aliases = listOf("francia", "france", "paris", "parís"),
            lat = 46.23,
            lon = 2.21,
            zoom = 4.9f,
            bbox = listOf(-5.1, 41.3, 9.6, 51.1),
            outline = listOf(
                -4.5 to 48.5, 2.5 to 51.0, 8.2 to 49.0, 7.2 to 43.8,
                3.0 to 42.5, -1.8 to 43.4, -4.5 to 48.5
            )
        ),
        GeoRegion(
            code = "GBR",
            name = "Reino Unido",
            aliases = listOf("reino unido", "uk", "inglaterra", "londres", "united kingdom"),
            lat = 54.0,
            lon = -2.5,
            zoom = 5.1f,
            bbox = listOf(-8.6, 49.9, 1.8, 59.0),
            outline = listOf(
                -5.8 to 58.6, -1.8 to 57.5, 1.7 to 52.5, -0.2 to 50.8,
                -5.5 to 50.1, -4.8 to 54.0, -5.8 to 58.6
            )
        ),
        GeoRegion(
            code = "DEU",
            name = "Alemania",
            aliases = listOf("alemania", "germany", "berlin", "berlín"),
            lat = 51.16,
            lon = 10.45,
            zoom = 5.0f,
            bbox = listOf(5.8, 47.2, 15.1, 55.1),
            outline = listOf(
                8.5 to 54.8, 14.2 to 53.9, 15.0 to 51.0, 12.9 to 47.5,
                7.6 to 47.6, 6.0 to 50.8, 8.5 to 54.8
            )
        ),
        GeoRegion(
            code = "UKR",
            name = "Ucrania",
            aliases = listOf("ucrania", "ukraine", "kiev", "kyiv"),
            lat = 48.38,
            lon = 31.17,
            zoom = 4.6f,
            bbox = listOf(22.1, 44.3, 40.2, 52.4),
            outline = listOf(
                23.5 to 51.6, 33.5 to 52.2, 40.1 to 49.5, 36.5 to 45.0,
                29.5 to 45.3, 22.2 to 48.2, 23.5 to 51.6
            )
        ),
        GeoRegion(
            code = "RUS",
            name = "Rusia",
            aliases = listOf("rusia", "russia", "moscu", "moscú"),
            lat = 61.52,
            lon = 90.0,
            zoom = 2.0f,
            bbox = listOf(27.0, 41.2, 175.0, 76.0),
            outline = listOf(
                30.0 to 69.0, 70.0 to 73.0, 140.0 to 72.0, 172.0 to 66.0,
                140.0 to 46.0, 95.0 to 50.0, 45.0 to 44.0, 30.0 to 60.0, 30.0 to 69.0
            )
        ),
        GeoRegion(
            code = "CHN",
            name = "China",
            aliases = listOf("china", "beijing", "pekin", "pekín", "shanghai"),
            lat = 35.86,
            lon = 104.19,
            zoom = 3.2f,
            bbox = listOf(73.5, 18.2, 134.8, 53.6),
            outline = listOf(
                87.0 to 49.0, 121.0 to 53.2, 134.5 to 48.0, 121.5 to 31.2,
                114.0 to 22.3, 100.0 to 21.5, 79.0 to 34.0, 73.6 to 39.5, 87.0 to 49.0
            )
        ),
        GeoRegion(
            code = "JPN",
            name = "Japón",
            aliases = listOf("japon", "japón", "japan", "tokio", "tokyo"),
            lat = 36.20,
            lon = 138.25,
            zoom = 4.6f,
            bbox = listOf(129.0, 30.5, 146.0, 45.6),
            outline = listOf(
                141.5 to 45.4, 145.5 to 43.3, 141.0 to 38.0, 139.8 to 35.5,
                130.0 to 31.2, 130.5 to 33.8, 139.8 to 40.5, 141.5 to 45.4
            )
        ),
        GeoRegion(
            code = "IND",
            name = "India",
            aliases = listOf("india", "nueva delhi", "delhi", "mumbai"),
            lat = 20.59,
            lon = 78.96,
            zoom = 3.8f,
            bbox = listOf(68.1, 6.7, 97.4, 35.5),
            outline = listOf(
                74.5 to 34.5, 89.0 to 27.5, 97.0 to 28.0, 88.0 to 21.5,
                77.5 to 8.1, 72.5 to 21.5, 68.5 to 23.8, 74.5 to 34.5
            )
        ),
        GeoRegion(
            code = "ISR",
            name = "Oriente Medio",
            aliases = listOf("oriente medio", "medio oriente", "israel", "gaza", "iran", "irán", "palestina", "middle east"),
            lat = 31.5,
            lon = 36.0,
            zoom = 5.0f,
            bbox = listOf(29.0, 24.0, 62.0, 38.5),
            outline = listOf(
                34.2 to 31.2, 35.6 to 33.3, 35.9 to 32.7, 35.3 to 29.5, 34.2 to 31.2
            )
        )
    )

    private val GEO_TRIGGER_TERMS = listOf(
        "sismo", "sismos", "terremoto", "terremotos", "earthquake",
        "vuelo", "vuelos", "avion", "aviones", "tráfico aéreo", "trafico aereo", "radar",
        "satelite", "satélite", "satelites", "satélites", "iss", "orbita", "órbita",
        "lanzamiento", "cohete", "spacex",
        "huracan", "huracán", "tormenta", "incendio", "volcan", "volcán", "desastre", "alerta",
        "mapa", "globo", "geopolit", "frontera", "region", "región", "pais", "país",
        "coordenada", "god's eye", "gods eye", "god eye", "godseye", "vista de dios", "ojo de dios"
    )

    fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "").trim()
    }

    fun findRegionInText(raw: String): GeoRegion? {
        val norm = normalize(raw)
        if (norm.isBlank()) return null

        // Check specific countries first (longest aliases first for precision)
        val sorted = REGIONS.flatMap { region ->
            region.aliases.map { alias -> normalize(alias) to region }
        }.sortedByDescending { it.first.length }

        for ((alias, region) in sorted) {
            if (alias.length <= 2) {
                val pattern = Regex("\\b${Regex.escape(alias)}\\b")
                if (pattern.containsMatchIn(norm)) return region
            } else {
                val pattern = Regex("\\b${Regex.escape(alias)}\\b")
                if (pattern.containsMatchIn(norm) || (alias.contains(' ') && norm.contains(alias))) {
                    return region
                }
            }
        }
        return null
    }

    fun inferLayersFromText(raw: String): Set<GodsEyeLayer> {
        val norm = normalize(raw)
        val layers = mutableSetOf<GodsEyeLayer>()
        if (norm.contains("sismo") || norm.contains("terremoto") || norm.contains("quake")) {
            layers += GodsEyeLayer.QUAKES
        }
        if (norm.contains("vuelo") || norm.contains("avion") || norm.contains("aereo") || norm.contains("radar")) {
            layers += GodsEyeLayer.FLIGHTS
        }
        if (norm.contains("satelit") || norm.contains("iss") || norm.contains("orbita")) {
            layers += GodsEyeLayer.SATELLITES
        }
        if (norm.contains("huracan") || norm.contains("incendio") || norm.contains("volcan") ||
            norm.contains("tormenta") || norm.contains("amenaza") || norm.contains("desastre")
        ) {
            layers += GodsEyeLayer.HAZARDS
        }
        if (norm.contains("lanzamiento") || norm.contains("cohete") || norm.contains("spacex")) {
            layers += GodsEyeLayer.LAUNCHES
        }
        if (layers.isEmpty()) {
            return setOf(
                GodsEyeLayer.QUAKES,
                GodsEyeLayer.FLIGHTS,
                GodsEyeLayer.HAZARDS,
                GodsEyeLayer.SATELLITES
            )
        }
        return layers
    }

    fun isExplicitGodsEyeRequest(raw: String): Boolean {
        val norm = normalize(raw)
        return norm.contains("god's eye") ||
            norm.contains("gods eye") ||
            norm.contains("god eye") ||
            norm.contains("god eyes") ||
            norm.contains("god's eyes") ||
            norm.contains("godseye") ||
            norm.contains("ojo de dios") ||
            norm.contains("vista de dios") ||
            norm.contains("protocolo de informe")
    }

    fun inferStyleUrlName(raw: String): String {
        val norm = normalize(raw)
        return when {
            norm.contains("flir") || norm.contains("termic") -> "flir"
            norm.contains("nvg") || norm.contains("nocturn") || norm.contains("vision nocturna") -> "nvg"
            norm.contains("crt") || norm.contains("retro") -> "crt"
            norm.contains("noir") -> "noir"
            norm.contains("anime") -> "anime"
            else -> "normal"
        }
    }

    fun isGeographicQuery(raw: String): Boolean {
        if (isExplicitGodsEyeRequest(raw)) return true
        if (findRegionInText(raw) != null) return true
        val norm = normalize(raw)
        return GEO_TRIGGER_TERMS.any { norm.contains(normalize(it)) }
    }
}
