package com.example.tools

import org.json.JSONArray
import org.json.JSONObject

object ToolSchemas {
    fun getActiveToolNames(
        consentedCategories: Set<String>,
        shizukuConnected: Boolean
    ): List<String> {
        val names = mutableListOf(
            "web_search",
            "web_extract",
            "device_status",
            "environment_report",
            "set_volume",
            "list_installed_apps",
            "open_in_app_window",
            "remember_fact",
            "forget_fact",
            "get_weather",
            "set_flashlight",
            "set_alarm",
            "start_timer",
            "add_task",
            "list_tasks",
            "add_note",
            "search_memory",
            "get_calendar_events",
            "search_contacts",
            "open_dialer",
            "open_sms",
            "media_control",
            "read_recent_notifications",
            "reply_notification",
            "read_clipboard",
            "write_clipboard",
            "shell_exec",
            "workspace_list",
            "workspace_read",
            "workspace_write",
            "workspace_search",
            "workspace_delete",
            "ubuntu_status",
            "list_playbooks",
            "save_playbook"
        )
        if (!shizukuConnected) return names
        if (ConsentCategory.SYSTEM_SETTINGS.id in consentedCategories) {
            names.addAll(
                listOf(
                    "set_brightness",
                    "set_dnd",
                    "get_system_setting",
                    "set_system_setting",
                    "toggle_dark_mode",
                    "set_animation_speed",
                    "set_screen_timeout",
                    "set_auto_rotate",
                    "set_font_scale"
                )
            )
        }
        if (ConsentCategory.NETWORK_POWER.id in consentedCategories) {
            names.addAll(
                listOf(
                    "toggle_wifi",
                    "toggle_bluetooth",
                    "set_mobile_data",
                    "set_nfc",
                    "set_low_power",
                    "set_stay_awake",
                    "set_airplane_mode",
                    "battery_whitelist",
                    "set_standby_bucket"
                )
            )
        }
        if (ConsentCategory.APPS_PACKAGES.id in consentedCategories) {
            names.addAll(listOf("launch_app", "stop_app", "kill_background_app", "set_app_enabled", "get_app_info"))
        }
        if (ConsentCategory.DIAGNOSTICS_CAPTURE.id in consentedCategories) {
            names.addAll(listOf("get_foreground_app", "get_battery_info", "get_system_telemetry", "list_running_tasks", "get_ui_dump", "capture_screen_meta"))
        }
        if (ConsentCategory.UI_INPUT.id in consentedCategories) {
            names.addAll(listOf("input_tap", "input_swipe", "input_keyevent", "input_text", "type_text_smart", "press_nav_key"))
        }
        if (ConsentCategory.APP_PERMISSIONS.id in consentedCategories) {
            names.addAll(listOf("grant_permission", "revoke_permission", "set_appops", "get_app_permissions"))
        }
        return names
    }

