package com.you.plot.feature.tracker.view.screen

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.you.plot.core.domain.repos.BeaconLifecycleRepo
import com.you.plot.feature.tracker.R
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

// Opens the system sharesheet using a link loaded through the beacon repository.
@AndroidEntryPoint
class BeaconShareActivity : ComponentActivity() {
    @Inject lateinit var beaconLifecycleRepo: BeaconLifecycleRepo

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Loads the link only after the broadcaster taps Share in the notification.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val activityId = intent.getLongExtra(EXTRA_ACTIVITY_ID, INVALID_ACTIVITY_ID)
        if (activityId <= 0L) {
            finish()
            return
        }
        activityScope.launch {
            val shareUrl = runCatching { beaconLifecycleRepo.getCredentials(activityId)?.shareUrl }.getOrNull()
            if (shareUrl != null && shareUrl.isShareableUrl()) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = SHARE_CONTENT_TYPE
                    putExtra(Intent.EXTRA_TEXT, getString(R.string.beacon_share_message, shareUrl))
                }
                startActivity(Intent.createChooser(shareIntent, getString(R.string.beacon_share_chooser)))
            }
            finish()
        }
    }

    // Releases the short-lived storage lookup if the activity is dismissed.
    override fun onDestroy() {
        activityScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ACTIVITY_ID = "beacon_activity_id"
    }
}

// Rejects malformed or non-web share targets before passing them to another app.
private fun String.isShareableUrl(): Boolean = runCatching {
    val uri = Uri.parse(this)
    uri.host != null && (uri.scheme == "https" || uri.scheme == "http" && uri.host == "localhost")
}.getOrDefault(false)

private const val INVALID_ACTIVITY_ID = -1L
private const val SHARE_CONTENT_TYPE = "text/plain"
