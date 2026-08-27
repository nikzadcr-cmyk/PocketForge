package com.pocketforge.app

import android.app.Application
import com.pocketforge.app.core.crash.CrashReporter
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PocketForgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Capture any uncaught exception to a local report file (spec §40) so the
        // exact stack trace can be copied/shared from the app on ANY device.
        CrashReporter.install(this)
        // Ensure workspace root exists early.
        java.io.File(filesDir, "workspace").mkdirs()
    }

    override fun onTerminate() {
        // Kill all shell sessions when the process actually terminates.
        super.onTerminate()
    }
}
