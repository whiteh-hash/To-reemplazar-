package com.example

import android.app.Application
import com.example.brain.OpenRouterClient
import com.example.data.ActionUndoManager
import com.example.data.CapitainDatabase
import com.example.data.CapitainRepository
import com.example.godseye.GodsEyeDataEngine
import com.example.scraper.WebScraperEngine
import com.example.security.SecureTokenStore
import com.example.shizuku.ShizukuGateway
import com.example.shell.WorkspaceShellEngine
import com.example.system.DeviceSensorsEngine
import com.example.system.EnvironmentReportEngine
import com.example.system.MediaControlEngine
import com.example.system.WeatherEngine
import com.example.tools.DeviceToolHandlers
import com.example.tools.ToolBus
import com.example.voice.VoiceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CapitainApp : Application() {
    lateinit var tokenStore: SecureTokenStore
        private set
    lateinit var database: CapitainDatabase
        private set
    lateinit var repository: CapitainRepository
        private set
    lateinit var undoManager: ActionUndoManager
        private set
    lateinit var shizukuGateway: ShizukuGateway
        private set
    lateinit var shellEngine: WorkspaceShellEngine
        private set
    lateinit var scraperEngine: WebScraperEngine
        private set
    lateinit var openRouterClient: OpenRouterClient
        private set
    lateinit var godsEyeEngine: GodsEyeDataEngine
        private set
    lateinit var sensorsEngine: DeviceSensorsEngine
        private set
    lateinit var weatherEngine: WeatherEngine
        private set
    lateinit var mediaEngine: MediaControlEngine
        private set
    lateinit var deviceToolHandlers: DeviceToolHandlers
        private set
    lateinit var environmentEngine: EnvironmentReportEngine
        private set
    lateinit var toolBus: ToolBus
        private set
    lateinit var voiceEngine: VoiceEngine
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        tokenStore = SecureTokenStore(this)
        database = CapitainDatabase.getInstance(this)
        repository = CapitainRepository(database)
        undoManager = ActionUndoManager()
        shizukuGateway = ShizukuGateway(this)
        shellEngine = WorkspaceShellEngine(this, shizukuGateway)
        scraperEngine = WebScraperEngine(this, repository)
        openRouterClient = OpenRouterClient()
        godsEyeEngine = GodsEyeDataEngine()
        sensorsEngine = DeviceSensorsEngine(this)
        weatherEngine = WeatherEngine(this)
        mediaEngine = MediaControlEngine(this)
        deviceToolHandlers = DeviceToolHandlers(
            context = this,
            repository = repository,
            sensors = sensorsEngine,
            weather = weatherEngine,
            media = mediaEngine,
            tokenStore = tokenStore
        )
        voiceEngine = VoiceEngine(this)
        voiceEngine.applyPreferences(
            voiceName = tokenStore.getSelectedVoiceName(),
            rate = tokenStore.getSpeechRate(),
            pitch = tokenStore.getSpeechPitch(),
            preferOfflineStt = tokenStore.isPreferOfflineStt(),
            kokoro = com.example.voice.KokoroConfig(
                enabled = tokenStore.isKokoroEnabled(),
                endpointBaseUrl = tokenStore.getKokoroEndpoint(),
                modelId = tokenStore.getKokoroModel(),
                voiceId = tokenStore.getKokoroVoiceId(),
                apiKey = tokenStore.getKokoroApiKey()
            )
        )
        environmentEngine = EnvironmentReportEngine(this, shellEngine)
        toolBus = ToolBus(
            context = this,
            shizuku = shizukuGateway,
            shell = shellEngine,
            scraper = scraperEngine,
            repository = repository,
            deviceHandlers = deviceToolHandlers,
            undoManager = undoManager,
            environmentEngine = environmentEngine,
            voiceEngine = voiceEngine,
            openRouterPoolProvider = { openRouterClient.getPoolSnapshot() }
        )
        appScope.launch {
            repository.seedDefaultRoutinesIfEmpty()
        }
    }
}
