package com.alldev.sitewrapper

import android.app.Application
import androidx.work.Configuration

/**
 * Only here so WorkManager starts when it's first needed rather than with the app. The home-screen
 * widget (Glance) is the only thing that uses it, and starting it at every launch would cost the
 * page time to its first frame for nothing. The manifest turns off its automatic start.
 */
class SiteWrapperApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()
}
