package com.example.godseye

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val BG_NORMAL = Color(0xFF060A10)
private val BG_FLIR = Color(0xFF14071A)
private val BG_NVG = Color(0xFF021107)
private val BG_CRT = Color(0xFF050E09)

private val ACCENT_CYAN = Color(0xFF38BDF8)
private val ACCENT_AMBER = Color(0xFFF59E0B)
private val ACCENT_RED = Color(0xFFEF4444)
private val ACCENT_VIOLET = Color(0xFFA78BFA)
private val ACCENT_EMERALD = Color(0xFF10B981)
private val ACCENT_NVG = Color(0xFF4ADE80)
private val ACCENT_FLIR = Color(0xFFFB923C)

/**
 * Simplified low-poly continental silhouettes (lon, lat) so the tactical map renders
 * instantly offline with zero blank screens.
 */
private val WORLD_LANDMASSES: List<List<Pair<Double, Double>>> = listOf(
    // North America
    listOf(
        -165.0 to 62.0, -140.0 to 70.0, -95.0 to 71.0, -64.0 to 62.0, -54.0 to 48.0,
        -68.0 to 44.0, -76.0 to 35.0, -81.0 to 25.0, -88.0 to 29.0, -97.0 to 26.0,
        -95.0 to 18.0, -87.0 to 21.0, -83.0 to 10.0, -78.0 to 8.0, -86.0 to 12.0,
        -105.0 to 20.0, -112.0 to 28.0, -117.0 to 32.0, -124.0 to 42.0, -135.0 to 57.0,
        -152.0 to 60.0, -165.0 to 62.0
    ),
    // South America
    listOf(
        -79.0 to 9.0, -70.0 to 12.0, -60.0 to 6.0, -50.0 to 1.0, -35.0 to -6.0,
        -38.0 to -15.0, -42.0 to -23.0, -53.0 to -33.0, -62.0 to -42.0, -68.0 to -55.0,
        -74.0 to -50.0, -72.0 to -34.0, -70.0 to -18.0, -81.0 to -4.0, -79.0 to 9.0
    ),
    // Europe
    listOf(
        -9.0 to 37.0, -9.0 to 43.0, -4.0 to 48.0, 4.0 to 52.0, 9.0 to 55.0,
        12.0 to 60.0, 20.0 to 69.0, 32.0 to 69.0, 42.0 to 64.0, 40.0 to 48.0,
        29.0 to 45.0, 24.0 to 38.0, 15.0 to 38.0, 12.0 to 44.0, 4.0 to 43.0,
        -2.0 to 36.5, -9.0 to 37.0
    ),
    // Africa
    listOf(
        -17.0 to 15.0, -6.0 to 35.0, 10.0 to 37.0, 25.0 to 31.0, 33.0 to 31.0,
        43.0 to 12.0, 51.0 to 11.0, 41.0 to -2.0, 40.0 to -15.0, 32.0 to -26.0,
        20.0 to -35.0, 14.0 to -22.0, 9.0 to 4.0, -8.0 to 5.0, -17.0 to 15.0
    ),
    // Asia
    listOf(
        28.0 to 41.0, 40.0 to 64.0, 75.0 to 72.0, 125.0 to 73.0, 170.0 to 66.0,
        155.0 to 54.0, 140.0 to 44.0, 129.0 to 36.0, 121.0 to 30.0, 114.0 to 22.0,
        104.0 to 10.0, 96.0 to 16.0, 88.0 to 22.0, 78.0 to 8.0, 68.0 to 24.0,
        56.0 to 26.0, 48.0 to 30.0, 36.0 to 36.0, 28.0 to 41.0
    ),
    // Australia
    listOf(
        114.0 to -22.0, 130.0 to -12.0, 143.0 to -12.0, 153.0 to -26.0,
        149.0 to -37.0, 138.0 to -35.0, 122.0 to -34.0, 114.0 to -28.0, 114.0 to -22.0
    ),
    // Japan
    listOf(130.0 to 31.0, 135.0 to 34.0, 140.0 to 36.0, 142.0 to 41.0, 145.0 to 44.0, 140.0 to 44.0, 130.0 to 31.0),
    // UK
    listOf(-5.5 to 50.2, 1.5 to 52.5, -1.8 to 57.6, -5.8 to 58.3, -5.5 to 50.2),
    // Hispaniola & Cuba
    listOf(-84.8 to 21.8, -74.2 to 20.1, -78.0 to 19.9, -84.8 to 21.8),
    listOf(-74.3 to 18.4, -71.7 to 19.8, -68.4 to 18.6, -71.7 to 17.7, -74.3 to 18.4),
    // Greenland
    listOf(-52.0 to 60.0, -42.0 to 61.0, -20.0 to 72.0, -28.0 to 82.0, -64.0 to 79.0, -56.0 to 66.0, -52.0 to 60.0)
)

