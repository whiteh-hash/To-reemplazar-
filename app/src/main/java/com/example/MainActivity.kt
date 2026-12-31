package com.example

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.assist.CapitainVoiceInteractionService
import com.example.godseye.GodsEyeStage16x9
import com.example.system.CapitainTileService
import com.example.tools.PendingConfirmation
import com.example.ui.AppDestination
import com.example.ui.CapitainViewModel
import com.example.ui.presence.EdgeAuraFrame
import com.example.ui.screens.AgendaToolsScreen
import com.example.ui.screens.AuditScreen
import com.example.ui.screens.CommandScreen
import com.example.ui.screens.MemoryHubScreen
import com.example.ui.screens.OnboardingTokenScreen
import com.example.ui.screens.PrivilegesConsentScreen
import com.example.ui.screens.SystemHubScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.state.PresenceMode
import com.example.ui.theater.CinematicExecutionWindow
import com.example.ui.windows.InAppWindowOverlay
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.CapitainTheme
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDeepContainer
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.EmeraldNominal
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TitaniumPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val viewModel: CapitainViewModel by viewModels()
    private val pendingVoiceLaunch = mutableStateOf(false)
    private val pendingAssistPrompt = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureIncomingIntent(intent)
        setContent {
            val rootUiState by viewModel.uiState.collectAsStateWithLifecycle()
            CapitainTheme(
                accentTheme = rootUiState.settings.accentTheme,
                highContrast = rootUiState.settings.highContrast,
                fontScaleBoost = rootUiState.settings.fontScaleBoost
            ) {
                CapitainRoot(
                    viewModel = viewModel,
                    pendingVoiceLaunch = pendingVoiceLaunch.value,
                    onConsumeVoiceLaunch = { pendingVoiceLaunch.value = false },
                    pendingAssistPrompt = pendingAssistPrompt.value,
                    onConsumeAssistPrompt = { pendingAssistPrompt.value = null },
                    onRequestBiometric = { title, subtitle, onSuccess, onCancel ->
                        launchBiometricPrompt(title, subtitle, onSuccess, onCancel)
                    },
                    onSetSecureFlag = { secure ->
                        if (secure) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent)
    }

    private fun captureIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        val prompt = incoming.getStringExtra(CapitainVoiceInteractionService.EXTRA_ASSIST_PROMPT)
        if (!prompt.isNullOrBlank()) {
            pendingAssistPrompt.value = prompt
            return
        }
        if (incoming.getBooleanExtra(CapitainTileService.EXTRA_START_VOICE, false)) {
            pendingVoiceLaunch.value = true
        }
    }

    private fun launchBiometricPrompt(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onCancel: () -> Unit
    ) {
        val manager = BiometricManager.from(this)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            onSuccess()
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onCancel()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }
}

