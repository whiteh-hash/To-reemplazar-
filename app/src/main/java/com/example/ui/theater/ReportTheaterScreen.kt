package com.example.ui.theater

import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.godseye.GodsEyeEntity
import com.example.godseye.GodsEyeLayer
import com.example.godseye.GodsEyeShaderMode
import com.example.godseye.GodsEyeStage16x9
import com.example.ui.state.ReportDisplayMode
import com.example.ui.state.ReportPanel
import com.example.ui.state.ReportPanelKind
import com.example.ui.state.ReportSession
import com.example.ui.theme.ArtisticTypographyEngine
import com.example.ui.theme.CyanDeepContainer
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TitaniumPrimary
import com.example.ui.theme.TitaniumSecondary
import com.example.ui.theme.VoiceFontPreset

@Composable
fun ReportTheaterScreen(
    session: ReportSession?,
    activeSpokenSegment: String,
    onSelectIndex: (Int) -> Unit,
    onRepeat: () -> Unit,
    onTogglePlainText: () -> Unit,
    onChangeMode: (ReportDisplayMode) -> Unit,
    onOpenUrlInWindow: (String, String) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    amplitude: Float = 0f,
    accentColor: Color = CyanPresence,
    voiceFontPreset: VoiceFontPreset = VoiceFontPreset.MIXED_ARTISTIC,
    activeEmotionTag: String = "CALM",
    onGodsEyeToggleLayer: (GodsEyeLayer) -> Unit = {},
    onGodsEyeSelectShader: (GodsEyeShaderMode) -> Unit = {},
    onGodsEyeSelectEntity: (GodsEyeEntity?) -> Unit = {},
    onGodsEyeToggleExpanded: () -> Unit = {},
    onGodsEyeToggle3D: () -> Unit = {},
    onGodsEyeRefresh: () -> Unit = {},
    onGodsEyeAnalyzeInUbuntu: ((GodsEyeEntity) -> Unit)? = null
) {
    BackHandler(enabled = session != null) {
        onClose()
    }

    if (session == null) {
        EmptyTheaterState(modifier = modifier)
        return
    }

    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ObsidianVoid.copy(alpha = 0.72f),
                        Color(0xFF040A14).copy(alpha = 0.90f),
                        ObsidianVoid.copy(alpha = 0.94f)
                    )
                )
            )
    ) {
        HolographicBackdrop(accentColor = accentColor, isPlaying = session.isPlaying)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            val wideLayout = isLandscape || maxWidth >= 680.dp
            var dragAccumulator by remember(session.activeIndex) { mutableFloatStateOf(0f) }

            Column(modifier = Modifier.fillMaxSize()) {
                TheaterHudHeader(
                    session = session,
                    accentColor = accentColor,
                    onChangeMode = onChangeMode,
                    onTogglePlainText = onTogglePlainText,
                    onClose = onClose
                )

                Spacer(modifier = Modifier.height(8.dp))

                SegmentedChapterBar(
                    total = session.panels.size,
                    activeIndex = session.activeIndex,
                    accentColor = accentColor,
                    onSelect = onSelectIndex
                )

                Spacer(modifier = Modifier.height(10.dp))

                val godsEye = session.godsEyeState
                if (godsEye != null && godsEye.active && godsEye.isExpanded) {
                    GodsEyeStage16x9(
                        state = godsEye,
                        onToggleLayer = onGodsEyeToggleLayer,
                        onSelectShader = onGodsEyeSelectShader,
                        onSelectEntity = onGodsEyeSelectEntity,
                        onToggleExpanded = onGodsEyeToggleExpanded,
                        onToggle3DGlobe = onGodsEyeToggle3D,
                        onRefresh = onGodsEyeRefresh,
                        onAnalyzeInUbuntu = onGodsEyeAnalyzeInUbuntu,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    if (godsEye != null && godsEye.active) {
                        GodsEyeStage16x9(
                            state = godsEye,
                            onToggleLayer = onGodsEyeToggleLayer,
                            onSelectShader = onGodsEyeSelectShader,
                            onSelectEntity = onGodsEyeSelectEntity,
                            onToggleExpanded = onGodsEyeToggleExpanded,
                            onToggle3DGlobe = onGodsEyeToggle3D,
                            onRefresh = onGodsEyeRefresh,
                            onAnalyzeInUbuntu = onGodsEyeAnalyzeInUbuntu,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                        .pointerInput(session.activeIndex, session.panels.size) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (dragAccumulator < -90f && session.activeIndex < session.panels.lastIndex) {
                                        onSelectIndex(session.activeIndex + 1)
                                    } else if (dragAccumulator > 90f && session.activeIndex > 0) {
                                        onSelectIndex(session.activeIndex - 1)
                                    }
                                    dragAccumulator = 0f
                                },
                                onDragCancel = { dragAccumulator = 0f },
                                onHorizontalDrag = { _, delta -> dragAccumulator += delta }
                            )
                        }
                ) {
                    if (session.plainTextMode) {
                        PlainTextReportBody(
                            session = session,
                            accentColor = accentColor,
                            onOpenUrlInWindow = onOpenUrlInWindow,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (wideLayout) {
                        LandscapeTheaterBody(
                            session = session,
                            activeSpokenSegment = activeSpokenSegment,
                            amplitude = amplitude,
                            accentColor = accentColor,
                            voiceFontPreset = voiceFontPreset,
                            activeEmotionTag = activeEmotionTag,
                            onSelectIndex = onSelectIndex,
                            onOpenUrlInWindow = onOpenUrlInWindow,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        PortraitTheaterBody(
                            session = session,
                            activeSpokenSegment = activeSpokenSegment,
                            amplitude = amplitude,
                            accentColor = accentColor,
                            voiceFontPreset = voiceFontPreset,
                            activeEmotionTag = activeEmotionTag,
                            onSelectIndex = onSelectIndex,
                            onOpenUrlInWindow = onOpenUrlInWindow,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                }

                Spacer(modifier = Modifier.height(10.dp))

                TheaterControlsBar(
                    session = session,
                    amplitude = amplitude,
                    accentColor = accentColor,
                    onPrev = { if (session.activeIndex > 0) onSelectIndex(session.activeIndex - 1) },
                    onNext = { if (session.activeIndex < session.panels.lastIndex) onSelectIndex(session.activeIndex + 1) },
                    onRepeat = onRepeat,
                    onSave = onSave
                )
            }
        }
    }
}

@Composable
private fun TheaterHudHeader(
    session: ReportSession,
    accentColor: Color,
    onChangeMode: (ReportDisplayMode) -> Unit,
    onTogglePlainText: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = String.format("CAP %02d/%02d", session.activeIndex + 1, session.panels.size.coerceAtLeast(1)),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                Text(
                    text = session.modelUsed.substringAfterLast("/").uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = TitaniumSecondary.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = session.title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = TitaniumPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = {
                    val next = if (session.mode == ReportDisplayMode.THEATER) ReportDisplayMode.CARD else ReportDisplayMode.THEATER
                    onChangeMode(next)
                },
                shape = RoundedCornerShape(20.dp),
                color = CyanDeepContainer.copy(alpha = 0.75f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                modifier = Modifier.testTag("theater_mode_chip")
            ) {
                Text(
                    text = if (session.mode == ReportDisplayMode.THEATER) "CINE" else "TARJETA",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
            IconButton(
                onClick = onTogglePlainText,
                modifier = Modifier.testTag("theater_plaintext_button")
            ) {
                Icon(
                    imageVector = if (session.plainTextMode) Icons.Outlined.ViewCarousel else Icons.Outlined.Description,
                    contentDescription = if (session.plainTextMode) stringResource(R.string.theater_visual_mode) else stringResource(R.string.theater_plain_text),
                    tint = TitaniumSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("theater_close_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.theater_close),
                    tint = TitaniumPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SegmentedChapterBar(
    total: Int,
    activeIndex: Int,
    accentColor: Color,
    onSelect: (Int) -> Unit
) {
    val count = total.coerceAtLeast(1)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (i in 0 until count) {
            val active = i == activeIndex
            val done = i < activeIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(if (active) 4.dp else 2.5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        when {
                            active -> accentColor
                            done -> accentColor.copy(alpha = 0.45f)
                            else -> ObsidianOutline.copy(alpha = 0.65f)
                        }
                    )
                    .clickable { onSelect(i) }
            )
        }
    }
}

@Composable
private fun PortraitTheaterBody(
    session: ReportSession,
    activeSpokenSegment: String,
    amplitude: Float,
    accentColor: Color,
    voiceFontPreset: VoiceFontPreset,
    activeEmotionTag: String,
    onSelectIndex: (Int) -> Unit,
    onOpenUrlInWindow: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        session.activePanel?.let { panel ->
            AnimatedContent(
                targetState = session.activeIndex to panel,
                transitionSpec = {
                    val forward = targetState.first >= initialState.first
                    (fadeIn(tween(260)) + slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { if (forward) it / 8 else -it / 8 })
                        .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(160)) { if (forward) -it / 10 else it / 10 })
                },
                label = "portrait_holo_panel",
                modifier = Modifier.weight(1f)
            ) { (_, active) ->
                HolographicPanelStage(
                    panel = active,
                    activeSpokenSegment = activeSpokenSegment,
                    isPlaying = session.isPlaying,
                    isTheaterMode = session.mode == ReportDisplayMode.THEATER,
                    amplitude = amplitude,
                    accentColor = accentColor,
                    voiceFontPreset = voiceFontPreset,
                    activeEmotionTag = activeEmotionTag,
                    segmentSeed = session.activeIndex,
                    onOpenUrlInWindow = onOpenUrlInWindow,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(session.panels) { index, panel ->
                CompactChapterPill(
                    index = index,
                    panel = panel,
                    selected = index == session.activeIndex,
                    accentColor = accentColor,
                    onClick = { onSelectIndex(index) }
                )
            }
        }
    }
}

@Composable
private fun LandscapeTheaterBody(
    session: ReportSession,
    activeSpokenSegment: String,
    amplitude: Float,
    accentColor: Color,
    voiceFontPreset: VoiceFontPreset,
    activeEmotionTag: String,
    onSelectIndex: (Int) -> Unit,
    onOpenUrlInWindow: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            modifier = Modifier
                .weight(0.34f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(16.dp),
            color = ObsidianSurface.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.75f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "SECUENCIA HOLOGRÁFICA",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = accentColor
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = session.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TitaniumSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(session.panels) { index, panel ->
                        PanelTimelineRow(
                            index = index,
                            panel = panel,
                            selected = index == session.activeIndex,
                            accentColor = accentColor,
                            onClick = { onSelectIndex(index) }
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(0.66f).fillMaxHeight()) {
            session.activePanel?.let { panel ->
                AnimatedContent(
                    targetState = panel,
                    transitionSpec = { fadeIn(tween(240)).togetherWith(fadeOut(tween(150))) },
                    label = "landscape_holo_panel",
                    modifier = Modifier.fillMaxSize()
                ) { active ->
                    HolographicPanelStage(
                        panel = active,
                        activeSpokenSegment = activeSpokenSegment,
                        isPlaying = session.isPlaying,
                        isTheaterMode = session.mode == ReportDisplayMode.THEATER,
                        amplitude = amplitude,
                        accentColor = accentColor,
                        voiceFontPreset = voiceFontPreset,
                        activeEmotionTag = activeEmotionTag,
                        segmentSeed = session.activeIndex,
                        onOpenUrlInWindow = onOpenUrlInWindow,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun HolographicPanelStage(
    panel: ReportPanel,
    activeSpokenSegment: String,
    isPlaying: Boolean,
    isTheaterMode: Boolean,
    amplitude: Float,
    accentColor: Color,
    voiceFontPreset: VoiceFontPreset,
    activeEmotionTag: String,
    segmentSeed: Int,
    onOpenUrlInWindow: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var imageFailed by remember(panel.imageUrl) { mutableStateOf(false) }
    val showImage = panel.imageUrl.startsWith("https://") && !imageFailed

    val kenBurns = rememberInfiniteTransition(label = "ken_burns")
    val kbScale by kenBurns.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "kb_scale"
    )
    val kbPan by kenBurns.animateFloat(
        initialValue = -14f,
        targetValue = 14f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 13000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "kb_pan"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = ObsidianElevated.copy(alpha = 0.72f),
        border = BorderStroke(
            width = 1.dp,
            color = if (panel.kind == ReportPanelKind.COVER) accentColor.copy(alpha = 0.65f) else ObsidianOutline.copy(alpha = 0.75f)
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isTheaterMode) 232.dp else 168.dp)
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                ) {
                    if (showImage) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(panel.imageUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = panel.headline,
                            contentScale = ContentScale.Crop,
                            onError = { imageFailed = true },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = if (isTheaterMode) kbScale else 1.02f
                                    scaleY = if (isTheaterMode) kbScale else 1.02f
                                    translationX = if (isTheaterMode) kbPan else 0f
                                }
                        )
                    } else {
                        HolographicDataCoreVisual(
                            accentColor = accentColor,
                            amplitude = amplitude,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF040811).copy(alpha = 0.25f),
                                        Color.Transparent,
                                        ObsidianElevated.copy(alpha = 0.55f),
                                        ObsidianElevated.copy(alpha = 0.96f)
                                    )
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = ObsidianVoid.copy(alpha = 0.68f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = panel.eyebrow.uppercase(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (isPlaying) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = ObsidianVoid.copy(alpha = 0.68f)
                            ) {
                                Text(
                                    text = "EN VIVO",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = TitaniumPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (panel.metricValue.isNotBlank()) {
                        Text(
                            text = panel.metricValue,
                            style = MaterialTheme.typography.displayLarge,
                            color = accentColor,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = panel.headline,
                            style = if (panel.kind == ReportPanelKind.COVER) {
                                MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                            } else {
                                MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                            },
                            color = TitaniumPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val liveParagraph = if (isPlaying && activeSpokenSegment.isNotBlank()) {
                            activeSpokenSegment
                        } else {
                            panel.body
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(accentColor.copy(alpha = 0.08f), Color.Transparent)
                                    ),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            AnimatedContent(
                                targetState = liveParagraph,
                                transitionSpec = {
                                    (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 5 })
                                        .togetherWith(fadeOut(tween(150)))
                                },
                                label = "holo_live_paragraph"
                            ) { paragraphText ->
                                val composition = remember(paragraphText, voiceFontPreset, accentColor, activeEmotionTag, segmentSeed, isPlaying) {
                                    ArtisticTypographyEngine.composeLiveText(
                                        text = paragraphText,
                                        preset = voiceFontPreset,
                                        accentColor = accentColor,
                                        baseColor = TitaniumPrimary.copy(alpha = 0.94f),
                                        emotionHint = activeEmotionTag,
                                        segmentSeed = segmentSeed,
                                        showLiveCursor = isPlaying && activeSpokenSegment.isNotBlank()
                                    )
                                }
                                Text(
                                    text = composition.annotatedText,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = composition.baseFontFamily,
                                        lineHeight = 25.sp
                                    ),
                                    color = TitaniumPrimary.copy(alpha = 0.94f),
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (panel.referenceUrl.startsWith("https://")) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onOpenUrlInWindow(panel.referenceUrl, panel.headline) },
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.52f)),
                            modifier = Modifier.testTag("theater_open_source_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = accentColor
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = Uri.parse(panel.referenceUrl).host ?: panel.referenceUrl,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HolographicCornerBrackets(
                accentColor = accentColor.copy(alpha = if (isTheaterMode) 0.8f else 0.42f)
            )
        }
    }
}

@Composable
private fun CompactChapterPill(
    index: Int,
    panel: ReportPanel,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) CyanDeepContainer.copy(alpha = 0.88f) else ObsidianSurface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, if (selected) accentColor else ObsidianOutline.copy(alpha = 0.65f)),
        modifier = Modifier
            .width(148.dp)
            .testTag("theater_panel_row_$index")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = String.format("%02d", index + 1),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) accentColor else TitaniumSecondary
            )
            Text(
                text = panel.headline,
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PanelTimelineRow(
    index: Int,
    panel: ReportPanel,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) CyanDeepContainer.copy(alpha = 0.85f) else ObsidianSurface.copy(alpha = 0.68f),
        border = BorderStroke(1.dp, if (selected) accentColor else ObsidianOutline.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("theater_panel_row_$index")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = String.format("%02d", index + 1),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = if (selected) accentColor else TitaniumSecondary
            )
            Spacer(modifier = Modifier.width(10.dp))
            if (panel.imageUrl.startsWith("https://")) {
                AsyncImage(
                    model = panel.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text(
                text = panel.headline,
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PlainTextReportBody(
    session: ReportSession,
    accentColor: Color,
    onOpenUrlInWindow: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSurface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.7f))
    ) {
        LazyColumn(
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(session.panels) { idx, panel ->
                Column {
                    Text(
                        text = String.format("%02d · %s", idx + 1, panel.headline),
                        style = MaterialTheme.typography.titleMedium,
                        color = accentColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = panel.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TitaniumPrimary
                    )
                    if (panel.referenceUrl.startsWith("https://")) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = panel.referenceUrl,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = accentColor.copy(alpha = 0.82f),
                            modifier = Modifier.clickable { onOpenUrlInWindow(panel.referenceUrl, panel.headline) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TheaterControlsBar(
    session: ReportSession,
    amplitude: Float,
    accentColor: Color,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
    onSave: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSurface.copy(alpha = 0.76f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPrev,
                    enabled = session.activeIndex > 0,
                    modifier = Modifier.testTag("theater_prev_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.theater_prev))
                }
                MicroAudioBars(
                    accentColor = accentColor,
                    isPlaying = session.isPlaying,
                    amplitude = amplitude,
                    modifier = Modifier
                        .width(56.dp)
                        .height(18.dp)
                        .padding(horizontal = 4.dp)
                )
                IconButton(
                    onClick = onNext,
                    enabled = session.activeIndex < session.panels.lastIndex,
                    modifier = Modifier.testTag("theater_next_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.theater_next))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRepeat,
                    modifier = Modifier.testTag("theater_repeat_button")
                ) {
                    Icon(Icons.Outlined.Replay, contentDescription = stringResource(R.string.theater_repeat), tint = TitaniumSecondary)
                }
                TextButton(
                    onClick = onSave,
                    modifier = Modifier.testTag("theater_save_button")
                ) {
                    Icon(
                        Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = accentColor
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = stringResource(R.string.theater_save), color = accentColor)
                }
            }
        }
    }
}

@Composable
private fun EmptyTheaterState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.ViewCarousel,
                    contentDescription = null,
                    tint = CyanPresence,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.theater_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TitaniumPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.theater_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TitaniumSecondary
                )
            }
        }
    }
}
