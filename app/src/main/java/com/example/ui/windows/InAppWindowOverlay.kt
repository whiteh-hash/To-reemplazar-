package com.example.ui.windows

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Outline
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.ViewStream
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDeepContainer
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TitaniumPrimary
import com.example.ui.theme.TitaniumSecondary
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt

private val blockedAdHosts = setOf(
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "adservice.google.com",
    "adnxs.com",
    "taboola.com",
    "outbrain.com",
    "scorecardresearch.com",
    "moatads.com"
)

private val youtubeVideoIdRegex = Regex("""(?:[?&]v=|/embed/|/shorts/|youtu\.be/)([A-Za-z0-9_-]{11})""")

private fun extractYouTubeVideoId(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return youtubeVideoIdRegex.find(url)?.groupValues?.getOrNull(1)
}

private fun windowBrandDotColor(window: FloatingWindowState): Color {
    val lower = "${window.appKey} ${window.url}".lowercase()
    return when {
        window.kind == InAppWindowKind.YOUTUBE || lower.contains("youtube") || lower.contains("youtu.be") -> Color(0xFFFF4E45)
        lower.contains("spotify") -> Color(0xFF1DB954)
        lower.contains("twitch") -> Color(0xFF9146FF)
        else -> CyanPresence
    }
}

private val responsiveFitJs = """
    (function() {
        try {
            var meta = document.querySelector('meta[name="viewport"]');
            var content = 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no';
            if (!meta) {
                meta = document.createElement('meta');
                meta.name = 'viewport';
                if (document.head) document.head.appendChild(meta);
            }
            if (meta) meta.setAttribute('content', content);

            if (!document.getElementById('capitain-fit-style')) {
                var st = document.createElement('style');
                st.id = 'capitain-fit-style';
                st.innerHTML = [
                    'html, body { max-width: 100vw !important; overflow-x: hidden !important; margin: 0 !important; background: #04060A !important; }',
                    'video { object-fit: contain !important; background: #000 !important; width: 100% !important; }',
                    '#player-container-id, .player-container, ytm-player-control-overlay { width: 100% !important; max-width: 100vw !important; }',
                    'ytm-pivot-bar-renderer, .open-app-button, ytm-mealbar-promo-renderer, .mobile-topbar-banner, ytm-upsell-dialog-renderer { display: none !important; }'
                ].join(' ');
                if (document.head) document.head.appendChild(st);
            }

            if (!window.__capPatchedOpen) {
                window.__capPatchedOpen = true;
                window.open = function(u) {
                    if (u && typeof u === 'string') {
                        if (u.indexOf('https://') === 0 || u.indexOf('/') === 0) {
                            window.location.href = u;
                        }
                    }
                    return null;
                };
            }
        } catch (e) {}
    })();
""".trimIndent()

private val mediaWatchJs = """
    (function() {
        try {
            if (!window.__capUserInteractHooked) {
                window.__capUserInteractHooked = true;
                var markUser = function() {
                    window.__capUserInteracted = true;
                    if (window.__capPlayTimer) {
                        clearInterval(window.__capPlayTimer);
                        window.__capPlayTimer = null;
                    }
                };
                document.addEventListener('pointerdown', markUser, { capture: true, passive: true });
                document.addEventListener('touchstart', markUser, { capture: true, passive: true });
            }
            if (window.__capMediaWatcherInstalled) return;
            window.__capMediaWatcherInstalled = true;
            var lastNotify = 0;
            var notify = function() {
                try {
                    var now = Date.now();
                    if (now - lastNotify < 3000) return;
                    lastNotify = now;
                    if (window.CapitainAudioBridge && window.CapitainAudioBridge.onMediaPlaying) {
                        window.CapitainAudioBridge.onMediaPlaying();
                    }
                } catch (e) {}
            };
            document.addEventListener('play', function(ev) {
                if (ev && ev.target && (ev.target.tagName === 'VIDEO' || ev.target.tagName === 'AUDIO')) {
                    notify();
                }
            }, true);
            document.addEventListener('playing', function(ev) {
                if (ev && ev.target && (ev.target.tagName === 'VIDEO' || ev.target.tagName === 'AUDIO')) {
                    notify();
                }
            }, true);
        } catch (e) {}
    })();
""".trimIndent()