@Composable
private fun CapitainRoot(
    viewModel: CapitainViewModel,
    pendingVoiceLaunch: Boolean,
    onConsumeVoiceLaunch: () -> Unit,
    pendingAssistPrompt: String?,
    onConsumeAssistPrompt: () -> Unit,
    onRequestBiometric: (String, String, () -> Unit, () -> Unit) -> Unit,
    onSetSecureFlag: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val shizukuSnapshot by viewModel.shizukuSnapshot.collectAsStateWithLifecycle()
    val amplitude by viewModel.amplitude.collectAsStateWithLifecycle()
    val activeSpokenSegment by viewModel.activeSpokenSegment.collectAsStateWithLifecycle()
    val activeEmotionTag by viewModel.activeEmotionTag.collectAsStateWithLifecycle()
    val isMediaSilenced by viewModel.isMediaSilenced.collectAsStateWithLifecycle()
    val activeVoiceBackend by viewModel.activeVoiceBackend.collectAsStateWithLifecycle()
    val kokoroStatus by viewModel.kokoroStatus.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val sensors by viewModel.sensors.collectAsStateWithLifecycle()
    val latestUndo by viewModel.latestUndo.collectAsStateWithLifecycle()
    val conversation by viewModel.conversation.collectAsStateWithLifecycle()
    val rawEpisodes by viewModel.rawEpisodes.collectAsStateWithLifecycle()
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val mediaQueue by viewModel.mediaQueue.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val consents by viewModel.consents.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var pendingContactQuery by remember { mutableStateOf("") }
    var dismissedUndoId by remember { mutableStateOf<String?>(null) }
    val sensitiveVisible = uiState.destination == AppDestination.COMMAND && uiState.activeReport?.isSensitive == true

    DisposableEffect(sensitiveVisible) {
        onSetSecureFlag(sensitiveVisible)
        onDispose { onSetSecureFlag(false) }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = !drawerState.isOpen && uiState.floatingWindows.any { !it.isMinimized && it.isMaximized }) {
        uiState.floatingWindows.firstOrNull { !it.isMinimized && it.isMaximized }?.let {
            viewModel.toggleMaximizeWindow(it.id)
        }
    }
    BackHandler(enabled = !drawerState.isOpen && uiState.floatingWindows.none { !it.isMinimized && it.isMaximized } && uiState.destination != AppDestination.COMMAND) {
        viewModel.navigate(AppDestination.COMMAND)
    }

    LaunchedEffect(uiState.statusMessage) {
        if (uiState.statusMessage.isNotBlank()) {
            delay(2600L)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(latestUndo?.id) {
        val undoId = latestUndo?.id ?: return@LaunchedEffect
        dismissedUndoId = null
        delay(4000L)
        if (dismissedUndoId == null && latestUndo?.id == undoId) {
            dismissedUndoId = undoId
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val micGranted = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        viewModel.toggleVoiceSession(micGranted)
    }

    val visionPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.analyzeVisionImageUri(uri)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.playLocalAudioUri(uri)
        }
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.refreshCalendar()
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.searchContacts(pendingContactQuery)
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshWeather()
    }

    fun requestVoiceToggle() {
        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            viewModel.toggleVoiceSession(true)
        } else {
            val perms = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray()
            permissionLauncher.launch(perms)
        }
    }

    DisposableEffect(viewModel) {
        viewModel.onExternalVoiceTrigger = { requestVoiceToggle() }
        onDispose { viewModel.onExternalVoiceTrigger = null }
    }

    val roleAssistantLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshDiagnostics()
    }

    fun requestDefaultAssistantRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && !roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                runCatching {
                    roleAssistantLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                }.onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                }
                return
            }
        }
        runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
    }

    LaunchedEffect(pendingVoiceLaunch, uiState.onboarded) {
        if (pendingVoiceLaunch && uiState.onboarded) {
            onConsumeVoiceLaunch()
            requestVoiceToggle()
        }
    }

    LaunchedEffect(pendingAssistPrompt, uiState.onboarded) {
        val prompt = pendingAssistPrompt
        if (!prompt.isNullOrBlank() && uiState.onboarded) {
            onConsumeAssistPrompt()
            viewModel.handleAssistIntentPrompt(prompt)
        }
    }

    EdgeAuraFrame(
        auraState = uiState.aura,
        reducedMotion = uiState.reducedMotion,
        lowBatteryDisabled = uiState.lowBatteryDisabled
    ) {
        if (!uiState.onboarded) {
            OnboardingTokenScreen(
                validating = uiState.validatingToken,
                errorText = uiState.tokenError,
                reducedMotion = uiState.reducedMotion,
                onSubmitToken = { viewModel.validateAndSaveToken(it) },
                onSkipLimited = { viewModel.skipOnboardingWithoutToken() }
            )
            return@EdgeAuraFrame
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = ObsidianSurface,
                    drawerContentColor = TitaniumPrimary,
                    modifier = Modifier.width(292.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 20.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = TitaniumPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (uiState.hasToken) uiState.activeModel else "SIN TOKEN OPENROUTER",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (uiState.hasToken) CyanPresence else AmberAttention
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = shizukuSnapshot.transportLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (shizukuSnapshot.isConnected) EmeraldNominal else MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = ObsidianOutline)
                        Spacer(modifier = Modifier.height(12.dp))

                        AppDestination.entries.forEach { dest ->
                            val selected = uiState.destination == dest
                            NavigationDrawerItem(
                                selected = selected,
                                onClick = {
                                    viewModel.navigate(dest)
                                    scope.launch { drawerState.close() }
                                },
                                icon = {
                                    Icon(
                                        imageVector = destinationIcon(dest, selected),
                                        contentDescription = destinationLabel(dest)
                                    )
                                },
                                label = {
                                    Text(
                                        text = destinationLabel(dest),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                },
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = CyanDeepContainer,
                                    selectedIconColor = CyanPresence,
                                    selectedTextColor = TitaniumPrimary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier
                                    .padding(vertical = 2.dp)
                                    .testTag("drawer_${dest.name.lowercase()}")
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))
                        HorizontalDivider(color = ObsidianOutline)
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(
                            onClick = {
                                scope.launch { drawerState.close() }
                                viewModel.openTokenModal(true)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("drawer_token_button")
                        ) {
                            Icon(Icons.Outlined.Key, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_token_manage), color = TitaniumPrimary)
                        }
                    }
                }
            }
        ) {
            Scaffold(
                containerColor = ObsidianVoid,
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (uiState.destination != AppDestination.COMMAND) {
                        SecondarySectionTopBar(
                            title = destinationLabel(uiState.destination),
                            onOpenMenu = { scope.launch { drawerState.open() } },
                            onOpenSettings = { viewModel.openTokenModal(true) }
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (uiState.destination) {
                            AppDestination.COMMAND -> CommandScreen(
                                uiState = uiState,
                                shizukuSnapshot = shizukuSnapshot,
                                amplitude = amplitude,
                                activeSpokenSegment = activeSpokenSegment,
                                conversation = conversation,
                                onOpenMenu = { scope.launch { drawerState.open() } },
                                onSubmitPrompt = { viewModel.submitPrompt(it) },
                                onToggleVoice = { requestVoiceToggle() },
                                onOpenTokenModal = { viewModel.openTokenModal(true) },
                                onKillSwitch = { viewModel.killSwitchAll() },
                                onOpenSystemBriefing = { viewModel.openSystemBriefingReport() },
                                onOpenUrlInWindow = { url, title ->
                                    val kind = if (url.contains("youtube", ignoreCase = true) || url.contains("youtu.be", ignoreCase = true)) {
                                        "youtube"
                                    } else {
                                        "web"
                                    }
                                    viewModel.openInAppWindow(url, title, kind)
                                },
                                onSelectReportIndex = { viewModel.selectReportPanel(it) },
                                onRepeatReport = { viewModel.repeatReportPanel() },
                                onToggleReportPlainText = { viewModel.toggleReportPlainText() },
                                onChangeReportMode = { viewModel.changeReportMode(it) },
                                onSaveReport = { viewModel.saveActiveReportToMemory() },
                                onCloseReport = { viewModel.closeReport() },
                                activeEmotionTag = activeEmotionTag,
                                isMediaSilenced = isMediaSilenced,
                                activeVoiceBackend = activeVoiceBackend,
                                onCycleVoiceFont = { viewModel.cycleVoiceFontPreset() },
                                onGodsEyeToggleLayer = { viewModel.toggleGodsEyeLayer(it) },
                                onGodsEyeSelectShader = { viewModel.setGodsEyeShader(it) },
                                onGodsEyeSelectEntity = { viewModel.selectGodsEyeEntity(it) },
                                onGodsEyeToggleExpanded = { viewModel.toggleGodsEyeExpanded() },
                                onGodsEyeToggle3D = { viewModel.toggleGodsEye3D() },
                                onGodsEyeRefresh = { viewModel.refreshGodsEyeCurrent() },
                                onGodsEyeAnalyzeInUbuntu = { viewModel.analyzeGodsEyeEntityInUbuntu(it) }
                            )
                            AppDestination.TERMINAL -> {
                                val shellHistory = remember(uiState.terminalEntries.size, uiState.shellEnv) {
                                    viewModel.getShellHistory()
                                }
                                TerminalScreen(
                                    entries = uiState.terminalEntries,
                                    env = uiState.shellEnv,
                                    workspaceFiles = uiState.workspaceFiles,
                                    workspaceDir = uiState.workspaceDir,
                                    playbooks = uiState.playbooks,
                                    previewFileTitle = uiState.previewFileTitle,
                                    previewFileContent = uiState.previewFileContent,
                                    onRunCommand = { viewModel.runShellCommand(it) },
                                    onClearTerminal = { viewModel.clearTerminal() },
                                    onRefreshWorkspace = { viewModel.refreshShellWorkspace(it) },
                                    onOpenWorkspaceFile = { viewModel.openWorkspaceFilePreview(it) },
                                    onDismissFilePreview = { viewModel.dismissWorkspaceFilePreview() },
                                    onCreateWorkspaceFile = { path, body -> viewModel.createWorkspaceFile(path, body) },
                                    onDeleteWorkspaceFile = { viewModel.deleteWorkspaceFile(it) },
                                    onGenerateUbuntuScript = { viewModel.generateUbuntuSetupScript() },
                                    onOpenTermux = { viewModel.openTermuxCompanion() },
                                    onRunPlaybook = { viewModel.runPlaybook(it) },
                                    onCreatePlaybook = { id, name, desc, cmds -> viewModel.createPlaybook(id, name, desc, cmds) },
                                    commandHistory = shellHistory,
                                    onGetSuggestions = { viewModel.getShellSuggestions(it) },
                                    onMountStorage = { viewModel.mountDeviceStorage(it) },
                                    onUnmountStorage = { viewModel.unmountDeviceStorage() }
                                )
                            }
                            AppDestination.AGENDA -> AgendaToolsScreen(
                                weather = uiState.weather,
                                weatherLoading = uiState.weatherLoading,
                                sensors = sensors,
                                tasks = tasks,
                                routines = routines,
                                notifications = notifications,
                                calendarEvents = uiState.calendarEvents,
                                contacts = uiState.contacts,
                                podcasts = uiState.podcasts,
                                notificationListenerEnabled = viewModel.isNotificationListenerEnabled(),
                                onStartSensors = { viewModel.startUiSensors() },
                                onStopSensors = { viewModel.stopUiSensors() },
                                onRefreshWeather = {
                                    val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    if (hasLoc || uiState.settings.defaultCity.isNotBlank()) {
                                        viewModel.refreshWeather()
                                    } else {
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                Manifest.permission.ACCESS_FINE_LOCATION
                                            )
                                        )
                                    }
                                },
                                onToggleTorch = { viewModel.toggleTorch() },
                                onMediaAction = { viewModel.mediaAction(it) },
                                onPickLocalAudio = { audioPickerLauncher.launch("audio/*") },
                                onPickVisionImage = {
                                    visionPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onAddTask = { title, mins -> viewModel.addTask(title, mins) },
                                onToggleTaskDone = { id, done -> viewModel.toggleTaskDone(id, done) },
                                onDeleteTask = { viewModel.deleteTask(it) },
                                onRunRoutine = { viewModel.runRoutine(it) },
                                onRequestCalendar = {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
                                        viewModel.refreshCalendar()
                                    } else {
                                        calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                                    }
                                },
                                onSearchContacts = { query ->
                                    pendingContactQuery = query
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                                        viewModel.searchContacts(query)
                                    } else {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                },
                                onDialContact = { viewModel.dialContact(it) },
                                onOpenNotificationSettings = { viewModel.openNotificationSettings() },
                                onReplyNotification = { key, msg -> viewModel.replyNotification(key, msg) },
                                onClearNotifications = { viewModel.clearNotifications() },
                                onLoadPodcastFeed = { viewModel.loadPodcastFeed(it) },
                                onPlayPodcast = { viewModel.playPodcastEpisode(it) },
                                focusTimer = uiState.focusTimer,
                                onSelectFocusMode = { viewModel.selectFocusMode(it) },
                                onToggleFocusTimer = { viewModel.toggleFocusTimer() },
                                onResetFocusTimer = { viewModel.resetFocusTimer() },
                                onToggleStopwatch = { viewModel.toggleStopwatch() },
                                onResetStopwatch = { viewModel.resetStopwatch() },
                                onLaunchInApp = { query, title, kind -> viewModel.openInAppWindow(query, title, kind) }
                            )
                            AppDestination.MEMORY -> MemoryHubScreen(
                                facts = facts,
                                notes = notes,
                                bookmarks = bookmarks,
                                mediaQueue = mediaQueue,
                                episodes = rawEpisodes,
                                exportedBackupPayload = uiState.exportedBackupPayload,
                                onAddFact = { k, v -> viewModel.addFact(k, v) },
                                onDeleteFact = { viewModel.deleteFact(it) },
                                onAddNote = { t, c -> viewModel.addNote(t, c) },
                                onDeleteNote = { viewModel.deleteNote(it) },
                                onOpenUrlInWindow = { url, title, kind, autoPlay ->
                                    viewModel.openInAppWindow(url, title, kind, autoPlay)
                                },
                                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                                onRemoveFromQueue = { viewModel.removeFromMediaQueue(it) },
                                onDeleteEpisode = { viewModel.deleteEpisode(it) },
                                onExportEncryptedBackup = { viewModel.exportEncryptedBackup(it) },
                                onDismissBackupExport = { viewModel.dismissBackupExport() },
                                onImportEncryptedBackup = { payload, pass -> viewModel.importEncryptedBackup(payload, pass) }
                            )
                            AppDestination.PRIVILEGES -> PrivilegesConsentScreen(
                                snapshot = shizukuSnapshot,
                                consents = consents,
                                reducedMotion = uiState.reducedMotion,
                                onRefresh = { viewModel.refreshShizuku() },
                                onRequestShizuku = { viewModel.requestShizukuPermission() },
                                onConsentDecision = { cat, accepted -> viewModel.grantOrRevokeConsent(cat, accepted) },
                                onToggleReducedMotion = { viewModel.toggleReducedMotion(it) },
                                onKillSwitch = { viewModel.killSwitchAll() }
                            )
                            AppDestination.AUDIT -> AuditScreen(
                                entries = auditLogs,
                                exportedJson = uiState.exportedAuditJson,
                                onExport = { viewModel.exportAudit() },
                                onDismissExport = { viewModel.dismissExportedAudit() },
                                onClearCache = { viewModel.clearScraperCache() },
                                onWipeMemory = { viewModel.wipeMemory() }
                            )
                            AppDestination.SETTINGS -> SystemHubScreen(
                                settings = uiState.settings,
                                voices = availableVoices,
                                diagnostics = uiState.diagnostics,
                                keyUsage = uiState.keyUsage,
                                modelLatencyText = uiState.modelLatencyText,
                                updateResult = uiState.updateResult,
                                diagnosticJson = uiState.diagnosticJson,
                                onUpdateSettings = { viewModel.updateSettings(it) },
                                onProbeLatency = { viewModel.probeModelLatency(it) },
                                onFetchKeyUsage = { viewModel.fetchKeyUsage() },
                                onOpenBatterySettings = { viewModel.openBatterySettings() },
                                onOpenNotificationSettings = { viewModel.openNotificationSettings() },
                                onSelfWhitelistBattery = { viewModel.selfWhitelistBattery() },
                                onExportDiagnostic = { viewModel.exportDiagnosticBundle() },
                                onCheckGitHubUpdate = { viewModel.checkGitHubUpdate(it) },
                                activeVoiceBackend = activeVoiceBackend,
                                kokoroStatus = kokoroStatus,
                                onSaveKokoroApiKey = { viewModel.saveKokoroApiKey(it) },
                                onTestKokoro = { viewModel.testKokoroVoice() },
                                openRouterPool = uiState.openRouterPool,
                                jarvTelemetry = uiState.jarvTelemetry,
                                onRefreshFreeModels = { viewModel.refreshOpenRouterFreeModels() },
                                onSetDefaultAssistant = { requestDefaultAssistantRole() },
                                onOpenGodsEye = { viewModel.openGodsEye(asReport = false) },
                                onRunMorningBrief = { viewModel.runMorningBrief("UI") }
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = uiState.statusMessage.isNotBlank(),
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 60.dp, start = 20.dp, end = 20.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = ObsidianElevated.copy(alpha = 0.90f),
                        border = BorderStroke(
                            1.dp,
                            if (uiState.presenceMode == PresenceMode.ERROR) {
                                CrimsonRisk.copy(alpha = 0.65f)
                            } else {
                                AmberAttention.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .widthIn(max = 360.dp)
                            .clickable { viewModel.clearStatusMessage() }
                            .testTag("status_alert_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.presenceMode == PresenceMode.ERROR) {
                                            CrimsonRisk
                                        } else {
                                            AmberAttention
                                        }
                                    )
                            )
                            Text(
                                text = uiState.statusMessage,
                                style = MaterialTheme.typography.labelMedium,
                                color = TitaniumPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val visibleUndo = latestUndo?.takeIf { it.id != dismissedUndoId }
                AnimatedVisibility(
                    visible = visibleUndo != null,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 62.dp, end = 16.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = ObsidianElevated.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable {
                                dismissedUndoId = visibleUndo?.id
                                viewModel.undoLastAction()
                            }
                            .testTag("undo_floating_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Deshacer",
                                tint = CyanPresence,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Deshacer",
                                style = MaterialTheme.typography.labelMedium,
                                color = TitaniumPrimary
                            )
                        }
                    }
                }
                }
            }
        }

        if (uiState.floatingWindows.isNotEmpty()) {
            InAppWindowOverlay(
                windows = uiState.floatingWindows,
                adBlockEnabled = uiState.settings.adBlockEnabled,
                onBringToFront = { viewModel.bringWindowToFront(it) },
                onMoveWindow = { id, x, y -> viewModel.moveWindow(id, x, y) },
                onResizeWindow = { id, w, h -> viewModel.resizeWindow(id, w, h) },
                onToggleMinimize = { viewModel.toggleMinimizeWindow(it) },
                onToggleMaximize = { viewModel.toggleMaximizeWindow(it) },
                onCloseWindow = { viewModel.closeWindow(it) },
                onSaveBookmark = { title, url, kind -> viewModel.saveBookmark(title, url, kind) },
                onAddToQueue = { title, url -> viewModel.addToMediaQueue(title, url) },
                onMediaPlaybackStarted = { viewModel.onMediaPlaybackStarted() }
            )
        }

        uiState.agentExecutionWindow?.let { execState ->
            CinematicExecutionWindow(
                state = execState,
                onAuthorize = { viewModel.authorizePendingExecution("UI") },
                onDeny = { viewModel.denyPendingExecution("UI") },
                onDismiss = { viewModel.dismissAgentExecutionWindow() },
                onOpenTerminal = {
                    viewModel.dismissAgentExecutionWindow()
                    viewModel.navigate(AppDestination.TERMINAL)
                }
            )
        }

        val standaloneGodsEye = uiState.godsEyeOverlay
        if (standaloneGodsEye != null && uiState.activeReport == null) {
            BackHandler { viewModel.closeGodsEyeOverlay() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianVoid.copy(alpha = 0.88f))
                    .padding(horizontal = 12.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                GodsEyeStage16x9(
                    state = standaloneGodsEye,
                    onToggleLayer = { viewModel.toggleGodsEyeLayer(it) },
                    onSelectShader = { viewModel.setGodsEyeShader(it) },
                    onSelectEntity = { viewModel.selectGodsEyeEntity(it) },
                    onToggleExpanded = { viewModel.toggleGodsEyeExpanded() },
                    onToggle3DGlobe = { viewModel.toggleGodsEye3D() },
                    onRefresh = { viewModel.refreshGodsEyeCurrent() },
                    onAnalyzeInUbuntu = { viewModel.analyzeGodsEyeEntityInUbuntu(it) },
                    onClose = { viewModel.closeGodsEyeOverlay() }
                )
            }
        }

        if (uiState.showTokenModal) {
            TokenManageDialog(
                hasToken = uiState.hasToken,
                maskedPreview = uiState.maskedToken,
                validating = uiState.validatingToken,
                errorText = uiState.tokenError,
                onSave = { viewModel.validateAndSaveToken(it) },
                onClear = { viewModel.clearToken() },
                onDismiss = { viewModel.openTokenModal(false) }
            )
        }

        uiState.pendingConfirmation?.let { pending ->
            ActionConfirmationDialog(
                pending = pending,
                onApprove = {
                    if (pending.requiresBiometric) {
                        onRequestBiometric(
                            pending.title,
                            pending.description,
                            { viewModel.confirmPendingAction() },
                            { viewModel.dismissPendingAction() }
                        )
                    } else {
                        viewModel.confirmPendingAction()
                    }
                },
                onCancel = { viewModel.dismissPendingAction() }
            )
        }
    }
}

