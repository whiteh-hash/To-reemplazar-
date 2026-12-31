package com.example.assist

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.example.MainActivity
import com.example.system.CapitainTileService

/**
 * Fallback ACTION_ASSIST trampoline for launchers/devices that invoke ASSIST via Activity intent.
 */
class CapitainAssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(CapitainVoiceInteractionService.EXTRA_FROM_HOME_ASSIST, true)
            putExtra(CapitainTileService.EXTRA_START_VOICE, true)
        }
        startActivity(launch)
        finish()
    }
}
