package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.godseye.GodsEyeEntity
import com.example.godseye.GodsEyeLayer
import com.example.godseye.GodsEyeShaderMode
import com.example.shizuku.ShizukuSnapshot
import com.example.ui.CapitainUiState
import com.example.ui.presence.AmbientSpaceBackdrop
import com.example.ui.presence.PresenceOrb
import com.example.ui.presence.VoiceWaveformBar
import com.example.ui.state.AuraPhase
import com.example.ui.state.ConversationEntry
import com.example.ui.state.PresenceMode
import com.example.ui.state.ReportDisplayMode
import com.example.ui.theater.ReportTheaterScreen
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.ArtisticTypographyEngine
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDeepContainer
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.TitaniumPrimary
import com.example.ui.theme.TitaniumSecondary

@Composable
fun CommandScreen(
    uiState: CapitainUiState,
    shizukuSnapshot: ShizukuSnapshot,
    amplitude: Float,
    activeSpokenSegment: String,
    conversation: List<ConversationEntry>,
    onOpenMenu: () -> Unit,
    onSubmitPrompt: (String) -> Unit,
    onToggleVoice: () -> Unit,
    onOpenTokenModal: () -> Unit,
    onKillSwitch: () -> Unit,
    onOpenSystemBriefing: () -> Unit,
    onOpenUrlInWindow: (String, String) -> Unit,
    onSelectReportIndex: (Int) -> Unit,
    onRepeatReport: () -> Unit,
    onToggleReportPlainText: () -> Unit,
    onChangeReportMode: (ReportDisplayMode) -> Unit,
    onSaveReport: () -> Unit,
    onCloseReport: () -> Unit,
    modifier: Modifier = Modifier,
    activeEmotionTag: String = "CALM",
    isMediaSilenced: Boolean = false,
    activeVoiceBackend: String = "KOKORO-82M",
    onCycleVoiceFont: () -> Unit = {},
    onGodsEyeToggleLayer: (GodsEyeLayer) -> Unit = {},
    onGodsEyeSelectShader: (GodsEyeShaderMode) -> Unit = {},
    onGodsEyeSelectEntity: (GodsEyeEntity?) -> Unit = {},
    onGodsEyeToggleExpanded: () -> Unit = {},
    onGodsEyeToggle3D: () -> Unit = {},
    onGodsEyeRefresh: () -> Unit = {},
    onGodsEyeAnalyzeInUbuntu: ((GodsEyeEntity) -> Unit)? = null
) {
    var consoleOpen by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    val activeReport = uiState.activeReport
    val reportActive = activeReport != null

    val orbBgScale by animateFloatAsState(
        targetValue = when {
            reportActive -> 0.86f
            uiState.presenceMode == PresenceMode.WORKING -> 0.65f
            else -> 1f
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "orb_bg_scale"
    )
    val orbBgAlpha by animateFloatAsState(
        targetValue = when {
            reportActive -> 0.28f
            uiState.presenceMode == PresenceMode.WORKING -> 0.22f
            else -> 1f
        },
        animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
        label = "orb_bg_alpha"
    )

    val latestCaption = when {
        activeSpokenSegment.isNotBlank() -> activeSpokenSegment
        uiState.aura.phase != AuraPhase.OFF && uiState.aura.statusText.isNotBlank() -> uiState.aura.statusText
        uiState.presenceMode == PresenceMode.ERROR && uiState.statusMessage.isNotBlank() -> uiState.statusMessage
        uiState.presenceMode == PresenceMode.WORKING && uiState.streamingDraft.isNotBlank() -> uiState.streamingDraft.takeLast(180)
        conversation.isNotEmpty() && uiState.presenceMode == PresenceMode.IDLE -> stringResource(R.string.stage_ready_prompt)
        else -> stringResource(R.string.stage_ready_prompt)
    }

    val haptic = LocalHapticFeedback.current
    val moodAccent = Color(uiState.mood.accentHex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        val compactHeight = maxHeight < 640.dp
        val orbDiameter = when {
            compactHeight -> 208.dp
            maxWidth >= 600.dp -> 304.dp
            else -> 282.dp
        }

        AmbientSpaceBackdrop(
            accentColor = moodAccent,
            reducedMotion = uiState.reducedMotion
        )

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ReferenceTopBar(
                onOpenMenu = onOpenMenu,
                onOpenSettings = onOpenTokenModal
            )

            Spacer(modifier = Modifier.height(if (compactHeight || reportActive) 4.dp else 12.dp))

            LiveStatusPill(
                mode = uiState.presenceMode,
                moodColor = moodAccent,
                hasToken = uiState.hasToken,
                voiceBackend = activeVoiceBackend,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (shizukuSnapshot.isConnected || uiState.hasToken) {
                        onOpenSystemBriefing()
                    } else {
                        onOpenTokenModal()
                    }
                }
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = orbBgScale
                            scaleY = orbBgScale
                            alpha = orbBgAlpha
                        },
                    contentAlignment = Alignment.Center
                ) {
                    PresenceOrb(
                        mode = if (reportActive && uiState.presenceMode == PresenceMode.WORKING) {
                            PresenceMode.IDLE
                        } else {
                            uiState.presenceMode
                        },
                        amplitude = amplitude,
                        reducedMotion = uiState.reducedMotion,
                        onClick = {
                            if (!reportActive) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onToggleVoice()
                            }
                        },
                        orbSize = orbDiameter,
                        showFloorReflection = !compactHeight && !reportActive,
                        forceVisible = true,
                        moodColor = moodAccent
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = reportActive,
                    enter = fadeIn(tween(260)) + slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 7 },
                    exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 7 },
                    modifier = Modifier.fillMaxSize()
                ) {
                    ReportTheaterScreen(
                        session = activeReport,
                        activeSpokenSegment = activeSpokenSegment,
                        amplitude = amplitude,
                        accentColor = moodAccent,
                        voiceFontPreset = uiState.settings.voiceFontPreset,
                        activeEmotionTag = activeEmotionTag,
                        onSelectIndex = onSelectReportIndex,
                        onRepeat = onRepeatReport,
                        onTogglePlainText = onToggleReportPlainText,
                        onChangeMode = onChangeReportMode,
                        onOpenUrlInWindow = onOpenUrlInWindow,
                        onSave = onSaveReport,
                        onClose = onCloseReport,
                        onGodsEyeToggleLayer = onGodsEyeToggleLayer,
                        onGodsEyeSelectShader = onGodsEyeSelectShader,
                        onGodsEyeSelectEntity = onGodsEyeSelectEntity,
                        onGodsEyeToggleExpanded = onGodsEyeToggleExpanded,
                        onGodsEyeToggle3D = onGodsEyeToggle3D,
                        onGodsEyeRefresh = onGodsEyeRefresh,
                        onGodsEyeAnalyzeInUbuntu = onGodsEyeAnalyzeInUbuntu
                    )
                }

                if (!reportActive && uiState.presenceMode == PresenceMode.WORKING && uiState.streamingDraft.isNotBlank()) {
                    val streamSlice = uiState.streamingDraft.takeLast(240)
                    val streamComposition = remember(
                        streamSlice,
                        uiState.settings.voiceFontPreset,
                        moodAccent,
                        activeEmotionTag
                    ) {
                        ArtisticTypographyEngine.composeLiveText(
                            text = streamSlice,
                            preset = uiState.settings.voiceFontPreset,
                            accentColor = moodAccent,
                            baseColor = TitaniumPrimary,
                            emotionHint = activeEmotionTag,
                            segmentSeed = streamSlice.length / 18,
                            showLiveCursor = true
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                            .widthIn(max = 580.dp)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, ObsidianVoid.copy(alpha = 0.72f), ObsidianVoid.copy(alpha = 0.88f))
                                ),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = streamComposition.annotatedText,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = streamComposition.baseFontFamily,
                                lineHeight = 25.sp
                            ),
                            color = TitaniumPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (!reportActive) {
                val captionInteraction = remember { MutableInteractionSource() }
                val captionComposition = remember(
                    latestCaption,
                    uiState.settings.voiceFontPreset,
                    moodAccent,
                    activeEmotionTag,
                    activeSpokenSegment.length
                ) {
                    ArtisticTypographyEngine.composeLiveText(
                        text = latestCaption,
                        preset = uiState.settings.voiceFontPreset,
                        accentColor = moodAccent,
                        baseColor = TitaniumPrimary,
                        emotionHint = activeEmotionTag,
                        segmentSeed = latestCaption.hashCode(),
                        showLiveCursor = uiState.presenceMode == PresenceMode.SPEAKING && activeSpokenSegment.isNotBlank()
                    )
                }
                val showEditorialRules = uiState.presenceMode == PresenceMode.SPEAKING ||
                    uiState.presenceMode == PresenceMode.WORKING
                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 24.dp)
                        .clickable(interactionSource = captionInteraction, indication = null) {
                            consoleOpen = true
                        }
                        .testTag("stage_caption_text"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (showEditorialRules) {
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(1.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, AmberAttention.copy(alpha = 0.65f), Color.Transparent)
                                    )
                                )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    AnimatedContent(
                        targetState = latestCaption,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 5 })
                                .togetherWith(fadeOut(tween(150)))
                        },
                        label = "rolling_stage_caption"
                    ) { line ->
                        val lineComposition = remember(
                            line,
                            uiState.settings.voiceFontPreset,
                            moodAccent,
                            activeEmotionTag
                        ) {
                            ArtisticTypographyEngine.composeLiveText(
                                text = line,
                                preset = uiState.settings.voiceFontPreset,
                                accentColor = moodAccent,
                                baseColor = TitaniumPrimary,
                                emotionHint = activeEmotionTag,
                                segmentSeed = line.hashCode(),
                                showLiveCursor = uiState.presenceMode == PresenceMode.SPEAKING && activeSpokenSegment.isNotBlank()
                            )
                        }
                        Text(
                            text = lineComposition.annotatedText,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = lineComposition.baseFontFamily,
                                fontSize = if (compactHeight) 18.sp else 20.sp,
                                lineHeight = if (compactHeight) 25.sp else 29.sp
                            ),
                            color = TitaniumPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = if (consoleOpen) 2 else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (showEditorialRules) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(1.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, moodAccent.copy(alpha = 0.55f), Color.Transparent)
                                    )
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCycleVoiceFont()
                    },
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF07131F).copy(alpha = 0.62f),
                    border = BorderStroke(1.dp, moodAccent.copy(alpha = 0.34f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("voice_font_preset_chip")
                ) {
                    val chipText = if (isMediaSilenced) {
                        "Aa · ${uiState.settings.voiceFontPreset.shortTag} · VOZ SILENCIADA"
                    } else {
                        "Aa · ${captionComposition.activeFontLabel.uppercase()}"
                    }
                    Text(
                        text = chipText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            letterSpacing = 1.4.sp
                        ),
                        color = if (isMediaSilenced) AmberAttention else moodAccent.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(if (compactHeight) 10.dp else 18.dp))

                VoiceWaveformBar(
                    mode = uiState.presenceMode,
                    amplitude = amplitude,
                    reducedMotion = uiState.reducedMotion,
                    moodColor = Color(uiState.mood.accentHex),
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .padding(horizontal = 22.dp)
                )

                Spacer(modifier = Modifier.height(if (compactHeight) 14.dp else 26.dp))

                Surface(
                    shape = RoundedCornerShape(36.dp),
                    color = ObsidianSurface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.9f)),
                    modifier = Modifier
                        .padding(horizontal = 28.dp)
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isListening = uiState.presenceMode == PresenceMode.LISTENING
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                onClick = onToggleVoice,
                                shape = CircleShape,
                                color = if (isListening) CyanDeepContainer else ObsidianElevated,
                                border = BorderStroke(
                                    width = if (isListening) 1.8.dp else 1.2.dp,
                                    color = if (isListening) CyanPresence else AmberAttention.copy(alpha = 0.42f)
                                ),
                                modifier = Modifier
                                    .size(60.dp)
                                    .testTag("voice_toggle_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isListening) Icons.Outlined.Mic else Icons.Outlined.MicOff,
                                        contentDescription = if (isListening) {
                                            stringResource(R.string.stage_action_mute)
                                        } else {
                                            stringResource(R.string.stage_action_listen)
                                        },
                                        tint = if (isListening) CyanPresence else TitaniumPrimary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = (if (isListening) {
                                    stringResource(R.string.stage_action_mute)
                                } else {
                                    stringResource(R.string.stage_action_listen)
                                }).uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    letterSpacing = 1.6.sp,
                                    fontSize = 9.5.sp
                                ),
                                color = if (isListening) CyanPresence else TitaniumSecondary
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(42.dp)
                                .background(ObsidianOutline.copy(alpha = 0.85f))
                        )

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                onClick = onKillSwitch,
                                shape = CircleShape,
                                color = Color(0xFF1A0D10).copy(alpha = 0.95f),
                                border = BorderStroke(1.8.dp, CrimsonRisk.copy(alpha = 0.85f)),
                                modifier = Modifier
                                    .size(60.dp)
                                    .testTag("stage_kill_switch_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.CallEnd,
                                        contentDescription = stringResource(R.string.stage_action_end),
                                        tint = CrimsonRisk,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.stage_action_end).uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    letterSpacing = 1.6.sp,
                                    fontSize = 9.5.sp
                                ),
                                color = TitaniumSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (compactHeight) 14.dp else 22.dp))
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isListening = uiState.presenceMode == PresenceMode.LISTENING
                    Surface(
                        onClick = onToggleVoice,
                        shape = CircleShape,
                        color = if (isListening) CyanDeepContainer else Color(0xFF0E1520),
                        border = BorderStroke(1.4.dp, if (isListening) CyanPresence else Color(0xFF3E4C5E)),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("inline_voice_toggle_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isListening) Icons.Outlined.Mic else Icons.Outlined.MicOff,
                                contentDescription = stringResource(R.string.stage_action_listen),
                                tint = if (isListening) CyanPresence else TitaniumPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    VoiceWaveformBar(
                        mode = uiState.presenceMode,
                        amplitude = amplitude,
                        reducedMotion = uiState.reducedMotion,
                        moodColor = Color(uiState.mood.accentHex),
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                    )
                    Surface(
                        onClick = onKillSwitch,
                        shape = CircleShape,
                        color = Color(0xFF170B0E),
                        border = BorderStroke(1.6.dp, CrimsonRisk),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("inline_kill_switch_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CallEnd,
                                contentDescription = stringResource(R.string.stage_action_end),
                                tint = CrimsonRisk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = consoleOpen) {
                QuickCommandBar(
                    text = inputText,
                    onTextChange = { inputText = it },
                    onOpenHistory = { consoleOpen = !consoleOpen },
                    onSend = {
                        val clean = inputText.trim()
                        if (clean.isNotEmpty()) {
                            onSubmitPrompt(clean)
                            inputText = ""
                            consoleOpen = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            CurvedConsoleBezel(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    consoleOpen = !consoleOpen
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("curved_console_bezel")
            )
        }

        AnimatedVisibility(
            visible = consoleOpen,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ConsoleSheetOverlay(
                inputText = inputText,
                onInputChange = { inputText = it },
                conversation = conversation,
                onQuickPrompt = {
                    onSubmitPrompt(it)
                    consoleOpen = false
                },
                onOpenSystemBriefing = {
                    onOpenSystemBriefing()
                    consoleOpen = false
                },
                onOpenUrlInWindow = { url, title ->
                    onOpenUrlInWindow(url, title)
                    consoleOpen = false
                },
                onSend = {
                    if (inputText.isNotBlank()) {
                        onSubmitPrompt(inputText)
                        inputText = ""
                        consoleOpen = false
                    }
                },
                onClose = { consoleOpen = false }
            )
        }
    }
}

@Composable
private fun ReferenceTopBar(
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = onOpenMenu,
            modifier = Modifier.testTag("open_menu_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Menu,
                contentDescription = stringResource(R.string.cd_open_menu),
                tint = TitaniumPrimary,
                modifier = Modifier.size(28.dp)
            )
        }

        val shimmer = rememberInfiniteTransition(label = "brand_shimmer")
        val sweep by shimmer.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "brand_sweep"
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .drawBehind {
                    val startX = size.width * 0.12f
                    val endX = size.width * 0.88f
                    val y = size.height * 0.58f
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, CyanPresence.copy(alpha = 0.35f), Color.Transparent)
                        ),
                        start = Offset(startX, y),
                        end = Offset(endX, y),
                        strokeWidth = 1.dp.toPx()
                    )
                    val glintX = startX + (endX - startX) * sweep
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent),
                            startX = glintX - 28.dp.toPx(),
                            endX = glintX + 28.dp.toPx()
                        ),
                        start = Offset((glintX - 28.dp.toPx()).coerceAtLeast(startX), y),
                        end = Offset((glintX + 28.dp.toPx()).coerceAtMost(endX), y),
                        strokeWidth = 1.6.dp.toPx()
                    )
                }
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = TextStyle(
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = 3.2.sp,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White, Color(0xFF9FB4C9))
                    )
                ),
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = stringResource(R.string.brand_subtitle).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 2.6.sp,
                    fontSize = 10.sp
                ),
                color = TitaniumSecondary,
                maxLines = 1
            )
        }

        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("open_token_modal_button")
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_hex_settings),
                contentDescription = stringResource(R.string.cd_settings),
                tint = TitaniumPrimary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun LiveStatusPill(
    mode: PresenceMode,
    moodColor: Color,
    hasToken: Boolean,
    voiceBackend: String = "KOKORO-82M",
    onClick: () -> Unit
) {
    val label = when (mode) {
        PresenceMode.IDLE -> stringResource(R.string.state_idle)
        PresenceMode.LISTENING -> stringResource(R.string.state_listening)
        PresenceMode.SPEAKING -> stringResource(R.string.state_speaking)
        PresenceMode.WORKING -> stringResource(R.string.state_working)
        PresenceMode.ERROR -> stringResource(R.string.state_error)
        PresenceMode.SLEEP -> stringResource(R.string.state_sleep)
    }

    val accent = when {
        mode == PresenceMode.ERROR -> CrimsonRisk
        !hasToken && mode == PresenceMode.IDLE -> AmberAttention
        else -> moodColor
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = ObsidianSurface.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.52f)),
        modifier = Modifier.testTag("live_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(modifier = Modifier.size(10.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, accent, accent.copy(alpha = 0.12f)),
                        center = c,
                        radius = size.minDimension * 0.62f
                    ),
                    radius = size.minDimension * 0.62f,
                    center = c
                )
            }
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(
                    letterSpacing = 1.9.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = TitaniumPrimary
            )
            Text(
                text = "·",
                color = TitaniumSecondary.copy(alpha = 0.6f),
                fontSize = 12.sp
            )
            Text(
                text = voiceBackend,
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.1.sp,
                    fontSize = 9.5.sp
                ),
                color = AmberAttention.copy(alpha = 0.90f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickCommandBar(
    text: String,
    onTextChange: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Color(0xFF0C1522).copy(alpha = 0.92f),
        border = BorderStroke(
            width = 1.dp,
            color = if (text.isNotBlank()) CyanPresence.copy(alpha = 0.78f) else ObsidianOutline
        ),
        modifier = modifier.height(50.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenHistory,
                modifier = Modifier.testTag("quick_history_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = stringResource(R.string.cd_open_console),
                    tint = TitaniumSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = stringResource(R.string.command_input_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TitaniumSecondary.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = TitaniumPrimary),
                    cursorBrush = SolidColor(CyanPresence),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_command_input")
                )
            }
            IconButton(
                onClick = onSend,
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("quick_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.command_send),
                    tint = if (text.isNotBlank()) CyanPresence else TitaniumSecondary.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun CurvedConsoleBezel(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val openCd = stringResource(R.string.cd_open_console)
    Box(
        modifier = modifier
            .height(52.dp)
            .clickable(onClick = onClick, onClickLabel = openCd),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val shoulderY = h * 0.62f
            val crownY = h * 0.18f

            val fillPath = Path().apply {
                moveTo(0f, shoulderY)
                cubicTo(w * 0.08f, shoulderY, w * 0.10f, crownY, w * 0.22f, crownY)
                lineTo(w * 0.78f, crownY)
                cubicTo(w * 0.90f, crownY, w * 0.92f, shoulderY, w, shoulderY)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0D1724), Color(0xFF050A11))
                )
            )

            val rimPath = Path().apply {
                moveTo(0f, shoulderY)
                cubicTo(w * 0.08f, shoulderY, w * 0.10f, crownY, w * 0.22f, crownY)
                lineTo(w * 0.78f, crownY)
                cubicTo(w * 0.90f, crownY, w * 0.92f, shoulderY, w, shoulderY)
            }
            drawPath(
                path = rimPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF233042),
                        Color(0xFF9EB4CC),
                        CyanPresence.copy(alpha = 0.75f),
                        Color(0xFF9EB4CC),
                        Color(0xFF233042)
                    )
                ),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            )

            val pillW = w * 0.28f
            val pillY = h * 0.56f
            drawLine(
                color = AmberAttention.copy(alpha = 0.25f),
                start = Offset(w / 2f - pillW / 2f, pillY),
                end = Offset(w / 2f + pillW / 2f, pillY),
                strokeWidth = 8.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(AmberAttention.copy(alpha = 0.85f), CyanPresence, AmberAttention.copy(alpha = 0.85f))
                ),
                start = Offset(w / 2f - pillW / 2f, pillY),
                end = Offset(w / 2f + pillW / 2f, pillY),
                strokeWidth = 2.8.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        Text(
            text = "COMANDO",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                letterSpacing = 2.8.sp
            ),
            color = TitaniumSecondary.copy(alpha = 0.65f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 5.dp)
        )
    }
}