@Composable
private fun SecondarySectionTopBar(
    title: String,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = onOpenMenu,
            modifier = Modifier.testTag("secondary_menu_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Menu,
                contentDescription = stringResource(R.string.cd_open_menu),
                tint = TitaniumPrimary
            )
        }
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.titleMedium,
            color = TitaniumPrimary
        )
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("secondary_settings_button")
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_hex_settings),
                contentDescription = stringResource(R.string.cd_settings),
                tint = TitaniumPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun TokenManageDialog(
    hasToken: Boolean,
    maskedPreview: String,
    validating: Boolean,
    errorText: String?,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        icon = { Icon(Icons.Outlined.Key, contentDescription = null, tint = CyanPresence) },
        title = { Text(stringResource(R.string.settings_token_manage)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasToken && maskedPreview.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianElevated,
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = maskedPreview,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPresence,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.onboarding_token_label)) },
                    placeholder = { Text(stringResource(R.string.onboarding_token_placeholder)) },
                    visualTransformation = PasswordVisualTransformation(),
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPresence,
                        unfocusedBorderColor = ObsidianOutline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("modal_token_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft) },
                enabled = !validating && draft.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPresence, contentColor = ObsidianVoid),
                modifier = Modifier.testTag("modal_save_token_button")
            ) {
                if (validating) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ObsidianVoid)
                } else {
                    Text(stringResource(R.string.onboarding_validate_action))
                }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasToken) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.testTag("modal_clear_token_button")
                    ) {
                        Text(stringResource(R.string.settings_token_clear), color = CrimsonRisk)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.confirm_action_cancel))
                }
            }
        }
    )
}

