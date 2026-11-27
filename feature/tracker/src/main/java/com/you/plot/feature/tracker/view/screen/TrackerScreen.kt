package com.you.plot.feature.tracker.view.screen

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.core.ui.action.AppTopBar
import com.you.plot.feature.tracker.utils.vibrate
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.view.components.FullScreenStopReminder
import com.you.plot.feature.tracker.view.components.TrackerActivePane
import com.you.plot.feature.tracker.view.components.TrackerPermissionDialogs
import com.you.plot.feature.tracker.view.components.TrackerReadyPane
import com.you.plot.feature.tracker.view.components.WaypointBottomSheet
import com.you.plot.feature.tracker.viewmodel.TrackerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerScreen(
    viewModel: TrackerViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    val fineLocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> viewModel.onLocationPermissionResult(granted) }

    LaunchedEffect(Unit) {
        fineLocationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        viewModel.onLocationServicesResult(context.isLocationOn())
    }

    LaunchedEffect(state.showFullScreenStopReminder) {
        if (state.showFullScreenStopReminder) vibrate(context)
    }

    if (state.showFullScreenStopReminder && state.pendingStopWaypoint != null) {
        FullScreenStopReminder(
            waypoint = state.pendingStopWaypoint!!,
            onStop = viewModel::onStopAcknowledged,
            onIgnore = viewModel::onStopIgnored,
        )
        return
    }

    state.error?.let {
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            title = { Text(stringResource(R.string.tracker_error_title)) },
            text = { Text(it) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearError() }) {
                    Text(stringResource(R.string.tracker_ok))
                }
            },
        )
    }

    TrackerPermissionDialogs(
        showRationale = state.showPermissionRationale,
        locationServicesEnabled = state.locationServicesEnabled,
        locationPermissionGranted = state.locationPermissionGranted,
        onDismissRationale = viewModel::dismissPermissionRationale,
        fineLocationLauncher = fineLocationLauncher,
        context = context,
    )

    val sheetState = rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded)
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        sheetPeekHeight = 160.dp,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.tracker_activity_title),
                onNavIconClick = onBack,
            )
        },
        sheetContent = {
            WaypointBottomSheet(
                waypoints = state.activity?.waypointProgress ?: emptyList(),
            )
        },
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier
                .fillMaxSize()
                .padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@BottomSheetScaffold
        }

        val activity = state.activity
        if (activity == null) {
            TrackerReadyPane(
                allPermissionsGranted = state.allPermissionsGranted,
                onStart = viewModel::startActivity,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
        } else {
            TrackerActivePane(
                activity = activity,
                nextEta = state.nextUnreachedWaypoint?.estimatedArrival,
                doneEta = state.estimatedCompletion,
                onPause = viewModel::pauseActivity,
                onResume = viewModel::resumeActivity,
                onFinish = viewModel::completeActivity,
                beacon = state.beacon,
                isBeaconActionLoading = state.isBeaconActionLoading,
                onCreateBeacon = viewModel::createBeacon,
                onSetBeaconState = viewModel::setBeaconState,
                onEndBeacon = viewModel::endBeacon,
                onShareBeacon = { shareUrl ->
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = SHARE_CONTENT_TYPE
                        putExtra(
                            Intent.EXTRA_TEXT,
                            context.getString(R.string.beacon_share_message, shareUrl),
                        )
                    }
                    context.startActivity(
                        Intent.createChooser(shareIntent, context.getString(R.string.beacon_share_chooser)),
                    )
                },
                beaconChatMessages = state.beaconChatMessages,
                isBeaconChatLoading = state.isBeaconChatLoading,
                beaconChatError = state.beaconChatError,
                onRefreshBeaconChat = viewModel::refreshBeaconChat,
                onSendBeaconChatMessage = viewModel::sendBeaconChatMessage,
                onModerateBeaconChat = viewModel::moderateBeaconChat,
                onSetBeaconChatMode = viewModel::setBeaconChatMode,
                modifier = Modifier.padding(padding),
            )
        }
    }
}

private const val SHARE_CONTENT_TYPE = "text/plain"

private fun Context.isLocationOn(): Boolean {
    val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
}
