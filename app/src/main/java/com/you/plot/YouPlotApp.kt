package com.you.plot

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.you.plot.app.cleanup.TrashCleanupWorker
import com.you.plot.app.privacy.SentryLocationScrubber
import dagger.hilt.android.HiltAndroidApp
import io.sentry.android.core.SentryAndroid
import javax.inject.Inject

@HiltAndroidApp
class YouPlotApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        SentryAndroid.init(this) { options ->
            options.setBeforeSend { event, _ -> SentryLocationScrubber.scrub(event) }
        }
        TrashCleanupWorker.schedule(this)
    }
}
