package com.jarvis.assistant

import android.app.Application
import android.content.pm.ApplicationInfo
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
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        appContainer = AppContainer(
            context = this,
            isDebugBuild = isDebuggable,
        )
    }

    override fun onTerminate() {
        appContainer.release()
        super.onTerminate()
    }
}
