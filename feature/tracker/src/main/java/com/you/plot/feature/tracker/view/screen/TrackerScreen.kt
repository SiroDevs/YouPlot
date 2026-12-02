package com.you.plot.feature.tracker.view.screen

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.you.plot.feature.tracker.view.components.TrackerPermissionGate
import com.you.plot.feature.tracker.view.components.TrackerReadyPane
import com.you.plot.feature.tracker.view.components.WaypointBottomSheet
import com.you.plot.feature.tracker.viewmodel.TrackerViewModel
import com.you.plot.feature.tracker.viewmodel.TrackerBeaconGalleryEvent
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerScreen(
    viewModel: TrackerViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val cameraPhotoUri = remember { mutableStateOf<Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.onBeaconGalleryEvent(TrackerBeaconGalleryEvent.Upload(it)) }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val uri = cameraPhotoUri.value
        if (captured && uri != null) {
            viewModel.onBeaconGalleryEvent(TrackerBeaconGalleryEvent.Upload(uri, deleteAfterUpload = true))
        } else if (uri != null) {
            context.contentResolver.delete(uri, null, null)
        }
        cameraPhotoUri.value = null
    }
    val takePhoto: () -> Unit = {
        val directory = File(context.cacheDir, "beacon-media").apply { mkdirs() }
        val file = File(directory, "${UUID.randomUUID()}.jpg")
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).also { uri ->
            cameraPhotoUri.value = uri
            cameraLauncher.launch(uri)
        }
        Unit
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

    TrackerPermissionGate(
        isLoading = state.isLoading,
        hasActiveActivity = state.activity != null,
        locationPermissionGranted = state.locationPermissionGranted,
        notificationPermissionGranted = state.notificationPermissionGranted,
        locationServicesEnabled = state.locationServicesEnabled,
        showPermissionRationale = state.showPermissionRationale,
        onLocationPermissionResult = viewModel::onLocationPermissionResult,
        onNotificationPermissionResult = viewModel::onNotificationPermissionResult,
        onLocationServicesResult = viewModel::onLocationServicesResult,
        onShowPermissionRationale = viewModel::showPermissionRationale,
        onDismissPermissionRationale = viewModel::dismissPermissionRationale,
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
                needsRuntimePermissions = !state.locationPermissionGranted || !state.notificationPermissionGranted,
                beaconSetupPreferences = state.beaconSetupPreferences,
                onSaveBeaconSetupPreferences = viewModel::saveBeaconSetupPreferences,
                onStart = viewModel::startActivity,
                onRequestPermissions = viewModel::showPermissionRationale,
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
                beaconSetupPreferences = state.beaconSetupPreferences,
                isBeaconActionLoading = state.isBeaconActionLoading,
                onSaveBeaconSetupPreferences = viewModel::saveBeaconSetupPreferences,
                onCreateBeacon = viewModel::createBeacon,
                onSetBeaconState = viewModel::setBeaconState,
                onEndBeacon = viewModel::endBeacon,
                onResetBeaconLink = viewModel::resetBeaconLink,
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
                beaconMedia = state.beaconMedia,
                isBeaconMediaLoading = state.isBeaconMediaLoading,
                isBeaconMediaUploading = state.isBeaconMediaUploading,
                isBeaconGalleryVisibilityUpdating = state.isBeaconGalleryVisibilityUpdating,
                beaconMediaError = state.beaconMediaError,
                onPickBeaconPhoto = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onTakeBeaconPhoto = takePhoto,
                onRefreshBeaconMedia = { viewModel.onBeaconGalleryEvent(TrackerBeaconGalleryEvent.Refresh) },
                onDeleteBeaconMedia = { id ->
                    viewModel.onBeaconGalleryEvent(TrackerBeaconGalleryEvent.Delete(id))
                },
                onSetBeaconGalleryVisibility = { enabled ->
                    viewModel.onBeaconGalleryEvent(TrackerBeaconGalleryEvent.SetVisibility(enabled))
                },
                needsRuntimePermissions = !state.locationPermissionGranted || !state.notificationPermissionGranted,
                onRequestPermissions = viewModel::showPermissionRationale,
                modifier = Modifier.padding(padding),
            )
        }
    }
}

private const val SHARE_CONTENT_TYPE = "text/plain"
