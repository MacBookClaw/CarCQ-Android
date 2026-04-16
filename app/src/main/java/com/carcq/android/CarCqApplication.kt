package com.carcq.android

import android.app.Application
import com.carcq.android.ui.theme.ThemePreferenceManager

/**
 * Main application class for CarCQ Android
 */
class CarCqApplication : Application() {

    companion object {
        var instance: CarCqApplication? = null
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        super.onCreate()

        // Initialize theme preference
        ThemePreferenceManager.init(this)

        // Initialize debug preference manager (persists debug toggles)
        try { com.carcq.android.ui.debug.DebugPreferenceManager.init(this) } catch (_: Exception) { }

        // Initialize mesh service preferences
        try { com.carcq.android.service.MeshServicePreferences.init(this) } catch (_: Exception) { }

        // Proactively start the foreground service to keep mesh alive
        try { com.carcq.android.service.MeshForegroundService.start(this) } catch (_: Exception) { }
    }
}