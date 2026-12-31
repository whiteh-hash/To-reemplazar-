package com.example.assist

import android.service.voice.VoiceInteractionService

class CapitainVoiceInteractionService : VoiceInteractionService() {
    companion object {
        const val EXTRA_ASSIST_PROMPT = "com.example.assist.EXTRA_ASSIST_PROMPT"
        const val EXTRA_FROM_HOME_ASSIST = "com.example.assist.EXTRA_FROM_HOME_ASSIST"
    }
}
