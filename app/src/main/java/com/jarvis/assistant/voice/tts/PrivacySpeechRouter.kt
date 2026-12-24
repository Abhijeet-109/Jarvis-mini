package com.jarvis.assistant.voice.tts

enum class SpeechEngineRoute {
    BUNDLED_VOICE_PACK,
    CACHED_LIVE_REPLY,
    LIVE_CARTESIA,
    ON_DEVICE_PIPER_PRIVATE,
}

/**
 * Pure-Kotlin speech router enforcing J.A.R.V.I.S v4's strict voice hierarchy
 * and hard privacy rule:
 *
 * 1. If text contains private data (contact names, saved addresses, call prompts)
 *    and opt-in favourite-first-name caching is NOT active -> ON_DEVICE_PIPER_PRIVATE
 *    (NEVER Cartesia!).
 * 2. Bundled Cartesia voice pack (instant, offline).
 * 3. Saved live Cartesia reply cache (instant, offline).
 * 4. Live Cartesia (cached after synthesis).
 * 5. Never Android TTS.
 */
object PrivacySpeechRouter {

    fun route(
        containsPrivateData: Boolean,
        hasBundledPackHit: Boolean,
        hasReplyCacheHit: Boolean,
        allowFavoriteFirstNameCartesia: Boolean = false,
        isFavoriteFirstNameOnly: Boolean = false,
    ): SpeechEngineRoute {
        if (containsPrivateData) {
            return if (allowFavoriteFirstNameCartesia && isFavoriteFirstNameOnly) {
                SpeechEngineRoute.LIVE_CARTESIA
            } else {
                SpeechEngineRoute.ON_DEVICE_PIPER_PRIVATE
            }
        }
        if (hasBundledPackHit) return SpeechEngineRoute.BUNDLED_VOICE_PACK
        if (hasReplyCacheHit) return SpeechEngineRoute.CACHED_LIVE_REPLY
        return SpeechEngineRoute.LIVE_CARTESIA
    }
}
