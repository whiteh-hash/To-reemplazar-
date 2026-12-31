package com.example.godseye

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private val OBSIDIAN_BG = Color(0xFF05080F)
private val CYAN_ACCENT = Color(0xFF38BDF8)
private val AMBER_WARN = Color(0xFFF59E0B)

/**
 * Direct host for the real, official God's Eye View web project (https://app.godseyeview.ai/,
 * source: https://github.com/bilawalsidhu/gods-eye-view).
 *
 * No custom map canvas, no imitation layers, no Settings detour: C.A.P.I.T.A.I.N. owns access
 * and opens the authentic project directly in a 16:9 widescreen viewport only during reports.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GodsEyeStage16x9(
    state: GodsEyeState,
    onToggleExpanded: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.isExpanded) {
        BackHandler { onToggleExpanded() }
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val targetUrl = remember(state.region.code, state.styleUrlName) { state.officialUrl }

    LaunchedEffect(targetUrl, reloadNonce) {
        val wv = webViewRef ?: return@LaunchedEffect
        loadError = null
        wv.loadUrl(targetUrl)
    }

    val containerModifier = if (state.isExpanded) {
        modifier
            .fillMaxSize()
            .background(Color(0xF504070B))
            .padding(6.dp)
    } else {
        modifier.fillMaxWidth()
    }

    Column(
        modifier = containerModifier
            .clip(RoundedCornerShape(if (state.isExpanded) 18.dp else 16.dp))
            .background(OBSIDIAN_BG)
            .border(
                1.dp,
                CYAN_ACCENT.copy(alpha = 0.42f),
                RoundedCornerShape(if (state.isExpanded) 18.dp else 16.dp)
            )
            .padding(6.dp)
            .testTag("godseye_stage_root")
    ) {
        // Minimal protocol bar — real controls live inside the official God's Eye View app itself.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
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
                        .background(
                            when {
                                loadError != null -> AMBER_WARN
                                loadProgress in 1..99 -> AMBER_WARN
                                else -> CYAN_ACCENT
                            }
                        )
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = "GOD'S EYE · PROTOCOLO 16:9",
                        color = CYAN_ACCENT,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.region.name} · app.godseyeview.ai",
                        color = Color(0xFF94A3B8),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        loadError = null
                        reloadNonce++
                        onRefresh()
                    },
                    modifier = Modifier.testTag("godseye_refresh")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Recargar God's Eye View",
                        tint = CYAN_ACCENT,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onToggleExpanded,
                    modifier = Modifier.testTag("godseye_expand")
                ) {
                    Icon(
                        imageVector = if (state.isExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = if (state.isExpanded) "Reducir a 16:9" else "Expandir God's Eye",
                        tint = CYAN_ACCENT,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (loadProgress in 1..99 && loadError == null) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                color = CYAN_ACCENT,
                trackColor = Color.White.copy(alpha = 0.08f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .padding(horizontal = 4.dp)
            )
        } else {
            Spacer(Modifier.height(4.dp))
        }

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
                .background(OBSIDIAN_BG)
                .border(1.dp, CYAN_ACCENT.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        setBackgroundColor(AndroidColor.parseColor("#05080F"))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = false
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                // Keep navigation inside the official God's Eye View viewport.
                                return false
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loadError = error?.description?.toString()
                                        ?: "No se pudo conectar con app.godseyeview.ai"
                                }
                            }
                        }

                        loadUrl(targetUrl)
                        webViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (loadError != null) {
                Surface(
                    color = Color(0xF0070C14),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = "Error de carga",
                            tint = AMBER_WARN,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "No se pudo abrir app.godseyeview.ai",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = loadError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                loadError = null
                                reloadNonce++
                            },
                            modifier = Modifier.testTag("godseye_retry_button")
                        ) {
                            Text("Reintentar conexión")
                        }
                    }
                }
            }
        }
    }
}
