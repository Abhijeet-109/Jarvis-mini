package com.jarvis.assistant

import android.app.Application
import com.jarvis.assistant.di.AppContainer

/**
 * Application entry point. Creates a single [AppContainer] instance
 * shared across the lifetime of the app process.
 */
class JarvisApp : Application() {
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        appContainer = AppContainer()
    }
}
