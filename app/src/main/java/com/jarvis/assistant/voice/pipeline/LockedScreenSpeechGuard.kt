package com.jarvis.assistant.voice.pipeline

/**
 * Prevents speaking private task or finance details aloud when the phone is locked
 * unless the user explicitly enables "Read details when locked" (default off).
 */
object LockedScreenSpeechGuard {

    const val LOCKED_SUMMARY =
        "I have your update ready, sir. Unlock your phone to hear or view the details."

    const val NETWORK_UNREACHABLE_SPEECH = "I can't reach the server, sir."

    fun speechTextForLockState(
        fullReply: String,
        isDeviceLocked: Boolean,
        allowDetailsWhenLocked: Boolean,
    ): String {
        if (isDeviceLocked && !allowDetailsWhenLocked) {
            return LOCKED_SUMMARY
        }
        return fullReply
    }
}