    fun buildOpenRouterToolsSchema(consentedCategories: Set<String>): JSONArray {
        val array = JSONArray()
        array.put(
            toolSchema(
                name = "web_search",
                description = "Busca información actual en la web sin API keys usando respaldo multi-fuente.",
                properties = JSONObject()
                    .put("query", propString("Consulta de búsqueda"))
                    .put("max_results", propInt("Cantidad máxima entre 1 y 8")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "web_extract",
                description = "Extrae y limpia el texto legible de una URL HTTPS pública.",
                properties = JSONObject().put("url", propString("URL HTTPS completa")),
                required = listOf("url")
            )
        )
        array.put(
            toolSchema(
                name = "open_in_app_window",
                description = "Abre CUALQUIER aplicación o servicio (YouTube, YouTube Music, Spotify, SoundCloud, Deezer, TikTok, Instagram, Wikipedia, Google, GitHub, Maps, Reddit, Twitch, Netflix, WhatsApp Web, etc.) en una mini-ventana flotante estilo PC dentro de C.A.P.I.T.A.I.N. sin salir de la app, y cancela automáticamente cualquier voz/TTS para no cortar la reproducción.",
                properties = JSONObject()
                    .put("url_or_query", propString("URL HTTPS, ID de YouTube, nombre de app o búsqueda/canción"))
                    .put("title", propString("Título corto de la ventana"))
                    .put("kind", propString("youtube, youtube_music, spotify, soundcloud, deezer, tiktok, instagram, facebook, x, reddit, twitch, netflix, wikipedia, google, github, maps, app o web"))
                    .put("autoplay", propBool("true si el usuario pide reproducir música, video o audio")),
                required = listOf("url_or_query")
            )
        )
        array.put(
            toolSchema(
                name = "remember_fact",
                description = "Guarda una preferencia, nombre, trato o dato importante del usuario en memoria persistente local.",
                properties = JSONObject()
                    .put("key", propString("Clave corta en minúsculas, ej. trato, ciudad, preferencia"))
                    .put("value", propString("Valor exacto a recordar")),
                required = listOf("key", "value")
            )
        )
        array.put(
            toolSchema(
                name = "forget_fact",
                description = "Elimina un dato previamente guardado en memoria persistente local.",
                properties = JSONObject().put("key", propString("Clave exacta a olvidar")),
                required = listOf("key")
            )
        )
        array.put(
            toolSchema(
                name = "get_weather",
                description = "Obtiene el clima real actual mediante Open-Meteo (ubicación del dispositivo o ciudad).",
                properties = JSONObject().put("city", propString("Ciudad opcional, vacío para ubicación local")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "set_flashlight",
                description = "Enciende o apaga la linterna trasera del dispositivo.",
                properties = JSONObject().put("enabled", propBool("true para encender, false para apagar")),
                required = listOf("enabled")
            )
        )
        array.put(
            toolSchema(
                name = "set_alarm",
                description = "Crea una alarma en el reloj del sistema.",
                properties = JSONObject()
                    .put("hour", propInt("Hora 0 a 23"))
                    .put("minute", propInt("Minuto 0 a 59"))
                    .put("label", propString("Etiqueta opcional")),
                required = listOf("hour", "minute")
            )
        )
        array.put(
            toolSchema(
                name = "start_timer",
                description = "Inicia un temporizador en el reloj del sistema.",
                properties = JSONObject()
                    .put("seconds", propInt("Duración en segundos"))
                    .put("label", propString("Etiqueta opcional")),
                required = listOf("seconds")
            )
        )
        array.put(
            toolSchema(
                name = "add_task",
                description = "Agrega una tarea o recordatorio local con notificación programada opcional.",
                properties = JSONObject()
                    .put("title", propString("Título de la tarea"))
                    .put("in_minutes", propInt("Minutos para el recordatorio (0 sin alarma)")),
                required = listOf("title")
            )
        )
        array.put(
            toolSchema(
                name = "list_tasks",
                description = "Lista las tareas y recordatorios locales pendientes.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "add_note",
                description = "Guarda una nota rápida dictada o escrita en Room.",
                properties = JSONObject()
                    .put("title", propString("Título corto"))
                    .put("content", propString("Contenido completo"))
                    .put("tag", propString("Etiqueta opcional")),
                required = listOf("content")
            )
        )
        array.put(
            toolSchema(
                name = "search_memory",
                description = "Busca en el historial de conversaciones, hechos guardados y notas locales.",
                properties = JSONObject().put("query", propString("Término de búsqueda")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "get_calendar_events",
                description = "Lee los próximos eventos del calendario local si tiene permiso.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "search_contacts",
                description = "Busca contactos por nombre si el permiso READ_CONTACTS está concedido.",
                properties = JSONObject().put("query", propString("Nombre o parte del nombre")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "open_dialer",
                description = "Abre el marcador telefónico con el número indicado (sin llamar automáticamente).",
                properties = JSONObject().put("phone", propString("Número telefónico")),
                required = listOf("phone")
            )
        )
        array.put(
            toolSchema(
                name = "open_sms",
                description = "Abre un borrador de SMS listo para enviar manualmente.",
                properties = JSONObject()
                    .put("phone", propString("Número telefónico"))
                    .put("message", propString("Texto del mensaje")),
                required = listOf("phone", "message")
            )
        )
        array.put(
            toolSchema(
                name = "media_control",
                description = "Controla la reproducción multimedia activa del teléfono.",
                properties = JSONObject().put("action", propString("play_pause, next, previous o stop")),
                required = listOf("action")
            )
        )
        array.put(
            toolSchema(
                name = "read_recent_notifications",
                description = "Lee las últimas notificaciones no sensibles capturadas por el listener local.",
                properties = JSONObject().put("limit", propInt("Cantidad entre 1 y 15")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "reply_notification",
                description = "Responde una notificación activa con soporte RemoteInput (requiere confirmación).",
                properties = JSONObject()
                    .put("key", propString("Clave exacta de notificación devuelta por read_recent_notifications"))
                    .put("message", propString("Texto de respuesta")),
                required = listOf("key", "message")
            )
        )
        array.put(
            toolSchema(
                name = "read_clipboard",
                description = "Lee el texto actual del portapapeles bajo solicitud explícita.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "write_clipboard",
                description = "Copia texto al portapapeles del dispositivo.",
                properties = JSONObject().put("text", propString("Texto a copiar")),
                required = listOf("text")
            )
        )
        array.put(
            toolSchema(
                name = "device_status",
                description = "Consulta estado local del dispositivo, batería, RAM, red, brillo, volumen, voz española y enlace Shizuku.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "environment_report",
                description = "Genera un reporte completo e instantáneo del entorno (hardware, RAM, almacenamiento, batería, red, motor de voz español/Kokoro, Ubuntu 24.04, /mnt/storage, Shizuku, pool gratuito de OpenRouter y últimas herramientas).",
                properties = JSONObject()
                    .put("force_refresh", propBool("true para ignorar la caché breve de 4s")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "set_volume",
                description = "Ajusta el volumen de un canal de audio de 0 a 100 por ciento.",
                properties = JSONObject()
                    .put("stream", propInt("3=música, 2=timbre, 4=alarma, 5=notificaciones"))
                    .put("percent", propInt("Nivel entre 0 y 100")),
                required = listOf("percent")
            )
        )
        array.put(
            toolSchema(
                name = "list_installed_apps",
                description = "Busca y lista aplicaciones instaladas con su nombre visible y nombre de paquete exacto.",
                properties = JSONObject()
                    .put("query", propString("Filtro opcional por nombre o paquete")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "shell_exec",
                description = "Ejecuta un comando seguro en la consola integrada (workspace sandbox local: ls, tree, cat, grep, calc, json, csv, zip, hash, sysinfo, ubuntu; o consultas Shizuku de solo lectura si está autorizado: df, free, ps, top, dumpsys, getprop, ip addr, pm list, logcat -d -t 40).",
                properties = JSONObject().put("command", propString("Comando a ejecutar sin encadenamientos ni redirecciones")),
                required = listOf("command")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_list",
                description = "Lista los archivos y carpetas dentro del espacio de trabajo persistente de C.A.P.I.T.A.I.N.",
                properties = JSONObject().put("path", propString("Subcarpeta opcional dentro del workspace")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "workspace_read",
                description = "Lee el contenido de un archivo de texto, script, JSON o CSV dentro del workspace.",
                properties = JSONObject().put("path", propString("Ruta relativa dentro del workspace")),
                required = listOf("path")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_write",
                description = "Crea, sobrescribe o anexa un archivo, script, nota técnica o reporte dentro del workspace persistente.",
                properties = JSONObject()
                    .put("path", propString("Ruta relativa, ej. reportes/analisis.txt o scripts/nota.sh"))
                    .put("content", propString("Contenido completo"))
                    .put("append", propBool("true para anexar al final, false para sobrescribir")),
                required = listOf("path", "content")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_search",
                description = "Busca texto dentro de los archivos del workspace local.",
                properties = JSONObject()
                    .put("query", propString("Texto a buscar"))
                    .put("path", propString("Subcarpeta o archivo opcional")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_delete",
                description = "Elimina un archivo o subcarpeta específica dentro del workspace local.",
                properties = JSONObject().put("path", propString("Ruta relativa a eliminar")),
                required = listOf("path")
            )
        )
        array.put(
            toolSchema(
                name = "ubuntu_status",
                description = "Verifica el kernel Linux real, arquitectura ARM64, estado de Termux y opcionalmente genera el script de instalación de Ubuntu PRoot.",
                properties = JSONObject().put("generate_script", propBool("true para generar scripts/setup_ubuntu_termux.sh")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "list_playbooks",
                description = "Lista los playbooks (automatizaciones multi-paso) guardados en workspace/playbooks.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "save_playbook",
                description = "Crea y guarda una automatización reutilizable multi-paso en workspace/playbooks.",
                properties = JSONObject()
                    .put("id", propString("Identificador corto en minúsculas con guiones bajos"))
                    .put("name", propString("Nombre visible del playbook"))
                    .put("description", propString("Qué hace el playbook"))
                    .put("steps_json", propString("Array JSON de pasos: [{\"kind\":\"shell|tool\",\"command\":\"...\",\"args_json\":\"{}\"}]")),
                required = listOf("id", "name", "steps_json")
            )
        )
        if (ConsentCategory.SYSTEM_SETTINGS.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "set_brightness",
                    description = "Ajusta el brillo de pantalla entre 0 y 255 vía Shizuku.",
                    properties = JSONObject().put("value", propInt("Valor de brillo 0 a 255")),
                    required = listOf("value")
                )
            )
            array.put(
                toolSchema(
                    name = "set_dnd",
                    description = "Configura el modo No Molestar vía Shizuku.",
                    properties = JSONObject().put("mode", propString("off, priority, total_silence o alarms_only")),
                    required = listOf("mode")
                )
            )
            array.put(
                toolSchema(
                    name = "get_system_setting",
                    description = "Lee un ajuste seguro permitido del sistema vía Shizuku.",
                    properties = JSONObject()
                        .put("namespace", propString("system, global o secure"))
                        .put("key", propString("Clave permitida")),
                    required = listOf("namespace", "key")
                )
            )
            array.put(
                toolSchema(
                    name = "set_system_setting",
                    description = "Modifica un ajuste seguro permitido del sistema vía Shizuku.",
                    properties = JSONObject()
                        .put("namespace", propString("system o global"))
                        .put("key", propString("screen_off_timeout, accelerometer_rotation, screen_brightness_mode, font_scale, window_animation_scale, transition_animation_scale, animator_duration_scale o haptic_feedback_enabled"))
                        .put("value", propString("Nuevo valor numérico válido")),
                    required = listOf("namespace", "key", "value")
                )
            )
            array.put(
                toolSchema(
                    name = "toggle_dark_mode",
                    description = "Activa modo oscuro, modo claro o automático vía Shizuku.",
                    properties = JSONObject().put("mode", propString("yes, no o auto")),
                    required = listOf("mode")
                )
            )
            array.put(
                toolSchema(
                    name = "set_animation_speed",
                    description = "Acelera o restaura la velocidad de animaciones del sistema vía Shizuku (0.0 turbo, 0.5 rápido, 1.0 normal).",
                    properties = JSONObject().put("scale", propString("0.0, 0.5, 1.0 o 1.5")),
                    required = listOf("scale")
                )
            )
            array.put(
                toolSchema(
                    name = "set_screen_timeout",
                    description = "Cambia el tiempo de apagado automático de pantalla en segundos vía Shizuku.",
                    properties = JSONObject().put("seconds", propInt("Entre 15 y 1800 segundos")),
                    required = listOf("seconds")
                )
            )
            array.put(
                toolSchema(
                    name = "set_auto_rotate",
                    description = "Activa o desactiva la rotación automática de pantalla vía Shizuku.",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para bloquear")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_font_scale",
                    description = "Ajusta la escala tipográfica del sistema entre 0.85 y 1.45 vía Shizuku.",
                    properties = JSONObject().put("scale", propString("Número entre 0.85 y 1.45")),
                    required = listOf("scale")
                )
            )
        }
        if (ConsentCategory.NETWORK_POWER.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "toggle_wifi",
                    description = "Activa o desactiva Wi-Fi vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "toggle_bluetooth",
                    description = "Activa o desactiva Bluetooth vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_mobile_data",
                    description = "Activa o desactiva datos móviles vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_nfc",
                    description = "Activa o desactiva NFC vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_low_power",
                    description = "Activa o desactiva el modo ahorro de energía vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_stay_awake",
                    description = "Mantiene la pantalla encendida mientras carga vía Shizuku.",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para normal")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_airplane_mode",
                    description = "Activa o desactiva modo avión vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "battery_whitelist",
                    description = "Excluye un paquete de usuario de restricciones Doze vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
            array.put(
                toolSchema(
                    name = "set_standby_bucket",
                    description = "Ajusta el bucket de reposo de batería de una app de usuario vía Shizuku (requiere confirmación).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("bucket", propString("active, working_set, frequent, rare o restricted")),
                    required = listOf("package", "bucket")
                )
            )
        }
        if (ConsentCategory.APPS_PACKAGES.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "launch_app",
                    description = "Abre una aplicación instalada por su nombre de paquete exacto.",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
            array.put(
                toolSchema(
                    name = "stop_app",
                    description = "Detiene forzadamente una aplicación de usuario no protegida vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
            array.put(
                toolSchema(
                    name = "kill_background_app",
                    description = "Libera procesos en segundo plano de una app no protegida (am kill) vía Shizuku.",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
            array.put(
                toolSchema(
                    name = "set_app_enabled",
                    description = "Habilita o deshabilita una app de usuario vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("enabled", propBool("true para habilitar, false para deshabilitar")),
                    required = listOf("package", "enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "get_app_info",
                    description = "Consulta metadatos de versión e instalación de un paquete vía Shizuku.",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
        }
        if (ConsentCategory.DIAGNOSTICS_CAPTURE.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "get_foreground_app",
                    description = "Devuelve el paquete actualmente visible en primer plano vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "get_battery_info",
                    description = "Consulta nivel, temperatura, voltaje, carga y salud de batería mediante dumpsys battery vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "get_system_telemetry",
                    description = "Obtiene memoria RAM libre/total, espacio en almacenamiento /data y estado térmico vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "list_running_tasks",
                    description = "Lista las aplicaciones recientes no sensibles activas vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "get_ui_dump",
                    description = "Inspecciona la jerarquía visible actual de pantalla (uiautomator dump) y devuelve elementos interactivos con coordenadas centrales (x, y).",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "capture_screen_meta",
                    description = "Verifica una captura de pantalla puntual vía Shizuku sobre apps no sensibles y devuelve su tamaño y estado.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
        }
        if (ConsentCategory.UI_INPUT.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "input_tap",
                    description = "Ejecuta un toque en coordenadas (x, y) sobre aplicaciones no sensibles vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("x", propInt("Coordenada X"))
                        .put("y", propInt("Coordenada Y")),
                    required = listOf("x", "y")
                )
            )
            array.put(
                toolSchema(
                    name = "input_swipe",
                    description = "Desliza entre (x1, y1) y (x2, y2) sobre aplicaciones no sensibles vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("x1", propInt("Inicio X"))
                        .put("y1", propInt("Inicio Y"))
                        .put("x2", propInt("Fin X"))
                        .put("y2", propInt("Fin Y"))
                        .put("duration_ms", propInt("Duración en ms entre 80 y 1500")),
                    required = listOf("x1", "y1", "x2", "y2")
                )
            )
            array.put(
                toolSchema(
                    name = "input_keyevent",
                    description = "Envía un código de tecla numérico válido vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject().put("code", propInt("Código keyevent entre 1 y 300")),
                    required = listOf("code")
                )
            )
            array.put(
                toolSchema(
                    name = "input_text",
                    description = "Escribe texto ASCII simple en el campo enfocado vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject().put("text", propString("Texto ASCII de máximo 120 caracteres")),
                    required = listOf("text")
                )
            )
            array.put(
                toolSchema(
                    name = "type_text_smart",
                    description = "Escribe rápido como humano en el campo enfocado preservando acentos y ñ (smart=portapapeles+pegar instantáneo, human_keys=ráfagas ASCII).",
                    properties = JSONObject()
                        .put("text", propString("Texto completo a escribir"))
                        .put("mode", propString("smart o human_keys")),
                    required = listOf("text")
                )
            )
            array.put(
                toolSchema(
                    name = "press_nav_key",
                    description = "Ejecuta una tecla o acción rápida del sistema vía Shizuku (home, back, recents, enter, backspace, tab, paste, lock, wake, notifications, quick_settings).",
                    properties = JSONObject().put("action", propString("home, back, recents, enter, backspace, tab, paste, lock, wake, notifications o quick_settings")),
                    required = listOf("action")
                )
            )
        }
        if (ConsentCategory.APP_PERMISSIONS.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "grant_permission",
                    description = "Otorga un permiso en tiempo de ejecución a una app no financiera vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("permission", propString("Permiso android.permission.NOMBRE")),
                    required = listOf("package", "permission")
                )
            )
            array.put(
                toolSchema(
                    name = "revoke_permission",
                    description = "Revoca un permiso en tiempo de ejecución de una app no financiera vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("permission", propString("Permiso android.permission.NOMBRE")),
                    required = listOf("package", "permission")
                )
            )
            array.put(
                toolSchema(
                    name = "set_appops",
                    description = "Configura una operación AppOps en una app no financiera vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("op", propString("Nombre AppOps en MAYÚSCULAS"))
                        .put("mode", propString("allow, deny, default o ignore")),
                    required = listOf("package", "op", "mode")
                )
            )
            array.put(
                toolSchema(
                    name = "get_app_permissions",
                    description = "Audita permisos concedidos y denegados de un paquete vía Shizuku.",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
        }
        return array
    }

    private fun toolSchema(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject {
        return JSONObject()
            .put("type", "function")
            .put(
                "function",
                JSONObject()
                    .put("name", name)
                    .put("description", description)
                    .put(
                        "parameters",
                        JSONObject()
                            .put("type", "object")
                            .put("properties", properties)
                            .put("required", JSONArray(required))
                    )
            )
    }

    private fun propString(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun propInt(desc: String) = JSONObject().put("type", "integer").put("description", desc)
    private fun propBool(desc: String) = JSONObject().put("type", "boolean").put("description", desc)
}