private fun buildAutoPlayJs(url: String): String? {
    val lower = url.lowercase()
    return when {
        lower.contains("youtube.com/results") -> """
            (function() {
                try {
                    if (window.__capAutoPlayedUrl === location.href || window.__capUserInteracted) return;
                    if (window.__capPlayTimer) clearInterval(window.__capPlayTimer);
                    var tries = 0;
                    window.__capPlayTimer = setInterval(function() {
                        try {
                            if (window.__capUserInteracted) {
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                                return;
                            }
                            tries++;
                            var link = document.querySelector('a[href*="/watch?v="]');
                            if (link && link.href) {
                                window.__capAutoPlayedUrl = location.href;
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                                window.location.href = link.href;
                            }
                            if (tries > 16) {
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                            }
                        } catch (e) { clearInterval(window.__capPlayTimer); }
                    }, 480);
                } catch (e) {}
            })();
        """.trimIndent()
        lower.contains("youtube.com/watch") || lower.contains("youtube.com/embed") || lower.contains("youtube.com/shorts") || lower.contains("music.youtube.com") -> """
            (function() {
                try {
                    if (window.__capAutoPlayedUrl === location.href || window.__capUserInteracted) return;
                    if (window.__capPlayTimer) clearInterval(window.__capPlayTimer);
                    var tries = 0;
                    var rejects = 0;
                    var attempting = false;
                    var usedMutedKick = false;
                    var dismissOverlays = function() {
                        var selectors = [
                            'button[aria-label*="Aceptar" i]',
                            'button[aria-label*="Accept" i]',
                            'button[aria-label*="Rechazar todo" i]',
                            'button[aria-label*="Reject all" i]',
                            'ytm-mealbar-promo-renderer .yt-spec-button-shape-next--text',
                            'button[aria-label*="No gracias" i]'
                        ];
                        for (var i = 0; i < selectors.length; i++) {
                            var el = document.querySelector(selectors[i]);
                            if (el && el.offsetParent !== null) {
                                try { el.click(); } catch (e) {}
                            }
                        }
                    };
                    var clickPlayButtons = function() {
                        var btns = [
                            '.ytp-large-play-button',
                            '.ytm-play-button',
                            'button[aria-label*="Reproducir" i]',
                            'button[aria-label*="Play video" i]',
                            'button[aria-label="Play" i]',
                            '.player-control-play-pause-icon'
                        ];
                        for (var j = 0; j < btns.length; j++) {
                            var b = document.querySelector(btns[j]);
                            if (b) {
                                try { b.click(); } catch (e) {}
                                return true;
                            }
                        }
                        return false;
                    };
                    window.__capPlayTimer = setInterval(function() {
                        try {
                            if (window.__capUserInteracted || window.__capAutoPlayedUrl === location.href) {
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                                return;
                            }
                            tries++;
                            dismissOverlays();
                            var v = document.querySelector('video');
                            if (v) {
                                if (!v.paused && v.currentTime > 0.15) {
                                    if (usedMutedKick && v.muted) {
                                        try { v.muted = false; } catch (e) {}
                                    }
                                    window.__capAutoPlayedUrl = location.href;
                                    if (window.CapitainAudioBridge && window.CapitainAudioBridge.onMediaPlaying) {
                                        window.CapitainAudioBridge.onMediaPlaying();
                                    }
                                    clearInterval(window.__capPlayTimer);
                                    window.__capPlayTimer = null;
                                    return;
                                }
                                if (v.readyState >= 1 && !attempting) {
                                    attempting = true;
                                    v.playsInline = true;
                                    if (rejects >= 2 && !usedMutedKick) {
                                        usedMutedKick = true;
                                        v.muted = true;
                                    } else if (!usedMutedKick) {
                                        v.muted = false;
                                    }
                                    var p = v.play();
                                    if (p && typeof p.then === 'function') {
                                        p.then(function() {
                                            attempting = false;
                                            if (usedMutedKick) {
                                                try { v.muted = false; } catch (e) {}
                                            }
                                            if (!v.paused) {
                                                window.__capAutoPlayedUrl = location.href;
                                                if (window.CapitainAudioBridge && window.CapitainAudioBridge.onMediaPlaying) {
                                                    window.CapitainAudioBridge.onMediaPlaying();
                                                }
                                                clearInterval(window.__capPlayTimer);
                                                window.__capPlayTimer = null;
                                            }
                                        }).catch(function() {
                                            attempting = false;
                                            rejects++;
                                            clickPlayButtons();
                                        });
                                    } else {
                                        attempting = false;
                                    }
                                } else if (v.readyState === 0) {
                                    clickPlayButtons();
                                }
                            } else {
                                clickPlayButtons();
                            }
                            if (tries > 24) {
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                            }
                        } catch (e) {}
                    }, 480);
                } catch (e) {}
            })();
        """.trimIndent()
        lower.contains("open.spotify.com") || lower.contains("soundcloud.com") || lower.contains("deezer.com") || lower.contains("twitch.tv") -> """
            (function() {
                try {
                    if (window.__capAutoPlayedUrl === location.href || window.__capUserInteracted) return;
                    if (window.__capPlayTimer) clearInterval(window.__capPlayTimer);
                    var tries = 0;
                    window.__capPlayTimer = setInterval(function() {
                        try {
                            if (window.__capUserInteracted) {
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                                return;
                            }
                            tries++;
                            var media = document.querySelector('video, audio');
                            if (media && media.readyState >= 1) {
                                media.muted = false;
                                var p = media.play();
                                if (p && typeof p.then === 'function') {
                                    p.then(function() {
                                        window.__capAutoPlayedUrl = location.href;
                                        clearInterval(window.__capPlayTimer);
                                        window.__capPlayTimer = null;
                                    }).catch(function() {});
                                }
                                return;
                            }
                            var btn = document.querySelector('[data-testid="play-button"], .playButton');
                            if (btn && (!media || media.paused)) {
                                window.__capAutoPlayedUrl = location.href;
                                btn.click();
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                            }
                            if (tries > 16) {
                                clearInterval(window.__capPlayTimer);
                                window.__capPlayTimer = null;
                            }
                        } catch (e) { clearInterval(window.__capPlayTimer); }
                    }, 560);
                } catch (e) {}
            })();
        """.trimIndent()
        else -> null
    }
}

