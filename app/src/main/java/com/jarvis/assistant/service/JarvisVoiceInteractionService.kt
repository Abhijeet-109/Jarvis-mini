package com.jarvis.assistant.service

import android.service.voice.VoiceInteractionService
import android.util.Log

/**
 * Allows J.A.R.V.I.S to be optionally selected as Android's default digital assistant
 * for improved background survival, headset trigger support, and lock-screen assist.
 * The app remains fully functional even if not selected.
 */
class JarvisVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        Log.d(TAG, "JarvisVoiceInteractionService ready")
    }

    override fun onShutdown() {
        Log.d(TAG, "JarvisVoiceInteractionService shutdown")
        super.onShutdown()
    }

    private companion object {
        const val TAG = "JarvisAssist"
    }
}
