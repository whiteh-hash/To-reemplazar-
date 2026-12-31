package com.example.tools

enum class RiskLevel(val label: String, val confirmationLevel: Int) {
    LOW("Bajo", 0),
    MEDIUM("Medio", 1),
    HIGH("Alto", 2)
}

enum class ConsentCategory(
    val id: String,
    val title: String,
    val risk: RiskLevel,
    val scopeSummary: String,
    val commandsCovered: String,
    val prohibited: String
) {
    SYSTEM_SETTINGS(
        id = "system_settings",
        title = "Ajustes del sistema",
        risk = RiskLevel.LOW,
        scopeSummary = "Permite leer y ajustar brillo de pantalla, volumen por canal, rotación y modo No Molestar mediante plantillas seguras.",
        commandsCovered = "settings put system/global/secure, cmd notification set_dnd, cmd media_session volume",
        prohibited = "No puede desactivar cifrado del dispositivo, modificar el bootloader ni alterar particiones de sistema."
    ),
    APPS_PACKAGES(
        id = "apps_packages",
        title = "Aplicaciones y paquetes",
        risk = RiskLevel.MEDIUM,
        scopeSummary = "Permite listar paquetes instalados, abrir aplicaciones por nombre y detener procesos de usuario no críticos.",
        commandsCovered = "cmd package resolve-activity, am start, am force-stop, pm list packages",
        prohibited = "No puede leer datos privados en /data/user/0 ni detener el launcher, ajustes o servicios bancarios."
    ),
    NETWORK_POWER(
        id = "network_power",
        title = "Red y energía",
        risk = RiskLevel.MEDIUM,
        scopeSummary = "Permite conmutar Wi-Fi y Bluetooth, añadir exclusiones de batería y ajustar el bucket de reposo de apps del usuario.",
        commandsCovered = "svc wifi, svc bluetooth_manager, dumpsys deviceidle whitelist, am set-standby-bucket",
        prohibited = "No puede interceptar tráfico cifrado, extraer contraseñas Wi-Fi ni modificar certificados de red."
    ),
    UI_INPUT(
        id = "ui_input",
        title = "Interacción de pantalla",
        risk = RiskLevel.HIGH,
        scopeSummary = "Permite enviar toques, deslizamientos, teclas y texto ASCII bajo demanda explícita en aplicaciones no sensibles.",
        commandsCovered = "input tap, input swipe, input keyevent, input text",
        prohibited = "Bloqueado permanentemente en apps bancarias, pagos, gestores de contraseñas y pantalla de bloqueo."
    ),
    DIAGNOSTICS_CAPTURE(
        id = "diagnostics_capture",
        title = "Diagnóstico y captura",
        risk = RiskLevel.MEDIUM,
        scopeSummary = "Permite consultar la aplicación en primer plano, obtener dumpsys filtrados, captura de pantalla o jerarquía UI bajo demanda.",
        commandsCovered = "dumpsys activity activities, screencap, uiautomator dump",
        prohibited = "No ejecuta capturas continuas ni envía imágenes a la nube sin acción explícita del usuario."
    ),
    APP_PERMISSIONS(
        id = "app_permissions",
        title = "Permisos y AppOps",
        risk = RiskLevel.HIGH,
        scopeSummary = "Permite otorgar o revocar permisos en tiempo de ejecución y configurar appops siempre tras confirmación biométrica o PIN.",
        commandsCovered = "pm grant, pm revoke, cmd appops set",
        prohibited = "Nunca opera sobre aplicaciones financieras ni otorga permisos de firma del sistema."
    );

    companion object {
        const val DISCLOSURE_VERSION = "2026.12.v1"
    }
}
