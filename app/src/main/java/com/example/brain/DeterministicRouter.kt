package com.example.brain

import com.example.godseye.GeoCatalog
import com.example.godseye.GodsEyeLayer
import com.example.system.SmartUtilities
import com.example.ui.windows.InAppAppCatalog
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface DeterministicMatch {
    data class LocalAnswer(val text: String) : DeterministicMatch
    data class ToolRequest(val name: String, val argsJson: String) : DeterministicMatch
    data class WindowCommand(val action: String, val targetHint: String = "") : DeterministicMatch
    data class RoutineTrigger(val name: String) : DeterministicMatch
    data class PlaybookTrigger(val idOrName: String) : DeterministicMatch
    data object OpenTerminal : DeterministicMatch
    data class MoodSwitch(val moodName: String) : DeterministicMatch
    data object UndoRequest : DeterministicMatch
    data class FocusCommand(val action: String, val minutes: Int = 0) : DeterministicMatch
    data class InAppWindowRequest(
        val urlOrQuery: String,
        val title: String,
        val kind: String,
        val autoPlay: Boolean = false
    ) : DeterministicMatch
    data class AgentUbuntuCreateScript(
        val prompt: String,
        val scriptNameHint: String = ""
    ) : DeterministicMatch
    data class AgentUbuntuRunCommand(
        val command: String
    ) : DeterministicMatch
    data class GodsEyeReportRequest(
        val query: String,
        val regionCode: String,
        val layers: Set<GodsEyeLayer> = emptySet(),
        val asReport: Boolean = true
    ) : DeterministicMatch
    data object MorningBriefRequest : DeterministicMatch
    data object EnvironmentReportRequest : DeterministicMatch
    data object VoiceTestRequest : DeterministicMatch
    data object ClearAllOverlaysRequest : DeterministicMatch
    data class DeepResearchRequest(val query: String) : DeterministicMatch
}