@Composable
fun GodsEyeStage16x9(
    state: GodsEyeState,
    onToggleLayer: (GodsEyeLayer) -> Unit,
    onSelectShader: (GodsEyeShaderMode) -> Unit,
    onSelectEntity: (GodsEyeEntity?) -> Unit,
    onToggleExpanded: () -> Unit,
    onToggle3DGlobe: () -> Unit,
    onRefresh: () -> Unit,
    onAnalyzeInUbuntu: ((GodsEyeEntity) -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (state.isExpanded) {
        BackHandler { onToggleExpanded() }
    }

    val containerModifier = if (state.isExpanded) {
        modifier
            .fillMaxSize()
            .background(Color(0xF504070B))
            .padding(10.dp)
    } else {
        modifier.fillMaxWidth()
    }

    val shaderBg = when (state.shaderMode) {
        GodsEyeShaderMode.NORMAL -> BG_NORMAL
        GodsEyeShaderMode.FLIR -> BG_FLIR
        GodsEyeShaderMode.NVG -> BG_NVG
        GodsEyeShaderMode.CRT -> BG_CRT
    }
    val shaderAccent = when (state.shaderMode) {
        GodsEyeShaderMode.NORMAL -> ACCENT_CYAN
        GodsEyeShaderMode.FLIR -> ACCENT_FLIR
        GodsEyeShaderMode.NVG -> ACCENT_NVG
        GodsEyeShaderMode.CRT -> Color(0xFF6EE7B7)
    }

    var centerLon by remember(state.region.code) { mutableFloatStateOf(state.region.lon.toFloat()) }
    var centerLat by remember(state.region.code) { mutableFloatStateOf(state.region.lat.toFloat()) }
    var zoom by remember(state.region.code) { mutableFloatStateOf(state.region.zoom.coerceIn(1.0f, 10.0f)) }
    var globeReady by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "godseye_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_val"
    )

    Column(
        modifier = containerModifier
            .clip(RoundedCornerShape(if (state.isExpanded) 18.dp else 16.dp))
            .background(shaderBg)
            .border(1.dp, shaderAccent.copy(alpha = 0.42f), RoundedCornerShape(if (state.isExpanded) 18.dp else 16.dp))
            .padding(8.dp)
            .testTag("godseye_stage_root")
    ) {
        // Header strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (state.isLoading) ACCENT_AMBER else shaderAccent)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = "GOD'S EYE 16:9 · ${state.region.name.uppercase()}",
                        color = shaderAccent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.visibleEntities.size} señales · ${"%.2f".format(centerLat)}°, ${"%.2f".format(centerLon)}° · z${"%.1f".format(zoom)}",
                        color = Color(0xFFB4C5D6),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // 2D / 3D toggle
                Surface(
                    onClick = {
                        globeReady = false
                        onToggle3DGlobe()
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = if (state.use3DGlobe) shaderAccent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("godseye_toggle_3d")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = "Alternar globo 3D",
                            tint = if (state.use3DGlobe) shaderAccent else Color(0xFFA0B0C0),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (state.use3DGlobe) "3D" else "2D",
                            color = if (state.use3DGlobe) shaderAccent else Color(0xFFA0B0C0),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("godseye_refresh")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Actualizar capas",
                        tint = shaderAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onToggleExpanded,
                    modifier = Modifier.testTag("godseye_expand")
                ) {
                    Icon(
                        imageVector = if (state.isExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = if (state.isExpanded) "Reducir 16:9" else "Expandir mapa",
                        tint = shaderAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (onClose != null) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("godseye_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cerrar God's Eye",
                            tint = Color(0xFFD0DCE8),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Main 16:9 viewport (or fills available vertical area in expanded mode)
        val viewportModifier = if (state.isExpanded) {
            Modifier
                .fillMaxWidth()
                .weight(1f)
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        }

        Box(
            modifier = viewportModifier
                .clip(RoundedCornerShape(12.dp))
                .background(shaderBg)
                .border(1.dp, shaderAccent.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
        ) {
            // Instant tactical canvas (always mounted behind 3D WebView so there is never a blank frame)
            TacticalMapCanvas(
                region = state.region,
                entities = state.visibleEntities,
                selectedEntity = state.selectedEntity,
                shaderMode = state.shaderMode,
                accent = shaderAccent,
                centerLon = centerLon,
                centerLat = centerLat,
                zoom = zoom,
                pulse = pulse,
                onPanZoom = { dLon, dLat, zoomFactor ->
                    centerLon = (centerLon + dLon).coerceIn(-180f, 180f)
                    centerLat = (centerLat + dLat).coerceIn(-75f, 75f)
                    zoom = (zoom * zoomFactor).coerceIn(1.0f, 12.0f)
                },
                onTapEntity = { entity -> onSelectEntity(entity) },
                modifier = Modifier.fillMaxSize()
            )

            // Optional CesiumJS 3D globe WebView overlay (keyless OSM imagery + entity pins + CSS shaders)
            if (state.use3DGlobe) {
                CesiumGlobeWebView(
                    state = state,
                    onEntitySelected = onSelectEntity,
                    onGlobeReady = { globeReady = true },
                    modifier = Modifier.fillMaxSize()
                )
                if (!globeReady) {
                    Surface(
                        color = Color(0xBB060A10),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                color = shaderAccent,
                                strokeWidth = 1.6.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Cargando globo 3D… (2D activo)",
                                color = Color(0xFFD0DCE8),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            // Zoom + Recenter tactical controls (top-right inside viewport)
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                CompactControlCircle(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Acercar mapa",
                    tint = shaderAccent,
                    onClick = { zoom = (zoom * 1.35f).coerceAtMost(12.0f) },
                    testTag = "godseye_zoom_in"
                )
                CompactControlCircle(
                    icon = Icons.Rounded.Remove,
                    contentDescription = "Alejar mapa",
                    tint = shaderAccent,
                    onClick = { zoom = (zoom / 1.35f).coerceAtLeast(1.0f) },
                    testTag = "godseye_zoom_out"
                )
                CompactControlCircle(
                    icon = Icons.Rounded.MyLocation,
                    contentDescription = "Recentrarse en región",
                    tint = shaderAccent,
                    onClick = {
                        centerLon = state.region.lon.toFloat()
                        centerLat = state.region.lat.toFloat()
                        zoom = state.region.zoom.coerceIn(1.0f, 10.0f)
                    },
                    testTag = "godseye_recenter"
                )
            }

            // Loading badge
            if (state.isLoading && !state.use3DGlobe) {
                Surface(
                    color = Color(0xCC060A10),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = ACCENT_AMBER,
                            strokeWidth = 1.6.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Sincronizando feeds reales…",
                            color = Color(0xFFFDE68A),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // Entity inspection card (bottom overlay inside viewport)
            androidx.compose.animation.AnimatedVisibility(
                visible = state.selectedEntity != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .fillMaxWidth(0.92f)
            ) {
                val entity = state.selectedEntity
                if (entity != null) {
                    EntityInspectorCard(
                        entity = entity,
                        accent = layerColor(entity.layer, state.shaderMode),
                        onDismiss = { onSelectEntity(null) },
                        onAnalyzeInUbuntu = onAnalyzeInUbuntu?.let { cb -> { cb(entity) } }
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Layer chips + Optical shader switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GodsEyeLayer.entries.forEach { layer ->
                val active = layer in state.activeLayers
                val status = state.layerStatuses[layer]
                val chipColor = layerColor(layer, state.shaderMode)
                val countLabel = if (status != null && status.ok) " ${status.count}" else if (status != null && !status.ok) " !" else ""
                Surface(
                    onClick = { onToggleLayer(layer) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) chipColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (active) chipColor.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 36.dp)
                        .testTag("godseye_layer_${layer.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (active) chipColor else Color.Gray)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${layer.shortLabel}$countLabel",
                            color = if (active) Color.White else Color(0xFF94A3B8),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(Color.White.copy(alpha = 0.18f))
            )

            GodsEyeShaderMode.entries.forEach { mode ->
                val selected = state.shaderMode == mode
                Surface(
                    onClick = { onSelectShader(mode) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) shaderAccent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.05f),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 36.dp)
                        .testTag("godseye_shader_${mode.name.lowercase()}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            color = if (selected) Color.White else Color(0xFF94A3B8),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactControlCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0xBB060A10))
                .border(1.dp, tint.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun EntityInspectorCard(
    entity: GodsEyeEntity,
    accent: Color,
    onDismiss: () -> Unit,
    onAnalyzeInUbuntu: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xEE070C14),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
        modifier = Modifier.testTag("godseye_entity_card")
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${entity.layer.shortLabel} · ${entity.label}",
                        color = accent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = entity.sourceName,
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("godseye_entity_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cerrar detalle",
                        tint = Color(0xFFCBD5E1),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = entity.detail,
                color = Color(0xFFE2E8F0),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${"%.2f".format(entity.lat)}°, ${"%.2f".format(entity.lon)}° · ${entity.magnitudeOrSpeed}",
                    color = Color(0xFF94A3B8),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onAnalyzeInUbuntu != null) {
                    Surface(
                        onClick = onAnalyzeInUbuntu,
                        shape = RoundedCornerShape(8.dp),
                        color = accent.copy(alpha = 0.2f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("godseye_analyze_ubuntu")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = "Analizar en Ubuntu",
                                tint = accent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Ubuntu",
                                color = accent,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TacticalMapCanvas(
    region: GeoRegion,
    entities: List<GodsEyeEntity>,
    selectedEntity: GodsEyeEntity?,
    shaderMode: GodsEyeShaderMode,
    accent: Color,
    centerLon: Float,
    centerLat: Float,
    zoom: Float,
    pulse: Float,
    onPanZoom: (dLon: Float, dLat: Float, zoomFactor: Float) -> Unit,
    onTapEntity: (GodsEyeEntity?) -> Unit,
    modifier: Modifier = Modifier
) {
    val bgTop = when (shaderMode) {
        GodsEyeShaderMode.NORMAL -> Color(0xFF06101B)
        GodsEyeShaderMode.FLIR -> Color(0xFF1F0929)
        GodsEyeShaderMode.NVG -> Color(0xFF03180A)
        GodsEyeShaderMode.CRT -> Color(0xFF07140E)
    }
    val bgBottom = when (shaderMode) {
        GodsEyeShaderMode.NORMAL -> Color(0xFF04080E)
        GodsEyeShaderMode.FLIR -> Color(0xFF0B030E)
        GodsEyeShaderMode.NVG -> Color(0xFF010A04)
        GodsEyeShaderMode.CRT -> Color(0xFF030806)
    }
    val landFill = when (shaderMode) {
        GodsEyeShaderMode.NORMAL -> Color(0xFF122334)
        GodsEyeShaderMode.FLIR -> Color(0xFF3E1850)
        GodsEyeShaderMode.NVG -> Color(0xFF0B351A)
        GodsEyeShaderMode.CRT -> Color(0xFF0D2A1E)
    }
    val landStroke = accent.copy(alpha = 0.34f)
    val gridColor = accent.copy(alpha = 0.11f)

    Box(
        modifier = modifier
            .pointerInput(zoom, centerLon, centerLat) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    val lonSpan = 360f / zoom
                    val latSpan = 160f / zoom
                    val dLon = (-pan.x / size.width.coerceAtLeast(1)) * lonSpan
                    val dLat = (pan.y / size.height.coerceAtLeast(1)) * latSpan
                    onPanZoom(dLon, dLat, gestureZoom)
                }
            }
            .pointerInput(entities, centerLon, centerLat, zoom) {
                detectTapGestures { tapOffset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val closest = entities.minByOrNull { ent ->
                        val p = projectToCanvas(ent.lon, ent.lat, centerLon, centerLat, zoom, w, h)
                        hypot(p.x - tapOffset.x, p.y - tapOffset.y)
                    }
                    if (closest != null) {
                        val p = projectToCanvas(closest.lon, closest.lat, centerLon, centerLat, zoom, w, h)
                        if (hypot(p.x - tapOffset.x, p.y - tapOffset.y) <= 44f) {
                            onTapEntity(closest)
                        } else {
                            onTapEntity(null)
                        }
                    } else {
                        onTapEntity(null)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(bgTop, bgBottom)))

            // Tactical lat/lon graticule
            val lonStep = if (zoom >= 3.5f) 10 else if (zoom >= 2f) 20 else 30
            var lon = -180
            while (lon <= 180) {
                val x = projectToCanvas(lon.toDouble(), 0.0, centerLon, centerLat, zoom, size.width, size.height).x
                if (x in -4f..(size.width + 4f)) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                }
                lon += lonStep
            }
            val latStep = if (zoom >= 3.5f) 10 else 20
            var lat = -60
            while (lat <= 80) {
                val y = projectToCanvas(0.0, lat.toDouble(), centerLon, centerLat, zoom, size.width, size.height).y
                if (y in -4f..(size.height + 4f)) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }
                lat += latStep
            }

            // World landmass polygons
            WORLD_LANDMASSES.forEach { ring ->
                drawGeoPolygon(ring, centerLon, centerLat, zoom, landFill, landStroke, 1.2f)
            }

            // Selected region highlight polygon
            if (region.outline.isNotEmpty()) {
                drawGeoPolygon(
                    points = region.outline,
                    centerLon = centerLon,
                    centerLat = centerLat,
                    zoom = zoom,
                    fill = accent.copy(alpha = 0.16f + 0.08f * sin(pulse * Math.PI * 2).toFloat()),
                    stroke = accent,
                    strokeWidth = 2.6f
                )
            }

            // Focus reticle at region center
            val focus = projectToCanvas(region.lon, region.lat, centerLon, centerLat, zoom, size.width, size.height)
            if (focus.x in -30f..(size.width + 30f) && focus.y in -30f..(size.height + 30f)) {
                val r = 12f + pulse * 26f
                drawCircle(
                    color = accent.copy(alpha = (1f - pulse) * 0.55f),
                    radius = r,
                    center = focus,
                    style = Stroke(width = 1.6f)
                )
                drawLine(accent.copy(alpha = 0.65f), Offset(focus.x - 10f, focus.y), Offset(focus.x + 10f, focus.y), 1.3f)
                drawLine(accent.copy(alpha = 0.65f), Offset(focus.x, focus.y - 10f), Offset(focus.x, focus.y + 10f), 1.3f)
            }

            // Live entities
            entities.forEach { entity ->
                val p = projectToCanvas(entity.lon, entity.lat, centerLon, centerLat, zoom, size.width, size.height)
                if (p.x !in -12f..(size.width + 12f) || p.y !in -12f..(size.height + 12f)) return@forEach
                val c = layerColor(entity.layer, shaderMode)
                val isSelected = selectedEntity?.id == entity.id
                when (entity.layer) {
                    GodsEyeLayer.QUAKES -> {
                        val mag = entity.label.drop(1).toFloatOrNull() ?: 3f
                        val baseR = (mag * 1.6f).coerceIn(4f, 11f)
                        drawCircle(c.copy(alpha = 0.35f * (1f - pulse)), baseR + pulse * 10f, p, style = Stroke(1.3f))
                        drawCircle(c, if (isSelected) baseR + 3f else baseR, p)
                    }
                    GodsEyeLayer.FLIGHTS -> {
                        val r = if (isSelected) 7f else 4.5f
                        val path = Path().apply {
                            moveTo(p.x, p.y - r)
                            lineTo(p.x + r * 0.85f, p.y + r * 0.8f)
                            lineTo(p.x, p.y + r * 0.3f)
                            lineTo(p.x - r * 0.85f, p.y + r * 0.8f)
                            close()
                        }
                        drawPath(path, c)
                    }
                    GodsEyeLayer.SATELLITES -> {
                        val r = if (isSelected) 8f else 5.5f
                        val path = Path().apply {
                            moveTo(p.x, p.y - r)
                            lineTo(p.x + r, p.y)
                            lineTo(p.x, p.y + r)
                            lineTo(p.x - r, p.y)
                            close()
                        }
                        drawPath(path, c)
                    }
                    GodsEyeLayer.HAZARDS -> {
                        val r = if (isSelected) 8f else 5.8f
                        drawCircle(c.copy(alpha = 0.35f), r + 3f * pulse, p, style = Stroke(1.2f))
                        val path = Path().apply {
                            moveTo(p.x, p.y - r)
                            lineTo(p.x + r, p.y + r * 0.8f)
                            lineTo(p.x - r, p.y + r * 0.8f)
                            close()
                        }
                        drawPath(path, c)
                    }
                    GodsEyeLayer.LAUNCHES -> {
                        val r = if (isSelected) 8f else 6f
                        drawCircle(c, r, p, style = Stroke(width = 2f))
                        drawCircle(Color.White, 2.5f, p)
                    }
                }
                if (isSelected) {
                    drawCircle(Color.White, 14f, p, style = Stroke(width = 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))))
                }
            }

            // Optical shader overlays (CRT scanlines / NVG vignette)
            if (shaderMode == GodsEyeShaderMode.CRT) {
                var y = 0f
                while (y < size.height) {
                    drawLine(Color.Black.copy(alpha = 0.28f), Offset(0f, y), Offset(size.width, y), 1f)
                    y += 4f
                }
            }
            if (shaderMode == GodsEyeShaderMode.NVG) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = min(size.width, size.height) * 0.72f
                    )
                )
            }
        }
    }
}

private fun DrawScope.drawGeoPolygon(
    points: List<Pair<Double, Double>>,
    centerLon: Float,
    centerLat: Float,
    zoom: Float,
    fill: Color,
    stroke: Color,
    strokeWidth: Float
) {
    if (points.size < 2) return
    val path = Path()
    points.forEachIndexed { idx, (lon, lat) ->
        val p = projectToCanvas(lon, lat, centerLon, centerLat, zoom, size.width, size.height)
        if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, fill)
    drawPath(path, stroke, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
}

private fun projectToCanvas(
    lon: Double,
    lat: Double,
    centerLon: Float,
    centerLat: Float,
    zoom: Float,
    width: Float,
    height: Float
): Offset {
    var dLon = lon - centerLon
    if (dLon > 180.0) dLon -= 360.0
    if (dLon < -180.0) dLon += 360.0
    val lonSpan = 360.0 / zoom.coerceAtLeast(1f)
    val latSpan = 160.0 / zoom.coerceAtLeast(1f)
    val x = ((dLon / lonSpan) + 0.5) * width
    val y = (0.5 - ((lat - centerLat) / latSpan)) * height
    return Offset(x.toFloat(), y.toFloat())
}

private fun layerColor(layer: GodsEyeLayer, shaderMode: GodsEyeShaderMode): Color = when (shaderMode) {
    GodsEyeShaderMode.NVG -> when (layer) {
        GodsEyeLayer.QUAKES -> Color(0xFFBBF7D0)
        GodsEyeLayer.FLIGHTS -> Color(0xFF4ADE80)
        GodsEyeLayer.SATELLITES -> Color(0xFF86EFAC)
        GodsEyeLayer.HAZARDS -> Color(0xFFFDE047)
        GodsEyeLayer.LAUNCHES -> Color(0xFFFFFFFF)
    }
    GodsEyeShaderMode.FLIR -> when (layer) {
        GodsEyeLayer.QUAKES -> Color(0xFFFDE047)
        GodsEyeLayer.FLIGHTS -> Color(0xFFFB923C)
        GodsEyeLayer.SATELLITES -> Color(0xFFF472B6)
        GodsEyeLayer.HAZARDS -> Color(0xFFFFFFFF)
        GodsEyeLayer.LAUNCHES -> Color(0xFF38BDF8)
    }
    else -> when (layer) {
        GodsEyeLayer.QUAKES -> ACCENT_RED
        GodsEyeLayer.FLIGHTS -> ACCENT_CYAN
        GodsEyeLayer.SATELLITES -> ACCENT_VIOLET
        GodsEyeLayer.HAZARDS -> ACCENT_AMBER
        GodsEyeLayer.LAUNCHES -> ACCENT_EMERALD
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CesiumGlobeWebView(
    state: GodsEyeState,
    onEntitySelected: (GodsEyeEntity?) -> Unit,
    onGlobeReady: () -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val htmlPayload = remember {
        """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
          <script src="https://cesium.com/downloads/cesiumjs/releases/1.124/Build/Cesium/Cesium.js"></script>
          <link href="https://cesium.com/downloads/cesiumjs/releases/1.124/Build/Cesium/Widgets/widgets.css" rel="stylesheet">
          <style>
            html,body,#cesiumContainer{width:100%;height:100%;margin:0;padding:0;overflow:hidden;background:#05080f;}
            .cesium-widget-credits{display:none!important;}
            body.flir #cesiumContainer{filter:sepia(1) hue-rotate(-35deg) saturate(3.2) contrast(1.25);}
            body.nvg #cesiumContainer{filter:grayscale(1) sepia(1) hue-rotate(68deg) saturate(3.0) contrast(1.2) brightness(0.95);}
            body.crt #cesiumContainer{filter:contrast(1.18) saturate(1.15) brightness(0.92);}
          </style>
        </head>
        <body>
          <div id="cesiumContainer"></div>
          <script>
            var viewer = null;
            var entitiesById = {};
            try {
              viewer = new Cesium.Viewer('cesiumContainer', {
                baseLayerPicker: false, geocoder: false, homeButton: false, sceneModePicker: false,
                navigationHelpButton: false, animation: false, timeline: false, fullscreenButton: false,
                infoBox: false, selectionIndicator: false,
                imageryProvider: new Cesium.OpenStreetMapImageryProvider({ url: 'https://tile.openstreetmap.org/' })
              });
              viewer.scene.globe.baseColor = Cesium.Color.fromCssColorString('#06101b');
              var handler = new Cesium.ScreenSpaceEventHandler(viewer.scene.canvas);
              handler.setInputAction(function(click) {
                var picked = viewer.scene.pick(click.position);
                if (Cesium.defined(picked) && picked.id && picked.id.id && window.AndroidBridge) {
                  window.AndroidBridge.onEntityClick(picked.id.id);
                }
              }, Cesium.ScreenSpaceEventType.LEFT_CLICK);
              if (window.AndroidBridge) window.AndroidBridge.onReady();
            } catch (e) {}
            window.updateGodsEye = function(payload) {
              if (!viewer) return;
              document.body.className = payload.shader || '';
              viewer.entities.removeAll();
              if (payload.outline && payload.outline.length >= 3) {
                var degs = [];
                for (var i = 0; i < payload.outline.length; i++) {
                  degs.push(payload.outline[i][0], payload.outline[i][1]);
                }
                viewer.entities.add({
                  id: 'region_hl',
                  polygon: {
                    hierarchy: Cesium.Cartesian3.fromDegreesArray(degs),
                    material: Cesium.Color.fromCssColorString('#38bdf8').withAlpha(0.18),
                    outline: true,
                    outlineColor: Cesium.Color.fromCssColorString('#38bdf8')
                  }
                });
              }
              (payload.entities || []).forEach(function(e) {
                viewer.entities.add({
                  id: e.id,
                  position: Cesium.Cartesian3.fromDegrees(e.lon, e.lat, Math.max(0, (e.altKm || 0) * 1000)),
                  point: { pixelSize: e.size || 7, color: Cesium.Color.fromCssColorString(e.color || '#38bdf8') }
                });
              });
              if (payload.flyTo) {
                viewer.camera.flyTo({
                  destination: Cesium.Cartesian3.fromDegrees(payload.flyTo.lon, payload.flyTo.lat, payload.flyTo.heightM),
                  duration: 1.2
                });
              }
            };
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    LaunchedEffect(state.region.code, state.visibleEntities, state.shaderMode, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val json = buildGlobeJson(state)
        wv.evaluateJavascript("window.updateGodsEye && window.updateGodsEye($json);", null)
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        val json = buildGlobeJson(state)
                        view?.evaluateJavascript("window.updateGodsEye && window.updateGodsEye($json);", null)
                    }
                }
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onReady() {
                            post { onGlobeReady() }
                        }

                        @JavascriptInterface
                        fun onEntityClick(id: String) {
                            val match = state.entities.firstOrNull { it.id == id }
                            post { onEntitySelected(match) }
                        }
                    },
                    "AndroidBridge"
                )
                loadDataWithBaseURL("https://godseye.capitain.local/", htmlPayload, "text/html", "UTF-8", null)
                webViewRef = this
            }
        },
        modifier = modifier
    )
}

private fun buildGlobeJson(state: GodsEyeState): String {
    val root = JSONObject()
    root.put(
        "shader",
        when (state.shaderMode) {
            GodsEyeShaderMode.NORMAL -> ""
            GodsEyeShaderMode.FLIR -> "flir"
            GodsEyeShaderMode.NVG -> "nvg"
            GodsEyeShaderMode.CRT -> "crt"
        }
    )
    val outlineArr = JSONArray()
    state.region.outline.forEach { (lon, lat) ->
        outlineArr.put(JSONArray().put(lon).put(lat))
    }
    root.put("outline", outlineArr)
    val ents = JSONArray()
    state.visibleEntities.forEach { e ->
        val colorHex = when (e.layer) {
            GodsEyeLayer.QUAKES -> "#ef4444"
            GodsEyeLayer.FLIGHTS -> "#38bdf8"
            GodsEyeLayer.SATELLITES -> "#a78bfa"
            GodsEyeLayer.HAZARDS -> "#f59e0b"
            GodsEyeLayer.LAUNCHES -> "#10b981"
        }
        ents.put(
            JSONObject()
                .put("id", e.id)
                .put("lat", e.lat)
                .put("lon", e.lon)
                .put("altKm", e.altitudeKm)
                .put("color", colorHex)
                .put("size", if (e.layer == GodsEyeLayer.QUAKES) 9 else 7)
        )
    }
    root.put("entities", ents)
    val heightM = when {
        state.region.code == "WORLD" -> 18_000_000.0
        state.region.zoom >= 6.0f -> 950_000.0
        state.region.zoom >= 4.5f -> 2_200_000.0
        else -> 5_200_000.0
    }
    root.put(
        "flyTo",
        JSONObject()
            .put("lon", state.region.lon)
            .put("lat", state.region.lat)
            .put("heightM", heightM)
    )
    return root.toString()
}