@Composable
private fun ActionConfirmationDialog(
    pending: PendingConfirmation,
    onApprove: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = ObsidianSurface,
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = if (pending.requiresBiometric) CrimsonRisk else AmberAttention
            )
        },
        title = { Text(stringResource(R.string.confirm_action_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = pending.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = pending.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onApprove,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (pending.requiresBiometric) CrimsonRisk else CyanPresence,
                    contentColor = ObsidianVoid
                ),
                modifier = Modifier.testTag("confirm_action_approve_button")
            ) {
                Text(stringResource(R.string.confirm_action_approve))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("confirm_action_cancel_button")
            ) {
                Text(stringResource(R.string.confirm_action_cancel))
            }
        }
    )
}

@Composable
private fun destinationLabel(dest: AppDestination): String = when (dest) {
    AppDestination.COMMAND -> stringResource(R.string.nav_command)
    AppDestination.TERMINAL -> stringResource(R.string.nav_terminal)
    AppDestination.AGENDA -> stringResource(R.string.nav_agenda)
    AppDestination.MEMORY -> stringResource(R.string.nav_memory)
    AppDestination.PRIVILEGES -> stringResource(R.string.nav_privileges)
    AppDestination.AUDIT -> stringResource(R.string.nav_audit)
    AppDestination.SETTINGS -> stringResource(R.string.nav_settings)
}

private fun destinationIcon(dest: AppDestination, selected: Boolean) = when (dest) {
    AppDestination.COMMAND -> if (selected) Icons.Filled.GraphicEq else Icons.Outlined.GraphicEq
    AppDestination.TERMINAL -> if (selected) Icons.Filled.Terminal else Icons.Outlined.Terminal
    AppDestination.AGENDA -> if (selected) Icons.Filled.CalendarMonth else Icons.Outlined.CalendarMonth
    AppDestination.MEMORY -> if (selected) Icons.Filled.Bookmarks else Icons.Outlined.Bookmarks
    AppDestination.PRIVILEGES -> if (selected) Icons.Filled.Shield else Icons.Outlined.Shield
    AppDestination.AUDIT -> if (selected) Icons.Filled.History else Icons.Outlined.History
    AppDestination.SETTINGS -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
}