object DeterministicRouter {
    private val wakePrefixRegex = Regex(
        """^(?:oye\s+)?(?:capit[aá]n|capitaine)[,:\s]+""",
        RegexOption.IGNORE_CASE
    )
    private val brightnessRegex = Regex("""(?:brillo).{0,16}?(\d{1,3})""", RegexOption.IGNORE_CASE)
    private val volumeRegex = Regex("""(?:volumen).{0,16}?(\d{1,3})""", RegexOption.IGNORE_CASE)
    private val alarmRegex = Regex("""(?:alarma).{0,16}?(\d{1,2})[:h](\d{2})""", RegexOption.IGNORE_CASE)
    private val timerMinRegex = Regex("""(?:temporizador|timer).{0,16}?(\d{1,3})\s*(?:min|minutos?)""", RegexOption.IGNORE_CASE)
    private val timerSecRegex = Regex("""(?:temporizador|timer).{0,16}?(\d{1,4})\s*(?:seg|segundos?)""", RegexOption.IGNORE_CASE)
    private val remindInRegex = Regex("""(?:recu[eé]rdame)\s+(.+?)\s+en\s+(\d{1,3})\s*(?:min|minutos?)""", RegexOption.IGNORE_CASE)
    private val noteRegex = Regex("""^(?:anota|apunta|guarda\s+nota)[:\s]+(.+)$""", RegexOption.IGNORE_CASE)
    private val typeSmartRegex = Regex("""^(?:escribe|teclea|redacta\s+y\s+escribe)[:\s]+(.+)$""", RegexOption.IGNORE_CASE)
    private val shellCmdRegex = Regex("""^(?:ejecuta\s+en\s+(?:la\s+)?(?:consola|terminal|shell|ubuntu)|corre\s+en\s+(?:la\s+)?(?:consola|terminal|shell|ubuntu)|ubuntu\s+ejecuta|ejecuta\s+comando|corre\s+(?:el\s+)?comando|shell|comando)[:\s]+(.+)$""", RegexOption.IGNORE_CASE)
    private val createScriptRegex = Regex(
        """^(?:crea(?:me)?|haz(?:me)?|escribe|genera(?:me)?|programa(?:me)?|construye(?:me)?)\s+(?:un|una|el|la)\s+(?:script|programa|archivo\s+sh|automatizaci[oó]n|herramienta\s+en\s+ubuntu|herramienta\s+en\s+bash)(?:\s+(?:en\s+)?(?:ubuntu|bash|shell|sh))?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val storageSearchRegex = Regex(
        """^(?:busca|encuentra|lista|muestra)\s+(?:archivos?|carpetas?|todo)?\s*(?:en\s+(?:mi\s+|el\s+)?(?:almacenamiento|storage|carpeta|ubuntu))[:\s]*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val playbookRunRegex = Regex("""^(?:ejecuta|corre|inicia)\s+(?:el\s+)?playbook[:\s]+(.+)$""", RegexOption.IGNORE_CASE)
    private val weatherCityRegex = Regex("""(?:clima|tiempo)\s+(?:en|de)\s+([a-zA-ZáéíóúÁÉÍÓÚñÑ ]{2,40})""", RegexOption.IGNORE_CASE)

    private val openAppSearchRegex = Regex(
        """^(?:abre|abrir|ábreme|abreme|inicia|iniciar|lanza|lanzar|ve\s+a|entra\s+a|muestra|mostrar)\s+(?:la\s+app\s+de\s+|la\s+aplicaci[oó]n\s+de\s+|la\s+app\s+|la\s+aplicaci[oó]n\s+|el\s+)?(.+?)[,\s]+(?:y\s+)?(?:b[uú]scame|buscame|busca|buscar|b[uú]scalo|buscalo|encu[eé]ntrame|encuentrame|encuentra|ponme|p[oó]nme|pon|poner|ponga|reprod[uú]ceme|reproduceme|reproduce|reproducir|t[oó]came|tocame|toca|escucha|escuchar|ver)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val searchInNamedAppRegex = Regex(
        """^(?:b[uú]scame|buscame|busca|buscar|ponme|p[oó]nme|pon|poner|reprod[uú]ceme|reproduceme|reproduce|reproducir|t[oó]came|tocame|toca|ver|escucha|escuchar)\s+(.+?)\s+en\s+([a-zA-Z0-9.+ ]{2,24}?)(?:\s+y\s+(?:reprod[uú]cel[oa]|ponl[oa]|esc[uú]chal[oa]|d[aá]le\s+play))?[.!?]*$""",
        RegexOption.IGNORE_CASE
    )
    private val directMusicPlayRegex = Regex(
        """^(?:pon|poner|ponme|p[oó]nme|reproduce|reproducir|reprod[uú]ceme|reproduceme|toca|t[oó]came|tocame|escucha|escuchar)\s+(?:la\s+|una\s+|algo\s+de\s+)?(?:m[uú]sica|canci[oó]n|tema|rolita|video|v[ií]deo|pista)?\s*(?:de\s+)?(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val openAnyAppRegex = Regex(
        """^(?:abre|abrir|ábreme|abreme|inicia|iniciar|lanza|lanzar|ve\s+a|entra\s+a|muestra|mostrar)\s+(?:la\s+app\s+de\s+|la\s+aplicaci[oó]n\s+de\s+|la\s+app\s+|la\s+aplicaci[oó]n\s+|la\s+|el\s+)?(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE
    )
    private val closeWindowNamedRegex = Regex("""^(?:cierra|cerrar)\s+(?:la\s+ventana\s+de\s+)?(.+?)[.!?]*$""", RegexOption.IGNORE_CASE)
    private val minWindowNamedRegex = Regex("""^(?:minimiza|minimizar)\s+(?:la\s+ventana\s+de\s+)?(.+?)[.!?]*$""", RegexOption.IGNORE_CASE)
    private val maxWindowNamedRegex = Regex("""^(?:maximiza|maximizar)\s+(?:la\s+ventana\s+de\s+)?(.+?)[.!?]*$""", RegexOption.IGNORE_CASE)

    private val trailingPlayRegex = Regex(
        """[,\s]+(?:y\s+)?(?:reprod[uú]cel[oa]|ponl[oa]|d[aá]le\s+play|empieza\s+a\s+reproducir(?:l[oa])?|que\s+se\s+reproduzca|en\s+reproducci[oó]n)\s*[.!?]*$""",
        RegexOption.IGNORE_CASE
    )
    private val leadingFillerRegex = Regex(
        """^(?:la\s+m[uú]sica\s+de\s+|m[uú]sica\s+de\s+|una\s+canci[oó]n\s+de\s+|la\s+canci[oó]n\s+de\s+|canci[oó]n\s+de\s+|el\s+video\s+de\s+|el\s+v[ií]deo\s+de\s+|algo\s+de\s+|a\s+)""",
        RegexOption.IGNORE_CASE
    )
    private val bareDomainRegex = Regex("""^[a-z0-9-]+(?:\.[a-z0-9-]+)+(?:/\S*)?$""", RegexOption.IGNORE_CASE)
    private val nonMusicWords = setOf(
        "no molestar", "wifi", "bluetooth", "brillo", "volumen", "informe", "briefing",
        "alarma", "ajustes", "configuración", "configuracion", "noticias", "clima",
        "youtube", "whatsapp", "spotify", "instagram", "tiktok", "chrome", "linterna",
        "temporizador", "pausa", "siguiente", "anterior"
    )
    private val reservedOpenTargets = setOf(
        "terminal", "la terminal", "consola", "la consola",
        "notificaciones", "las notificaciones", "panel rápido", "panel rapido",
        "el panel rápido", "el panel rapido", "ajustes", "configuración", "configuracion"
    )

    fun tryMatch(rawInput: String): DeterministicMatch? {
        val original = rawInput.trim().replace(wakePrefixRegex, "").trim()
        if (original.isEmpty()) return null
        val text = original.lowercase(Locale.ROOT)

        if (text.contains("deshacer") || text.contains("deshaz eso") || text == "deshaz") {
            return DeterministicMatch.UndoRequest
        }
        if (text.contains("briefing matutino") || text.contains("morning brief") || text.contains("resumen del día") || text.contains("resumen del dia") || text.contains("resumen matutino")) {
            return DeterministicMatch.MorningBriefRequest
        }
        if (text.contains("reporte de entorno") || text.contains("informe de entorno") ||
            text.contains("estado del entorno") || text.contains("diagnóstico del entorno") ||
            text.contains("diagnostico del entorno") || text.contains("estado del sistema") ||
            text.contains("qué herramientas tienes") || text.contains("que herramientas tienes") ||
            text.contains("diagnóstico completo") || text.contains("diagnostico completo")
        ) {
            return DeterministicMatch.EnvironmentReportRequest
        }
        if (text.contains("prueba tu voz") || text.contains("prueba la voz") ||
            text.contains("probar voz") || text.contains("qué voz estás usando") ||
            text.contains("que voz estas usando") || text.contains("estado de la voz") ||
            text.contains("estado de voz") || text.contains("diagnóstico de voz") ||
            text.contains("diagnostico de voz")
        ) {
            return DeterministicMatch.VoiceTestRequest
        }
        if (text.startsWith("investiga a fondo") || text.startsWith("investigación profunda") || text.startsWith("investigacion profunda") || text.startsWith("deep research")) {
            val cleanQ = original.replace(Regex("""^(?:investiga\s+a\s+fondo|investigaci[oó]n\s+profunda|deep\s+research)[:\s]*""", RegexOption.IGNORE_CASE), "").trim()
            if (cleanQ.isNotBlank()) return DeterministicMatch.DeepResearchRequest(cleanQ)
        }
        if (GeoCatalog.isExplicitGodsEyeRequest(original)) {
            val region = GeoCatalog.findRegionInText(original) ?: GeoCatalog.GLOBAL
            return DeterministicMatch.GodsEyeReportRequest(
                query = original,
                regionCode = region.code,
                layers = GeoCatalog.inferLayersFromText(original),
                asReport = true
            )
        }
        val isReportIntent = text.contains("informe") || text.contains("reporte") || text.contains("briefing") || text.contains("dame un resumen") || text.contains("panorama") || text.contains("protocolo")
        val isLiveGeoFeedIntent = text.contains("sismo") || text.contains("terremoto") || text.contains("vuelos") || text.contains("satélite") || text.contains("satelite") || text.contains("lanzamiento")
        if ((isReportIntent && GeoCatalog.isGeographicQuery(original)) || (isLiveGeoFeedIntent && (GeoCatalog.findRegionInText(original) != null || text.contains("en vivo") || text.contains("ahora") || text.contains("mapa")))) {
            val region = GeoCatalog.findRegionInText(original) ?: GeoCatalog.GLOBAL
            return DeterministicMatch.GodsEyeReportRequest(
                query = original,
                regionCode = region.code,
                layers = GeoCatalog.inferLayersFromText(original),
                asReport = true
            )
        }
        if (text.contains("limpia todo") || text.contains("limpiar todo") ||
            text.contains("cierra todo") || text.contains("cerrar todo") ||
            text.contains("despeja la pantalla") || text.contains("limpiar pantalla") ||
            text.contains("limpia la pantalla") || text.contains("limpia las ventanas") ||
            text.contains("limpiar ventanas") || text.contains("ya terminé de leer") ||
            text.contains("ya termine de leer") || text.contains("ya terminé de analizar") ||
            text.contains("ya termine de analizar") || text.contains("limpia el informe") ||
            text.contains("cerrar reporte") || text.contains("cierra el reporte") ||
            text.contains("cierra el informe")
        ) {
            return DeterministicMatch.ClearAllOverlaysRequest
        }
        if (text.contains("divide pantalla") || text.contains("mosaico") ||
            text.contains("4 pantallas") || text.contains("cuatro pantallas") ||
            text.contains("3 pantallas") || text.contains("tres pantallas") ||
            text.contains("2 pantallas") || text.contains("dos pantallas") ||
            text.contains("multipantalla") || text.contains("acomoda las ventanas")
        ) {
            return DeterministicMatch.WindowCommand("tile")
        }
        if (text.contains("agranda ventana") || text.contains("ventana grande") || text.contains("haz más grande la ventana") || text.contains("haz mas grande la ventana")) {
            return DeterministicMatch.WindowCommand("size_large")
        }
        if (text.contains("achica ventana") || text.contains("ventana pequeña") || text.contains("ventana pequena") || text.contains("haz más pequeña la ventana") || text.contains("haz mas pequena la ventana")) {
            return DeterministicMatch.WindowCommand("size_small")
        }
        if (text.contains("ventana mediana") || text.contains("tamaño medio") || text.contains("tamano medio")) {
            return DeterministicMatch.WindowCommand("size_medium")
        }
        if (text.contains("cierra todas las ventanas") || text == "cierra ventanas") {
            return DeterministicMatch.WindowCommand("close_all")
        }
        closeWindowNamedRegex.find(original)?.let { m ->
            val target = m.groupValues[1].trim().lowercase(Locale.ROOT)
            if (target == "ventana" || target == "la ventana" || InAppAppCatalog.findByNameOrKey(target) != null) {
                return DeterministicMatch.WindowCommand("close", if (target.contains("ventana")) "" else target)
            }
        }
        minWindowNamedRegex.find(original)?.let { m ->
            val target = m.groupValues[1].trim().lowercase(Locale.ROOT)
            if (target == "ventana" || target == "la ventana" || InAppAppCatalog.findByNameOrKey(target) != null) {
                return DeterministicMatch.WindowCommand("minimize", if (target.contains("ventana")) "" else target)
            }
        }
        maxWindowNamedRegex.find(original)?.let { m ->
            val target = m.groupValues[1].trim().lowercase(Locale.ROOT)
            if (target == "ventana" || target == "la ventana" || InAppAppCatalog.findByNameOrKey(target) != null) {
                return DeterministicMatch.WindowCommand("maximize", if (target.contains("ventana")) "" else target)
            }
        }

        if (text == "modo noche" || text == "activa modo noche") {
            return DeterministicMatch.RoutineTrigger("Modo noche")
        }
        if (text == "modo enfoque" || text == "activa modo enfoque") {
            return DeterministicMatch.RoutineTrigger("Modo enfoque")
        }
        if (text == "buenos días" || text == "buenos dias") {
            return DeterministicMatch.RoutineTrigger("Buenos días")
        }
        if (text.contains("ponte ingenioso") || text.contains("modo ingenioso")) {
            return DeterministicMatch.MoodSwitch("WITTY")
        }
        if (text.contains("ponte animado") || text.contains("modo animado")) {
            return DeterministicMatch.MoodSwitch("ENTHUSIASTIC")
        }
        if (text.contains("ponte sereno") || text.contains("modo sereno") || text.contains("ánimo automático") || text.contains("animo automatico")) {
            return DeterministicMatch.MoodSwitch("AUTO")
        }
        if (text.contains("ponte concentrado") || text.contains("modo concentrado")) {
            return DeterministicMatch.MoodSwitch("FOCUSED")
        }
        if (text.contains("modo oscuro")) {
            return DeterministicMatch.ToolRequest("toggle_dark_mode", JSONObject().put("mode", "yes").toString())
        }
        if (text.contains("modo claro")) {
            return DeterministicMatch.ToolRequest("toggle_dark_mode", JSONObject().put("mode", "no").toString())
        }
        if (text.contains("modo turbo") || text.contains("animaciones rápidas") || text.contains("animaciones rapidas")) {
            return DeterministicMatch.ToolRequest("set_animation_speed", JSONObject().put("scale", "0.5").toString())
        }
        if (text.contains("animaciones normales") || text.contains("restaura animaciones")) {
            return DeterministicMatch.ToolRequest("set_animation_speed", JSONObject().put("scale", "1.0").toString())
        }
        if (text.contains("estado de ram") || text.contains("telemetría") || text.contains("telemetria") || text.contains("espacio libre")) {
            return DeterministicMatch.ToolRequest("get_system_telemetry", "{}")
        }
        if (text == "ve al inicio" || text == "pantalla de inicio" || text == "home") {
            return DeterministicMatch.ToolRequest("press_nav_key", JSONObject().put("action", "home").toString())
        }
        if (text == "vuelve atrás" || text == "vuelve atras" || text == "botón atrás" || text == "boton atras") {
            return DeterministicMatch.ToolRequest("press_nav_key", JSONObject().put("action", "back").toString())
        }
        if (text.contains("apps recientes") || text == "recientes") {
            return DeterministicMatch.ToolRequest("press_nav_key", JSONObject().put("action", "recents").toString())
        }
        if (text.contains("abre notificaciones") || text.contains("baja notificaciones")) {
            return DeterministicMatch.ToolRequest("press_nav_key", JSONObject().put("action", "notifications").toString())
        }
        if (text.contains("abre panel rápido") || text.contains("panel rapido")) {
            return DeterministicMatch.ToolRequest("press_nav_key", JSONObject().put("action", "quick_settings").toString())
        }
        if (text.contains("bloquea pantalla") || text.contains("apaga pantalla")) {
            return DeterministicMatch.ToolRequest("press_nav_key", JSONObject().put("action", "lock").toString())
        }
        if (text == "abre terminal" || text == "abre consola" || text == "abre la consola" || text == "abre la terminal" || text == "consola" || text == "terminal") {
            return DeterministicMatch.OpenTerminal
        }
        if (text.contains("estado de ubuntu") || text.contains("tienes ubuntu") || text.contains("estado de termux") || text.contains("tienes termux")) {
            return DeterministicMatch.ToolRequest("ubuntu_status", JSONObject().put("generate_script", false).toString())
        }
        if (text.contains("prepara ubuntu") || text.contains("script de ubuntu") || text.contains("instalar ubuntu") || text.contains("configura ubuntu")) {
            return DeterministicMatch.ToolRequest("ubuntu_status", JSONObject().put("generate_script", true).toString())
        }
        playbookRunRegex.find(original)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name.isNotBlank()) return DeterministicMatch.PlaybookTrigger(name)
        }
        createScriptRegex.find(original)?.let { m ->
            val rest = m.groupValues[1].trim()
            val nameHint = Regex("""(?:llamado|llamada|nombre)\s+([a-zA-Z0-9_-]{2,28})""", RegexOption.IGNORE_CASE)
                .find(rest)?.groupValues?.getOrNull(1).orEmpty()
            return DeterministicMatch.AgentUbuntuCreateScript(
                prompt = original,
                scriptNameHint = nameHint
            )
        }
        storageSearchRegex.find(original)?.let { m ->
            val term = m.groupValues[1].trim().trim('"', '\'', '.', '!')
            val cmd = if (term.isBlank()) "ls -la" else "find . $term"
            return DeterministicMatch.AgentUbuntuRunCommand(cmd)
        }
        shellCmdRegex.find(original)?.let { m ->
            val cmd = m.groupValues[1].trim()
            if (cmd.isNotBlank()) {
                return DeterministicMatch.AgentUbuntuRunCommand(cmd)
            }
        }
        typeSmartRegex.find(original)?.let { m ->
            val content = m.groupValues[1].trim()
            if (content.isNotBlank()) {
                return DeterministicMatch.ToolRequest(
                    "type_text_smart",
                    JSONObject().put("text", content).put("mode", "smart").toString()
                )
            }
        }

        if (text.contains("qué hora") || text.contains("que hora") || text == "hora") {
            val fmt = SimpleDateFormat("HH:mm", Locale.forLanguageTag("es-419"))
            return DeterministicMatch.LocalAnswer("Son las ${fmt.format(Date())}, jefe.")
        }
        if (text.contains("pomodoro") || text.contains("sesión de enfoque") || text.contains("sesion de enfoque")) {
            val mins = Regex("""(\d{1,3})\s*(?:min|minutos?)""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return when {
                text.contains("pausa") || text.contains("detén") || text.contains("deten") -> DeterministicMatch.FocusCommand("pause")
                text.contains("reinicia") || text.contains("reset") -> DeterministicMatch.FocusCommand("reset")
                else -> DeterministicMatch.FocusCommand("start", mins ?: 25)
            }
        }
        if (text.contains("descanso") && (text.contains("5 min") || text.contains("inicia") || text.contains("pon"))) {
            return DeterministicMatch.FocusCommand("start", 5)
        }
        if (text.contains("cronómetro") || text.contains("cronometro")) {
            return when {
                text.contains("reinicia") || text.contains("cero") || text.contains("reset") -> DeterministicMatch.FocusCommand("stopwatch_reset")
                text.contains("pausa") || text.contains("para") || text.contains("detén") || text.contains("deten") -> DeterministicMatch.FocusCommand("stopwatch_pause")
                else -> DeterministicMatch.FocusCommand("stopwatch_start")
            }
        }
        SmartUtilities.tryHandleVoiceQuery(original)?.let { answer ->
            return DeterministicMatch.LocalAnswer(answer)
        }
        if (text.contains("enciende linterna") || text.contains("prende linterna") || text.contains("activa linterna")) {
            return DeterministicMatch.ToolRequest("set_flashlight", JSONObject().put("enabled", true).toString())
        }
        if (text.contains("apaga linterna") || text.contains("desactiva linterna")) {
            return DeterministicMatch.ToolRequest("set_flashlight", JSONObject().put("enabled", false).toString())
        }
        if (text == "pausa" || text == "pausa la música" || text == "pausa la musica" || text == "reanuda" || text == "play") {
            return DeterministicMatch.ToolRequest("media_control", JSONObject().put("action", "play_pause").toString())
        }
        if (text.contains("siguiente canción") || text.contains("siguiente cancion") || text == "siguiente pista") {
            return DeterministicMatch.ToolRequest("media_control", JSONObject().put("action", "next").toString())
        }
        if (text.contains("canción anterior") || text.contains("cancion anterior") || text == "pista anterior") {
            return DeterministicMatch.ToolRequest("media_control", JSONObject().put("action", "previous").toString())
        }
        if (text.contains("lee mis notificaciones") || text.contains("leer notificaciones")) {
            return DeterministicMatch.ToolRequest("read_recent_notifications", JSONObject().put("limit", 6).toString())
        }

        alarmRegex.find(text)?.let { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return@let
            val min = m.groupValues[2].toIntOrNull() ?: return@let
            return DeterministicMatch.ToolRequest(
                "set_alarm",
                JSONObject().put("hour", h).put("minute", min).put("label", "Alarma C.A.P.I.T.A.I.N.").toString()
            )
        }
        timerMinRegex.find(text)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull() ?: return@let
            return DeterministicMatch.ToolRequest(
                "start_timer",
                JSONObject().put("seconds", mins * 60).put("label", "Temporizador $mins min").toString()
            )
        }
        timerSecRegex.find(text)?.let { m ->
            val secs = m.groupValues[1].toIntOrNull() ?: return@let
            return DeterministicMatch.ToolRequest(
                "start_timer",
                JSONObject().put("seconds", secs).put("label", "Temporizador $secs s").toString()
            )
        }
        remindInRegex.find(original)?.let { m ->
            val title = m.groupValues[1].trim()
            val mins = m.groupValues[2].toIntOrNull() ?: 5
            if (title.isNotBlank()) {
                return DeterministicMatch.ToolRequest(
                    "add_task",
                    JSONObject().put("title", title).put("in_minutes", mins).toString()
                )
            }
        }
        noteRegex.find(original)?.let { m ->
            val content = m.groupValues[1].trim()
            if (content.isNotBlank()) {
                return DeterministicMatch.ToolRequest(
                    "add_note",
                    JSONObject().put("title", content.take(32)).put("content", content).toString()
                )
            }
        }
        weatherCityRegex.find(original)?.let { m ->
            val city = m.groupValues[1].trim()
            return DeterministicMatch.ToolRequest("get_weather", JSONObject().put("city", city).toString())
        }
        if (text.contains("dime el clima") || text.contains("qué clima") || text.contains("que clima") || text == "clima") {
            return DeterministicMatch.ToolRequest("get_weather", JSONObject().put("city", "").toString())
        }

        // Universal: "abre <app> y búscame/busca/pon/reproduce <query>" (works for YouTube, Spotify, SoundCloud, TikTok, Wikipedia, Google, etc.)
        openAppSearchRegex.find(original)?.let { match ->
            val appNameRaw = match.groupValues[1].trim()
            val rawQuery = match.groupValues[2].trim()
            val catalogEntry = InAppAppCatalog.findByNameOrKey(appNameRaw)
            val cleaned = cleanMusicQuery(rawQuery)
            if (cleaned.isNotBlank()) {
                if (catalogEntry != null) {
                    val wantsPlay = catalogEntry.supportsAutoPlay && (
                        containsPlayIntent(original) ||
                            catalogEntry.key == "youtube" ||
                            catalogEntry.key == "youtube_music" ||
                            catalogEntry.key == "spotify" ||
                            catalogEntry.key == "soundcloud"
                        )
                    return DeterministicMatch.InAppWindowRequest(
                        urlOrQuery = cleaned,
                        title = "${catalogEntry.displayName} · ${cleaned.take(22)}",
                        kind = catalogEntry.key,
                        autoPlay = wantsPlay
                    )
                }
                return DeterministicMatch.InAppWindowRequest(
                    urlOrQuery = "$appNameRaw $cleaned",
                    title = "${appNameRaw.replaceFirstChar { it.titlecase(Locale.ROOT) }} · ${cleaned.take(20)}",
                    kind = "app",
                    autoPlay = containsPlayIntent(original)
                )
            }
        }

        // Universal: "búscame/pon/reproduce <query> en <app>"
        searchInNamedAppRegex.find(original)?.let { match ->
            val rawQuery = match.groupValues[1].trim()
            val appNameRaw = match.groupValues[2].trim()
            val catalogEntry = InAppAppCatalog.findByNameOrKey(appNameRaw)
            if (catalogEntry != null) {
                val cleaned = cleanMusicQuery(rawQuery)
                if (cleaned.isNotBlank()) {
                    val wantsPlay = catalogEntry.supportsAutoPlay && containsPlayIntent(original)
                    return DeterministicMatch.InAppWindowRequest(
                        urlOrQuery = cleaned,
                        title = "${catalogEntry.displayName} · ${cleaned.take(22)}",
                        kind = catalogEntry.key,
                        autoPlay = wantsPlay
                    )
                }
            }
        }

        // Direct music playback ("pon música de ...", "reproduce ...", "tócame ...")
        directMusicPlayRegex.find(original)?.let { match ->
            val isExplicitPlay = text.startsWith("reprod") ||
                text.startsWith("toca") ||
                text.startsWith("tóca") ||
                text.contains("música") ||
                text.contains("musica") ||
                text.contains("canción") ||
                text.contains("cancion") ||
                text.contains("video") ||
                text.contains("vídeo") ||
                text.contains("tema") ||
                text.contains("algo de")
            if (isExplicitPlay) {
                val cleaned = cleanMusicQuery(match.groupValues[1])
                val lowerCleaned = cleaned.lowercase(Locale.ROOT)
                if (cleaned.length >= 2 && nonMusicWords.none { lowerCleaned == it || lowerCleaned.startsWith("$it ") }) {
                    return DeterministicMatch.InAppWindowRequest(
                        urlOrQuery = cleaned,
                        title = "YouTube · ${cleaned.take(22)}",
                        kind = "youtube",
                        autoPlay = true
                    )
                }
            }
        }

        brightnessRegex.find(text)?.let { match ->
            val pct = match.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
            val raw = (pct * 255) / 100
            return DeterministicMatch.ToolRequest(
                name = "set_brightness",
                argsJson = JSONObject().put("value", raw).toString()
            )
        }
        volumeRegex.find(text)?.let { match ->
            val pct = match.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
            return DeterministicMatch.ToolRequest(
                name = "set_volume",
                argsJson = JSONObject().put("stream", 3).put("percent", pct).toString()
            )
        }
        if (text.contains("no molestar")) {
            val mode = when {
                text.contains("desactiva") || text.contains("quita") || text.contains("apaga") -> "off"
                text.contains("alarma") -> "alarms_only"
                text.contains("silencio total") -> "total_silence"
                else -> "priority"
            }
            return DeterministicMatch.ToolRequest(
                name = "set_dnd",
                argsJson = JSONObject().put("mode", mode).toString()
            )
        }
        if (text.contains("enciende wifi") || text.contains("activa wifi")) {
            return DeterministicMatch.ToolRequest("toggle_wifi", JSONObject().put("enabled", true).toString())
        }
        if (text.contains("apaga wifi") || text.contains("desactiva wifi")) {
            return DeterministicMatch.ToolRequest("toggle_wifi", JSONObject().put("enabled", false).toString())
        }
        if (text.contains("enciende bluetooth") || text.contains("activa bluetooth")) {
            return DeterministicMatch.ToolRequest("toggle_bluetooth", JSONObject().put("enabled", true).toString())
        }
        if (text.contains("apaga bluetooth") || text.contains("desactiva bluetooth")) {
            return DeterministicMatch.ToolRequest("toggle_bluetooth", JSONObject().put("enabled", false).toString())
        }

        // Universal app/URL launcher: "abre <cualquier app o sitio>" opens inside C.A.P.I.T.A.I.N. with voice silenced!
        openAnyAppRegex.find(original)?.let { match ->
            val targetRaw = match.groupValues[1].trim()
            val targetLower = targetRaw.lowercase(Locale.ROOT)
            if (targetLower.isNotBlank() &&
                targetLower !in reservedOpenTargets &&
                !targetLower.startsWith("http") &&
                !targetLower.contains("informe") &&
                !targetLower.contains("briefing") &&
                !targetLower.contains("ajustes") &&
                !targetLower.contains("configuración") &&
                !targetLower.contains("configuracion")
            ) {
                val catalogEntry = InAppAppCatalog.findByNameOrKey(targetLower)
                if (catalogEntry != null) {
                    return DeterministicMatch.InAppWindowRequest(
                        urlOrQuery = catalogEntry.homeUrl,
                        title = catalogEntry.displayName,
                        kind = catalogEntry.key,
                        autoPlay = false
                    )
                }
                if (bareDomainRegex.matches(targetRaw)) {
                    return DeterministicMatch.InAppWindowRequest(
                        urlOrQuery = targetRaw,
                        title = targetRaw.substringBefore('/'),
                        kind = "web",
                        autoPlay = false
                    )
                }
                // Check if user said "abre youtube <canción>" directly without "y busca"
                val ytEntry = InAppAppCatalog.findByNameOrKey("youtube")
                if (ytEntry != null && targetLower.startsWith("youtube ")) {
                    val rest = cleanMusicQuery(targetRaw.removePrefix("youtube").removePrefix("YouTube"))
                    if (rest.isNotBlank()) {
                        return DeterministicMatch.InAppWindowRequest(
                            urlOrQuery = rest,
                            title = "YouTube · ${rest.take(22)}",
                            kind = "youtube",
                            autoPlay = true
                        )
                    }
                }
                // Generic app name: keep it inside C.A.P.I.T.A.I.N. as an internal app window!
                if (targetRaw.length in 2..40 && targetRaw.split(" ").size <= 4) {
                    return DeterministicMatch.InAppWindowRequest(
                        urlOrQuery = targetRaw,
                        title = targetRaw.replaceFirstChar { it.titlecase(Locale.ROOT) },
                        kind = "app",
                        autoPlay = false
                    )
                }
            } else if (targetLower.startsWith("https://") || targetLower.startsWith("http://")) {
                return DeterministicMatch.InAppWindowRequest(
                    urlOrQuery = targetRaw,
                    title = "Web",
                    kind = "web",
                    autoPlay = false
                )
            }
        }

        return null
    }

    private fun containsPlayIntent(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT)
        return listOf(
            "reprod", "pon ", "ponme", "pónme", "ponlo", "ponla", "ponga",
            "toca", "tóca", "escucha", "play", "búscame", "buscame",
            "música", "musica", "canción", "cancion", "tema", "rolita", "video", "vídeo"
        ).any { lower.contains(it) }
    }

    private fun cleanMusicQuery(raw: String): String {
        var result = raw.trim().trimEnd('.', '!', '?', ',')
        result = result.replace(trailingPlayRegex, "").trim()
        result = result.replace(Regex("""\ben\s+(?:youtube|spotify|soundcloud|deezer|youtube\s+music)\b""", RegexOption.IGNORE_CASE), "").trim()
        result = result.replace(leadingFillerRegex, "").trim()
        return result.trim(' ', ',', '.')
    }
}