private class CapitainAudioBridge(
    private val onPlaying: () -> Unit
) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var lastDispatchedMs = 0L

    @JavascriptInterface
    fun onMediaPlaying() {
        val now = System.currentTimeMillis()
        if (now - lastDispatchedMs < 3000L) return
        lastDispatchedMs = now
        mainHandler.post { onPlaying() }
    }
}

private class ClippedWebHost(
    context: android.content.Context,
    private val cornerRadiusPx: Float
) : FrameLayout(context) {
    init {
        clipChildren = true
        clipToPadding = true
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val topOffset = (-cornerRadiusPx).roundToInt()
                    outline.setRoundRect(0, topOffset, view.width, view.height, cornerRadiusPx)
                }
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidateOutline()
    }
}

@Composable
fun InAppWindowOverlay(
    windows: List<FloatingWindowState>,
    adBlockEnabled: Boolean = true,
    isTiledMode: Boolean = false,
    splitX: Float = 0.5f,
    splitY: Float = 0.5f,
    onSplitChange: (Float, Float) -> Unit = { _, _ -> },
    onToggleTileMode: () -> Unit = {},
    onClearAll: () -> Unit = {},
    onBringToFront: (String) -> Unit,
    onMoveWindow: (String, Float, Float) -> Unit,
    onResizeWindow: (String, Float, Float) -> Unit,
    onToggleMinimize: (String) -> Unit,
    onToggleMaximize: (String) -> Unit,
    onCloseWindow: (String) -> Unit,
    onSaveBookmark: (title: String, url: String, kind: String) -> Unit = { _, _, _ -> },
    onAddToQueue: (title: String, url: String) -> Unit = { _, _ -> },
    onMediaPlaybackStarted: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (windows.isEmpty()) return

    val context = LocalContext.current
    val latestAdBlock by rememberUpdatedState(adBlockEnabled)
    val latestOnMediaStarted by rememberUpdatedState(onMediaPlaybackStarted)
    val webViews = remember { mutableStateMapOf<String, WebView>() }
    val crashedIds = remember { mutableStateMapOf<String, Boolean>() }
    val loadedSeq = remember { mutableStateMapOf<String, Int>() }
    val autoPlayFlags = remember { mutableStateMapOf<String, Boolean>() }
    val pageProgress = remember { mutableStateMapOf<String, Int>() }
    val pageTitles = remember { mutableStateMapOf<String, String>() }
    val recreateNonce = remember { mutableStateMapOf<String, Int>() }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customFullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    val activeIds = windows.map { it.id }.toSet()

    DisposableEffect(activeIds) {
        val removed = webViews.keys.filter { it !in activeIds }
        removed.forEach { id ->
            runCatching {
                webViews.remove(id)?.apply {
                    stopLoading()
                    loadUrl("about:blank")
                    onPause()
                    (parent as? ViewGroup)?.removeView(this)
                    destroy()
                }
            }
            crashedIds.remove(id)
            pageProgress.remove(id)
            pageTitles.remove(id)
            loadedSeq.remove(id)
            autoPlayFlags.remove(id)
            recreateNonce.remove(id)
        }
        onDispose { }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { customFullscreenCallback?.onCustomViewHidden() }
            webViews.values.forEach { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.onPause()
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.destroy()
                }
            }
            webViews.clear()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val containerWidthDp = maxWidth.value
        val containerHeightDp = maxHeight.value
        val allVisible = windows.filter { !it.isMinimized }
        val anyMaximized = allVisible.any { it.isMaximized }
        val effectiveTiled = isTiledMode && !anyMaximized
        val visibleWindows = if (effectiveTiled) {
            allVisible.take(4).sortedBy { it.zIndex }
        } else {
            allVisible.sortedBy { it.zIndex }
        }
        val tiledOrdered = if (effectiveTiled) allVisible.take(4) else emptyList()
        val overflowMinimized = if (effectiveTiled && allVisible.size > 4) allVisible.drop(4) else emptyList()
        val minimizedWindows = windows.filter { it.isMinimized } + overflowMinimized

        val topInsetDp = 58f
        val bottomInsetDp = if (minimizedWindows.isNotEmpty()) 112f else 66f
        val gapDp = 6f
        val sideInsetDp = 6f
        val areaW = (containerWidthDp - sideInsetDp * 2f).coerceAtLeast(160f)
        val areaH = (containerHeightDp - topInsetDp - bottomInsetDp).coerceAtLeast(160f)

        var liveSplitX by remember(splitX) { mutableFloatStateOf(splitX.coerceIn(WindowLayoutSolver.MIN_SPLIT, WindowLayoutSolver.MAX_SPLIT)) }
        var liveSplitY by remember(splitY) { mutableFloatStateOf(splitY.coerceIn(WindowLayoutSolver.MIN_SPLIT, WindowLayoutSolver.MAX_SPLIT)) }

        val tiledRects = if (effectiveTiled) {
            WindowLayoutSolver.computeTiledRects(
                count = tiledOrdered.size,
                containerWidthDp = containerWidthDp,
                containerHeightDp = containerHeightDp,
                topInsetDp = topInsetDp,
                bottomInsetDp = bottomInsetDp,
                sideInsetDp = sideInsetDp,
                gapDp = gapDp,
                splitX = liveSplitX,
                splitY = liveSplitY
            )
        } else {
            emptyList()
        }
        val tiledRectMap = if (effectiveTiled) {
            tiledOrdered.mapIndexedNotNull { idx, w -> tiledRects.getOrNull(idx)?.let { w.id to it } }.toMap()
        } else {
            emptyMap()
        }

        // Top floating control strip: Mosaico 4x toggle + Limpiar todo
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp, start = 10.dp, end = 10.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                onClick = onToggleTileMode,
                shape = RoundedCornerShape(50),
                color = if (isTiledMode) CyanDeepContainer.copy(alpha = 0.94f) else ObsidianSurface.copy(alpha = 0.90f),
                border = BorderStroke(1.dp, if (isTiledMode) CyanPresence else ObsidianOutline),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("windows_tile_mode_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isTiledMode) Icons.Outlined.GridView else Icons.Outlined.ViewStream,
                        contentDescription = "Alternar mosaico sin solapes",
                        tint = CyanPresence,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isTiledMode) "Mosaico (${tiledOrdered.size}/4)" else "Mosaico (${allVisible.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = TitaniumPrimary,
                        maxLines = 1
                    )
                }
            }

            Surface(
                onClick = onClearAll,
                shape = RoundedCornerShape(50),
                color = ObsidianSurface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.72f)),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("windows_clear_all_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = "Limpiar todas las ventanas y reportes",
                        tint = CrimsonRisk,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Limpiar todo",
                        style = MaterialTheme.typography.labelMedium,
                        color = TitaniumPrimary,
                        maxLines = 1
                    )
                }
            }
        }

        visibleWindows.forEach { win ->
            key(win.id) {
                autoPlayFlags[win.id] = win.autoPlay
                val nonce = recreateNonce[win.id] ?: 0
                val webView = remember(win.id, nonce) {
                    webViews[win.id]?.takeIf { crashedIds[win.id] != true } ?: createConfiguredWebView(
                        context = context,
                        adBlockEnabled = { latestAdBlock },
                        shouldAutoPlay = { autoPlayFlags[win.id] == true },
                        onProgress = { progress -> pageProgress[win.id] = progress },
                        onTitle = { title -> if (title.isNotBlank()) pageTitles[win.id] = title },
                        onShowCustomView = { view, cb ->
                            customFullscreenView = view
                            customFullscreenCallback = cb
                        },
                        onHideCustomView = {
                            customFullscreenView = null
                            runCatching { customFullscreenCallback?.onCustomViewHidden() }
                            customFullscreenCallback = null
                        },
                        onRenderCrash = {
                            crashedIds[win.id] = true
                            webViews.remove(win.id)?.let { dead ->
                                runCatching {
                                    (dead.parent as? ViewGroup)?.removeView(dead)
                                    dead.destroy()
                                }
                            }
                        },
                        onMediaPlaybackStarted = { latestOnMediaStarted() }
                    )?.also { created ->
                        crashedIds[win.id] = false
                        webViews[win.id] = created
                    }
                }

                LaunchedEffect(win.id, win.loadSeq, win.url, webView) {
                    if (webView != null && loadedSeq[win.id] != win.loadSeq) {
                        loadedSeq[win.id] = win.loadSeq
                        pageTitles[win.id] = win.title
                        runCatching { webView.loadUrl(win.url) }
                    }
                }

                val isTop = win.id == visibleWindows.lastOrNull()?.id
                val progress = pageProgress[win.id] ?: 100
                val displayTitle = pageTitles[win.id]?.takeIf { it.isNotBlank() } ?: win.title
                val hasCrashed = crashedIds[win.id] == true || webView == null

                FloatingDesktopWindow(
                    window = win,
                    displayTitle = displayTitle,
                    progress = progress,
                    isTop = isTop,
                    hasError = hasCrashed,
                    forcedRect = tiledRectMap[win.id],
                    containerWidthDp = containerWidthDp,
                    containerHeightDp = containerHeightDp,
                    webView = webView,
                    onReloadCrashed = {
                        crashedIds[win.id] = false
                        loadedSeq[win.id] = -1
                        recreateNonce[win.id] = (recreateNonce[win.id] ?: 0) + 1
                    },
                    onFocus = { onBringToFront(win.id) },
                    onMove = { nx, ny -> onMoveWindow(win.id, nx, ny) },
                    onResize = { nw, nh -> onResizeWindow(win.id, nw, nh) },
                    onMinimize = { onToggleMinimize(win.id) },
                    onMaximize = { onToggleMaximize(win.id) },
                    onClose = { onCloseWindow(win.id) },
                    onBookmark = {
                        val currentUrl = runCatching { webView?.url }.getOrNull() ?: win.url
                        onSaveBookmark(displayTitle, currentUrl, if (win.kind == InAppWindowKind.YOUTUBE) "youtube" else "web")
                    },
                    onAddQueue = {
                        val currentUrl = runCatching { webView?.url }.getOrNull() ?: win.url
                        onAddToQueue(displayTitle, currentUrl)
                    },
                    onOpenExternal = {
                        val currentUrl = runCatching { webView?.url }.getOrNull() ?: win.url
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))) }
                    }
                )
            }
        }

        // Interactive draggable splitters for strictly non-overlapping live resizing (2, 3, 4 panes)
        if (effectiveTiled && tiledOrdered.size >= 2) {
            val showHorizontalDivider = tiledOrdered.size >= 3 || (tiledOrdered.size == 2 && containerWidthDp < 640f)
            val showVerticalDivider = tiledOrdered.size >= 3 || (tiledOrdered.size == 2 && containerWidthDp >= 640f)

            if (showHorizontalDivider) {
                val topH = ((areaH - gapDp) * liveSplitY).coerceAtLeast(100f)
                val dividerCenterY = topInsetDp + topH + gapDp / 2f
                val handleH = 48f
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                with(density) { sideInsetDp.dp.toPx() }.roundToInt(),
                                with(density) { (dividerCenterY - handleH / 2f).dp.toPx() }.roundToInt()
                            )
                        }
                        .width(areaW.dp)
                        .height(handleH.dp)
                        .pointerInput(areaH, gapDp) {
                            detectDragGestures(
                                onDragEnd = { onSplitChange(liveSplitX, liveSplitY) },
                                onDragCancel = { onSplitChange(liveSplitX, liveSplitY) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaRatio = (dragAmount.y / density.density) / (areaH - gapDp).coerceAtLeast(100f)
                                    liveSplitY = (liveSplitY + deltaRatio).coerceIn(WindowLayoutSolver.MIN_SPLIT, WindowLayoutSolver.MAX_SPLIT)
                                }
                            )
                        }
                        .testTag("tile_splitter_horizontal"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CyanPresence.copy(alpha = 0.85f))
                    )
                }
            }

            if (showVerticalDivider) {
                val leftW = ((areaW - gapDp) * liveSplitX).coerceAtLeast(100f)
                val dividerCenterX = sideInsetDp + leftW + gapDp / 2f
                val handleW = 48f
                val startY = if (tiledOrdered.size == 3) {
                    val topH = ((areaH - gapDp) * liveSplitY).coerceAtLeast(100f)
                    topInsetDp + topH + gapDp
                } else {
                    topInsetDp
                }
                val divH = if (tiledOrdered.size == 3) {
                    val topH = ((areaH - gapDp) * liveSplitY).coerceAtLeast(100f)
                    (areaH - gapDp - topH).coerceAtLeast(100f)
                } else {
                    areaH
                }
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                with(density) { (dividerCenterX - handleW / 2f).dp.toPx() }.roundToInt(),
                                with(density) { startY.dp.toPx() }.roundToInt()
                            )
                        }
                        .width(handleW.dp)
                        .height(divH.dp)
                        .pointerInput(areaW, gapDp) {
                            detectDragGestures(
                                onDragEnd = { onSplitChange(liveSplitX, liveSplitY) },
                                onDragCancel = { onSplitChange(liveSplitX, liveSplitY) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaRatio = (dragAmount.x / density.density) / (areaW - gapDp).coerceAtLeast(100f)
                                    liveSplitX = (liveSplitX + deltaRatio).coerceIn(WindowLayoutSolver.MIN_SPLIT, WindowLayoutSolver.MAX_SPLIT)
                                }
                            )
                        }
                        .testTag("tile_splitter_vertical"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(56.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CyanPresence.copy(alpha = 0.85f))
                    )
                }
            }
        }

        if (minimizedWindows.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 58.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                items(minimizedWindows, key = { it.id }) { win ->
                    Surface(
                        onClick = { onToggleMinimize(win.id) },
                        shape = RoundedCornerShape(50),
                        color = ObsidianSurface.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("window_dock_pill_${win.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = when (win.kind) {
                                    InAppWindowKind.YOUTUBE -> Icons.Outlined.PlayCircle
                                    InAppWindowKind.APP -> Icons.Outlined.Apps
                                    InAppWindowKind.WEB -> Icons.Outlined.Public
                                },
                                contentDescription = null,
                                tint = CyanPresence,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = (pageTitles[win.id] ?: win.title).take(18),
                                style = MaterialTheme.typography.labelLarge,
                                color = TitaniumPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        customFullscreenView?.let { fsView ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            clipChildren = true
                            clipToPadding = true
                            (fsView.parent as? ViewGroup)?.removeView(fsView)
                            addView(
                                fsView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = {
                        customFullscreenView = null
                        runCatching { customFullscreenCallback?.onCustomViewHidden() }
                        customFullscreenCallback = null
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(50))
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Salir pantalla completa", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun FloatingDesktopWindow(
    window: FloatingWindowState,
    displayTitle: String,
    progress: Int,
    isTop: Boolean,
    hasError: Boolean,
    forcedRect: WindowGridRect? = null,
    containerWidthDp: Float,
    containerHeightDp: Float,
    webView: WebView?,
    onReloadCrashed: () -> Unit,
    onFocus: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    onMinimize: () -> Unit,
    onMaximize: () -> Unit,
    onClose: () -> Unit,
    onBookmark: () -> Unit,
    onAddQueue: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val density = LocalDensity.current
    val isTiledPane = forcedRect != null
    val minW = if (isTiledPane) 100f else 180f
    val minH = if (isTiledPane) 100f else 160f
    val maxW = (containerWidthDp - 12f).coerceAtLeast(minW)
    val maxH = (containerHeightDp - 78f).coerceAtLeast(minH)

    val autoW = when (window.kind) {
        InAppWindowKind.YOUTUBE -> (containerWidthDp - 12f).coerceIn(minW, maxW)
        InAppWindowKind.APP -> (containerWidthDp - 16f).coerceIn(minW, maxW)
        InAppWindowKind.WEB -> (containerWidthDp - 18f).coerceIn(minW, maxW)
    }
    val autoH = when (window.kind) {
        InAppWindowKind.YOUTUBE -> (containerHeightDp * 0.66f).coerceIn(380f.coerceAtMost(maxH), maxH)
        InAppWindowKind.APP -> (containerHeightDp * 0.70f).coerceIn(400f.coerceAtMost(maxH), maxH)
        InAppWindowKind.WEB -> (containerHeightDp * 0.68f).coerceIn(380f.coerceAtMost(maxH), maxH)
    }
    val resolvedInitialW = if (window.widthDp > 0f) window.widthDp else autoW
    val resolvedInitialH = if (window.heightDp > 0f) window.heightDp else autoH
    val resolvedInitialX = if (window.widthDp > 0f) window.xDp else ((containerWidthDp - resolvedInitialW) / 2f).coerceAtLeast(6f)
    val resolvedInitialY = if (window.heightDp > 0f) window.yDp else 58f

    var liveX by remember(window.id, window.xDp, window.widthDp) { mutableFloatStateOf(resolvedInitialX) }
    var liveY by remember(window.id, window.yDp, window.heightDp) { mutableFloatStateOf(resolvedInitialY) }
    var liveW by remember(window.id, window.widthDp) { mutableFloatStateOf(resolvedInitialW) }
    var liveH by remember(window.id, window.heightDp) { mutableFloatStateOf(resolvedInitialH) }
    var showAddressBar by remember(window.id) { mutableStateOf(false) }
    var addressDraft by remember(window.id, window.url) { mutableStateOf(window.url) }
    var resizeTrigger by remember(window.id) { mutableIntStateOf(0) }
    var isResizing by remember(window.id) { mutableStateOf(false) }

    val effW = when {
        window.isMaximized -> (containerWidthDp - 12f).coerceAtLeast(minW)
        forcedRect != null -> forcedRect.widthDp
        else -> liveW.coerceIn(minW, maxW)
    }
    val effH = when {
        window.isMaximized -> (containerHeightDp - 120f).coerceAtLeast(minH)
        forcedRect != null -> forcedRect.heightDp
        else -> liveH.coerceIn(minH, maxH)
    }
    val effX = when {
        window.isMaximized -> 6f
        forcedRect != null -> forcedRect.xDp
        else -> liveX.coerceIn(6f, (containerWidthDp - effW - 6f).coerceAtLeast(6f))
    }
    val effY = when {
        window.isMaximized -> 58f
        forcedRect != null -> forcedRect.yDp
        else -> liveY.coerceIn(56f, (containerHeightDp - effH - 68f).coerceAtLeast(56f))
    }
    val isNarrowPane = effW < 250f

    val xPx = with(density) { effX.dp.toPx() }
    val yPx = with(density) { effY.dp.toPx() }
    val cornerDp = if (window.isMaximized) 16.dp else if (isTiledPane) 14.dp else 18.dp
    val cornerPx = with(density) { cornerDp.toPx() }
    val windowShape = RoundedCornerShape(cornerDp)
    val borderColor = if (isTop) CyanPresence.copy(alpha = 0.92f) else ObsidianOutline
    val borderWidth = if (isTop) 1.8.dp else 1.2.dp

    LaunchedEffect(effW.roundToInt(), effH.roundToInt(), resizeTrigger, webView) {
        val wv = webView ?: return@LaunchedEffect
        delay(80L)
        runCatching {
            wv.settings.textZoom = if (effW < 305f) 88 else 96
            wv.requestLayout()
            wv.evaluateJavascript(responsiveFitJs, null)
        }
    }

    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f),
        exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.92f)
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                .width(effW.dp)
                .height(effH.dp)
                .shadow(if (isTop) 22.dp else 10.dp, windowShape)
                .clip(windowShape)
                .background(ObsidianSurface)
                .clickable(interactionSource = null, indication = null) { onFocus() }
                .testTag("floating_window_${window.id}")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(windowShape)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(if (isTop) ObsidianElevated.copy(alpha = 0.96f) else ObsidianSurface.copy(alpha = 0.94f))
                        .pointerInput(window.id, window.isMaximized, isTiledPane, containerWidthDp, containerHeightDp) {
                            if (window.isMaximized || isTiledPane) return@pointerInput
                            detectDragGestures(
                                onDragStart = { onFocus() },
                                onDragEnd = { onMove(liveX, liveY) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dxDp = dragAmount.x / density.density
                                    val dyDp = dragAmount.y / density.density
                                    liveX = (liveX + dxDp).coerceIn(6f, (containerWidthDp - effW - 6f).coerceAtLeast(6f))
                                    liveY = (liveY + dyDp).coerceIn(56f, (containerHeightDp - effH - 68f).coerceAtLeast(56f))
                                }
                            )
                        }
                        .padding(start = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val brandColor = remember(window.id, window.appKey, window.url, window.kind) {
                        windowBrandDotColor(window)
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(brandColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = TitaniumPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                addressDraft = runCatching { webView?.url }.getOrNull() ?: window.url
                                showAddressBar = !showAddressBar
                            }
                    )
                    if (window.kind == InAppWindowKind.YOUTUBE && !isNarrowPane) {
                        IconButton(
                            onClick = {
                                onFocus()
                                val currentUrl = runCatching { webView?.url }.getOrNull() ?: window.url
                                val vid = extractYouTubeVideoId(currentUrl) ?: extractYouTubeVideoId(window.url)
                                if (vid != null) {
                                    val target = if (currentUrl.contains("/embed/", ignoreCase = true)) {
                                        "https://m.youtube.com/watch?v=$vid"
                                    } else {
                                        "https://www.youtube.com/embed/$vid?autoplay=1&playsinline=1&rel=0&modestbranding=1"
                                    }
                                    runCatching { webView?.loadUrl(target) }
                                }
                            },
                            modifier = Modifier.testTag("window_youtube_embed_toggle_${window.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SmartDisplay,
                                contentDescription = "Cambiar modo Embed o Web de YouTube",
                                tint = brandColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (!isNarrowPane) {
                        IconButton(onClick = { onFocus(); if (webView?.canGoBack() == true) webView.goBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás", tint = TitaniumSecondary, modifier = Modifier.size(18.dp))
                        }
                        if (!isTiledPane) {
                            IconButton(
                                onClick = {
                                    onFocus()
                                    if (window.isMaximized) {
                                        onMaximize()
                                    } else {
                                        val nextPreset = when {
                                            effH < maxH * 0.48f -> (maxW * 0.94f) to (maxH * 0.56f)
                                            effH < maxH * 0.72f -> maxW to (maxH * 0.80f)
                                            else -> (maxW * 0.78f).coerceAtLeast(minW) to (maxH * 0.34f).coerceAtLeast(minH)
                                        }
                                        liveW = nextPreset.first.coerceIn(minW, maxW)
                                        liveH = nextPreset.second.coerceIn(minH, maxH)
                                        onResize(liveW, liveH)
                                        resizeTrigger++
                                    }
                                },
                                modifier = Modifier.testTag("window_cycle_size_${window.id}")
                            ) {
                                Icon(Icons.Outlined.AspectRatio, contentDescription = "Cambiar tamaño", tint = CyanPresence, modifier = Modifier.size(17.dp))
                            }
                        }
                        IconButton(onClick = onMinimize) {
                            Icon(Icons.Outlined.Remove, contentDescription = "Minimizar", tint = TitaniumSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(onClick = {
                        onMaximize()
                        resizeTrigger++
                    }) {
                        Icon(
                            imageVector = if (window.isMaximized) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                            contentDescription = "Maximizar o restaurar",
                            tint = TitaniumSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cerrar ventana", tint = TitaniumPrimary, modifier = Modifier.size(18.dp))
                    }
                }

                if (showAddressBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianElevated)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Language, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        BasicTextField(
                            value = addressDraft,
                            onValueChange = { addressDraft = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = TitaniumPrimary),
                            cursorBrush = SolidColor(CyanPresence),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = {
                                val (resolved, _) = InAppUrlResolver.resolve(addressDraft, window.kind)
                                runCatching { webView?.loadUrl(resolved) }
                                showAddressBar = false
                            }),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { runCatching { webView?.reload() } }) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Recargar", tint = TitaniumSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onBookmark) {
                            Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Guardar marcador", tint = CyanPresence, modifier = Modifier.size(18.dp))
                        }
                        if (window.kind == InAppWindowKind.YOUTUBE) {
                            IconButton(onClick = onAddQueue) {
                                Icon(Icons.Outlined.QueueMusic, contentDescription = "Añadir a cola", tint = CyanPresence, modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(Icons.Outlined.OpenInNew, contentDescription = "Abrir fuera", tint = TitaniumSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (progress in 1..99 && !hasError) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        color = CyanPresence,
                        trackColor = ObsidianOutline,
                        modifier = Modifier.fillMaxWidth().height(2.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(bottomStart = cornerDp - 2.dp, bottomEnd = cornerDp - 2.dp))
                        .clipToBounds()
                ) {
                    if (hasError || webView == null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF080C13))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "El motor visual se reinició para proteger la app.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TitaniumPrimary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                onClick = onReloadCrashed,
                                shape = RoundedCornerShape(10.dp),
                                color = CyanDeepContainer,
                                border = BorderStroke(1.dp, CyanPresence)
                            ) {
                                Text(
                                    text = "Recargar ventana",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TitaniumPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    } else {
                        AndroidView(
                            factory = { ctx ->
                                ClippedWebHost(ctx, cornerPx).apply {
                                    (webView.parent as? ViewGroup)?.removeView(webView)
                                    addView(
                                        webView,
                                        FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                    )
                                }
                            },
                            update = { host ->
                                host.visibility = View.VISIBLE
                                runCatching {
                                    webView.onResume()
                                    webView.resumeTimers()
                                }
                                if (webView.parent !== host) {
                                    (webView.parent as? ViewGroup)?.removeView(webView)
                                    host.removeAllViews()
                                    host.addView(
                                        webView,
                                        FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                    )
                                }
                                host.invalidateOutline()
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                        )
                    }
                }

                if (!window.isMaximized && !isTiledPane) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .background(ObsidianElevated.copy(alpha = 0.96f))
                            .pointerInput(window.id, containerWidthDp, containerHeightDp) {
                                detectDragGestures(
                                    onDragStart = {
                                        onFocus()
                                        isResizing = true
                                    },
                                    onDragEnd = {
                                        isResizing = false
                                        onResize(liveW, liveH)
                                        resizeTrigger++
                                    },
                                    onDragCancel = {
                                        isResizing = false
                                        onResize(liveW, liveH)
                                        resizeTrigger++
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val dh = dragAmount.y / density.density
                                        liveH = (liveH + dh).coerceIn(minH, maxH)
                                    }
                                )
                            }
                            .testTag("window_resize_bar_${window.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(56.dp)
                                .height(4.dp)
                                .background(
                                    if (isResizing) CyanPresence else TitaniumSecondary.copy(alpha = 0.5f),
                                    RoundedCornerShape(2.dp)
                                )
                        )
                    }
                }
            }

            if (isResizing) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xD9050B14),
                    border = BorderStroke(1.dp, CyanPresence),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(
                        text = "${effW.roundToInt()} x ${effH.roundToInt()}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = CyanPresence,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(if (isResizing) 2.2.dp else borderWidth, if (isResizing) CyanPresence else borderColor, windowShape)
            )

            if (!window.isMaximized && !isTiledPane) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(48.dp)
                        .pointerInput(window.id, containerWidthDp, containerHeightDp) {
                            detectDragGestures(
                                onDragStart = {
                                    onFocus()
                                    isResizing = true
                                },
                                onDragEnd = {
                                    isResizing = false
                                    onResize(liveW, liveH)
                                    resizeTrigger++
                                },
                                onDragCancel = {
                                    isResizing = false
                                    onResize(liveW, liveH)
                                    resizeTrigger++
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dw = dragAmount.x / density.density
                                    val dh = dragAmount.y / density.density
                                    liveW = (liveW + dw).coerceIn(minW, maxW)
                                    liveH = (liveH + dh).coerceIn(minH, maxH)
                                }
                            )
                        }
                        .testTag("window_resize_se_${window.id}"),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp, bottom = 6.dp)
                            .size(16.dp)
                            .border(2.2.dp, if (isResizing) Color.White else CyanPresence, RoundedCornerShape(bottomEnd = 6.dp))
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .size(48.dp)
                        .pointerInput(window.id, containerWidthDp, containerHeightDp) {
                            detectDragGestures(
                                onDragStart = {
                                    onFocus()
                                    isResizing = true
                                },
                                onDragEnd = {
                                    isResizing = false
                                    onMove(liveX, liveY)
                                    onResize(liveW, liveH)
                                    resizeTrigger++
                                },
                                onDragCancel = {
                                    isResizing = false
                                    onMove(liveX, liveY)
                                    onResize(liveW, liveH)
                                    resizeTrigger++
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / density.density
                                    val dh = dragAmount.y / density.density
                                    val nextW = (liveW - dx).coerceIn(minW, maxW)
                                    val actualDelta = liveW - nextW
                                    liveX = (liveX + actualDelta).coerceIn(6f, (containerWidthDp - nextW - 6f).coerceAtLeast(6f))
                                    liveW = nextW
                                    liveH = (liveH + dh).coerceIn(minH, maxH)
                                }
                            )
                        }
                        .testTag("window_resize_sw_${window.id}"),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp, bottom = 6.dp)
                            .size(16.dp)
                            .border(2.2.dp, if (isResizing) Color.White else CyanPresence.copy(alpha = 0.72f), RoundedCornerShape(bottomStart = 6.dp))
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
    context: android.content.Context,
    adBlockEnabled: () -> Boolean,
    shouldAutoPlay: () -> Boolean,
    onProgress: (Int) -> Unit,
    onTitle: (String) -> Unit,
    onShowCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onHideCustomView: () -> Unit,
    onRenderCrash: () -> Unit,
    onMediaPlaybackStarted: () -> Unit
): WebView? {
    return runCatching {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.rgb(4, 6, 10))
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            overScrollMode = View.OVER_SCROLL_NEVER
            isHorizontalScrollBarEnabled = false
            runCatching {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(this, true)
            }
            addJavascriptInterface(CapitainAudioBridge(onMediaPlaybackStarted), "CapitainAudioBridge")
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                loadWithOverviewMode = true
                useWideViewPort = true
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                textZoom = 94
            }
            runCatching {
                onResume()
                resumeTimers()
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    onProgress(newProgress)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) onTitle(title)
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    val req = request ?: return
                    val safeGrants = req.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }.toTypedArray()
                    if (safeGrants.isNotEmpty()) {
                        runCatching { req.grant(safeGrants) }
                    } else {
                        runCatching { req.deny() }
                    }
                }

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view != null && callback != null) onShowCustomView(view, callback)
                }

                override fun onHideCustomView() {
                    onHideCustomView()
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    onRenderCrash()
                    return true
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    if (adBlockEnabled()) {
                        val host = request?.url?.host?.lowercase().orEmpty()
                        if (blockedAdHosts.any { host == it || host.endsWith(".$it") }) {
                            return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return true
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (scheme == "https" || scheme == "about") {
                        return false
                    }
                    return true
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    runCatching {
                        view?.evaluateJavascript(responsiveFitJs, null)
                        view?.evaluateJavascript(mediaWatchJs, null)
                        if (shouldAutoPlay() && url != null) {
                            buildAutoPlayJs(url)?.let { js -> view?.evaluateJavascript(js, null) }
                        }
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val safeView = view ?: return
                    val safeUrl = url ?: return
                    runCatching {
                        safeView.evaluateJavascript(responsiveFitJs, null)
                        safeView.evaluateJavascript(mediaWatchJs, null)
                    }
                    if (shouldAutoPlay()) {
                        buildAutoPlayJs(safeUrl)?.let { js ->
                            runCatching { safeView.evaluateJavascript(js, null) }
                        }
                    }
                }
            }
        }
    }.getOrNull()
}