@Composable
private fun ConsoleSheetOverlay(
    inputText: String,
    onInputChange: (String) -> Unit,
    conversation: List<ConversationEntry>,
    onQuickPrompt: (String) -> Unit,
    onOpenSystemBriefing: () -> Unit,
    onOpenUrlInWindow: (String, String) -> Unit,
    onSend: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val quickWeb = stringResource(R.string.prompt_quick_web)
    val quickBriefing = stringResource(R.string.prompt_quick_briefing)
    val quickWiki = stringResource(R.string.prompt_quick_wiki)

    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "CONSOLA DE COMANDO",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanPresence
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_console_button")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cerrar consola", tint = TitaniumSecondary)
                }
            }

            if (conversation.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(conversation.takeLast(4), key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianElevated,
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = entry.userText,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CyanPresence,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = entry.assistantText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TitaniumPrimary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (entry.sources.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(entry.sources) { (title, url) ->
                                            AssistChip(
                                                onClick = {
                                                    onOpenUrlInWindow(url, title)
                                                },
                                                label = { Text(title.take(22), maxLines = 1) },
                                                leadingIcon = {
                                                    Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(defaultQuickLaunchApps.take(6), key = { it.key }) { appItem ->
                    AssistChip(
                        onClick = { onOpenUrlInWindow(appItem.query, appItem.label) },
                        label = { Text(appItem.label) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(appItem.dotColor, CircleShape)
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = ObsidianElevated,
                            labelColor = TitaniumPrimary
                        ),
                        border = BorderStroke(1.dp, appItem.dotColor.copy(alpha = 0.45f))
                    )
                }
                item {
                    AssistChip(
                        onClick = onOpenSystemBriefing,
                        label = { Text(quickBriefing) },
                        leadingIcon = { Icon(Icons.Outlined.ViewCarousel, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = ObsidianElevated,
                            labelColor = TitaniumPrimary,
                            leadingIconContentColor = CyanPresence
                        ),
                        border = BorderStroke(1.dp, ObsidianOutline)
                    )
                }
                item {
                    AssistChip(
                        onClick = { onQuickPrompt(quickWeb) },
                        label = { Text(quickWeb) },
                        leadingIcon = { Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = ObsidianElevated,
                            labelColor = TitaniumPrimary,
                            leadingIconContentColor = CyanPresence
                        ),
                        border = BorderStroke(1.dp, ObsidianOutline)
                    )
                }
                item {
                    AssistChip(
                        onClick = { onQuickPrompt(quickWiki) },
                        label = { Text(quickWiki) },
                        leadingIcon = { Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = ObsidianElevated,
                            labelColor = TitaniumPrimary,
                            leadingIconContentColor = CyanPresence
                        ),
                        border = BorderStroke(1.dp, ObsidianOutline)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    placeholder = { Text(stringResource(R.string.command_input_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPresence,
                        unfocusedBorderColor = ObsidianOutline,
                        focusedContainerColor = ObsidianElevated,
                        unfocusedContainerColor = ObsidianElevated
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_input_field")
                )
                Surface(
                    onClick = onSend,
                    shape = RoundedCornerShape(14.dp),
                    color = if (inputText.isNotBlank()) CyanPresence else ObsidianElevated,
                    border = BorderStroke(1.dp, if (inputText.isNotBlank()) CyanPresence else ObsidianOutline),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("send_command_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.command_send),
                            tint = if (inputText.isNotBlank()) ObsidianVoid else TitaniumSecondary
                        )
                    }
                }
            }
        }
    }
}
