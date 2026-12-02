package com.you.plot.feature.tracker.view.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.BeaconMediaItem
import com.you.plot.feature.tracker.R
import com.you.plot.feature.tracker.utils.TrackerBeaconUiState
import java.time.Instant
import java.util.Date

// Shows owner photo upload and deletion controls.
@Composable
fun BeaconOwnerGalleryControls(
    beacon: TrackerBeaconUiState,
    media: List<BeaconMediaItem>,
    isLoading: Boolean,
    isUploading: Boolean,
    isVisibilityUpdating: Boolean,
    error: String?,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: (String) -> Unit,
    onSetVisibility: (Boolean) -> Unit,
) {
    var deleteId by remember { mutableStateOf<String?>(null) }
    val galleryVisibilityLabel = stringResource(R.string.beacon_gallery_visibility)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(3.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.beacon_gallery_title), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.beacon_gallery_visibility), Modifier.weight(1f))
                Switch(
                    checked = beacon.galleryEnabled,
                    onCheckedChange = onSetVisibility,
                    enabled = beacon.status != "ended" && !isVisibilityUpdating,
                    modifier = Modifier.semantics {
                        contentDescription = galleryVisibilityLabel
                    },
                )
            }
            if (beacon.status != "ended") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickPhoto, enabled = !isUploading) {
                        Text(stringResource(R.string.beacon_gallery_choose_photo))
                    }
                    Button(onClick = onTakePhoto, enabled = !isUploading) {
                        Text(stringResource(R.string.beacon_gallery_take_photo))
                    }
                }
            }
            if (isUploading) Text(stringResource(R.string.beacon_gallery_uploading), style = MaterialTheme.typography.bodySmall)
            if (isLoading && media.isEmpty()) BeaconGallerySkeleton()
            if (error != null) {
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRefresh) { Text(stringResource(R.string.beacon_gallery_retry)) }
            }
            media.take(MAX_OWNER_PHOTOS).forEach { photo ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(photo.caption ?: stringResource(R.string.beacon_gallery_photo))
                        Text(formatPhotoDate(photo.createdAt), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { deleteId = photo.id }) {
                        Text(stringResource(R.string.beacon_gallery_delete))
                    }
                }
            }
            if (!isLoading && media.isEmpty() && error == null) {
                Text(stringResource(R.string.beacon_gallery_empty), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.beacon_gallery_delete_title)) },
            text = { Text(stringResource(R.string.beacon_gallery_delete_message)) },
            confirmButton = {
                TextButton(onClick = { onDelete(id); deleteId = null }) {
                    Text(stringResource(R.string.beacon_gallery_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteId = null }) {
                    Text(stringResource(R.string.beacon_gallery_cancel))
                }
            },
        )
    }
}

@Composable
private fun BeaconGallerySkeleton() {
    val alpha by rememberInfiniteTransition(label = "gallery-loading")
        .animateFloat(0.25f, 0.7f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "gallery-skeleton")
    repeat(2) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(124.dp).height(10.dp).alpha(alpha)
                .background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(3.dp)))
            Box(Modifier.fillMaxWidth(0.7f).height(12.dp).alpha(alpha)
                .background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(3.dp)))
        }
    }
}

private fun formatPhotoDate(value: String): String = runCatching {
    java.text.DateFormat.getDateTimeInstance().format(Date.from(Instant.parse(value)))
}.getOrDefault(value)

private const val MAX_OWNER_PHOTOS = 10
