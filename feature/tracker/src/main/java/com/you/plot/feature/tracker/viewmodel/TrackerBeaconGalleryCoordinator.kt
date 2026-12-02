package com.you.plot.feature.tracker.viewmodel

import android.content.Context
import android.net.Uri
import com.you.plot.core.domain.repos.BeaconMediaRepo
import com.you.plot.core.domain.usecase.tracker.SetBeaconGalleryVisibilityUseCase
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.utils.BeaconPhotoProcessor
import com.you.plot.feature.tracker.utils.TrackerUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

sealed interface TrackerBeaconGalleryEvent {
    data object Refresh : TrackerBeaconGalleryEvent
    data class Upload(val uri: Uri, val deleteAfterUpload: Boolean = false) : TrackerBeaconGalleryEvent
    data class Delete(val mediaId: String) : TrackerBeaconGalleryEvent
    data class SetVisibility(val enabled: Boolean) : TrackerBeaconGalleryEvent
}

// Handles photo compression, upload progress, and owner gallery actions.
class TrackerBeaconGalleryCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val mediaRepo: BeaconMediaRepo,
    private val setGalleryVisibility: SetBeaconGalleryVisibilityUseCase,
) {
    fun observe(activityId: Long, scope: CoroutineScope, state: MutableStateFlow<TrackerUiState>) {
        scope.launch { refresh(activityId, state) }
    }

    fun handle(
        activityId: Long,
        event: TrackerBeaconGalleryEvent,
        scope: CoroutineScope,
        state: MutableStateFlow<TrackerUiState>,
    ) = scope.launch {
        when (event) {
            TrackerBeaconGalleryEvent.Refresh -> refresh(activityId, state)
            is TrackerBeaconGalleryEvent.Upload -> upload(activityId, event, state)
            is TrackerBeaconGalleryEvent.Delete -> delete(activityId, event.mediaId, state)
            is TrackerBeaconGalleryEvent.SetVisibility -> setVisibility(activityId, event.enabled, state)
        }
    }

    private suspend fun refresh(activityId: Long, state: MutableStateFlow<TrackerUiState>) {
        state.update { it.copy(isBeaconMediaLoading = true, beaconMediaError = null) }
        runCatching { mediaRepo.getMedia(activityId) }
            .onSuccess { media -> state.update { it.copy(beaconMedia = media, isBeaconMediaLoading = false) } }
            .onFailure { updateError(state) }
    }

    private suspend fun upload(
        activityId: Long,
        event: TrackerBeaconGalleryEvent.Upload,
        state: MutableStateFlow<TrackerUiState>,
    ) {
        state.update { it.copy(isBeaconMediaUploading = true, beaconMediaError = null) }
        try {
            val photo = BeaconPhotoProcessor.process(context, event.uri)
            val item = mediaRepo.upload(activityId, photo)
            state.update { current -> current.copy(beaconMedia = (listOf(item) + current.beaconMedia).take(50)) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            updateError(state)
        } finally {
            if (event.deleteAfterUpload) runCatching { context.contentResolver.delete(event.uri, null, null) }
            state.update { it.copy(isBeaconMediaUploading = false) }
        }
    }

    private suspend fun delete(activityId: Long, mediaId: String, state: MutableStateFlow<TrackerUiState>) {
        runAction(state) {
            mediaRepo.delete(activityId, mediaId)
            state.update { current -> current.copy(beaconMedia = current.beaconMedia.filterNot { it.id == mediaId }) }
        }
    }

    // Updates the backend before Room changes the switch state.
    private suspend fun setVisibility(activityId: Long, enabled: Boolean, state: MutableStateFlow<TrackerUiState>) {
        state.update { it.copy(isBeaconGalleryVisibilityUpdating = true, beaconMediaError = null) }
        try {
            setGalleryVisibility(activityId, enabled)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            updateError(state)
        } finally {
            state.update { it.copy(isBeaconGalleryVisibilityUpdating = false) }
        }
    }

    private suspend fun runAction(state: MutableStateFlow<TrackerUiState>, action: suspend () -> Unit) {
        state.update { it.copy(beaconMediaError = null) }
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            updateError(state)
        }
    }

    private fun updateError(state: MutableStateFlow<TrackerUiState>) = state.update {
        it.copy(
            isBeaconMediaLoading = false,
            beaconMediaError = context.getString(R.string.beacon_media_action_failed),
        )
    }
}
