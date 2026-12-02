package com.you.plot.feature.dashboard.view.components

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.you.plot.core.domain.entity.BeaconDashboardItem
import com.you.plot.core.domain.entity.Route
import com.you.plot.feature.dashboard.R
import com.you.plot.core.ui.beacon.BeaconRetentionDialog
import java.text.DateFormat
import java.util.Date

// Shows current and past beacon links with owner actions.
@Composable
fun DashboardBeaconSection(
    items: List<BeaconDashboardItem>,
    routesById: Map<Long, Route>,
    actionActivityId: Long?,
    actionFailed: Boolean,
    onStop: (Long, Int) -> Unit,
    onDelete: (Long) -> Unit,
    onDismissError: () -> Unit,
) {
    var deleteTarget by remember { mutableStateOf<BeaconDashboardItem?>(null) }
    var retentionTarget by remember { mutableStateOf<BeaconDashboardItem?>(null) }
    val now = System.currentTimeMillis()
    val activeItems = items.filter { it.expiresAtMillis > now && it.beaconStatus in ACTIVE_BEACON_STATUSES }
    val pastItems = items.filterNot { it in activeItems }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (activeItems.isNotEmpty()) {
            DashboardSectionHeader(title = stringResource(R.string.dashboard_beacons_live))
            activeItems.forEach { item ->
                DashboardBeaconCard(
                    item = item,
                    routeName = routesById[item.routeId]?.name,
                    statusLabel = beaconStatusLabel(item, now),
                    isBusy = actionActivityId != null,
                    onStop = { retentionTarget = item },
                    onDelete = null,
                )
            }
        }
        if (pastItems.isNotEmpty()) {
            DashboardSectionHeader(title = stringResource(R.string.dashboard_beacons_past))
            pastItems.forEach { item ->
                DashboardBeaconCard(
                    item = item,
                    routeName = routesById[item.routeId]?.name,
                    statusLabel = beaconStatusLabel(item, now),
                    isBusy = actionActivityId != null,
                    onStop = null,
                    onDelete = { deleteTarget = item },
                )
            }
        }
        if (actionFailed) {
            Row {
                Text(
                    stringResource(R.string.dashboard_beacon_action_failed),
                    Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onDismissError) { Text(stringResource(R.string.dashboard_dismiss)) }
            }
        }
    }

    deleteTarget?.let { item ->
        AlertDialog(
            shape = RoundedCornerShape(3.dp),
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.dashboard_beacon_delete_title)) },
            text = { Text(stringResource(R.string.dashboard_beacon_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = { deleteTarget = null; onDelete(item.activityId) },
                    enabled = actionActivityId == null,
                ) { Text(stringResource(R.string.dashboard_beacon_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.dashboard_cancel))
                }
            },
        )
    }

    retentionTarget?.let { item ->
        BeaconRetentionDialog(
            onDismiss = { retentionTarget = null },
            onSelect = { retentionHours ->
                retentionTarget = null
                onStop(item.activityId, retentionHours)
            },
        )
    }
}

// Displays one beacon link and the safe actions available for its state.
@Composable
private fun DashboardBeaconCard(
    item: BeaconDashboardItem,
    routeName: String?,
    statusLabel: Int,
    isBusy: Boolean,
    onStop: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    var copied by rememberSaveable(item.activityId) { mutableStateOf(false) }
    val shareUrl = item.shareUrl?.takeIf { it.isShareableBeaconUrl() }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(3.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(routeName ?: stringResource(R.string.dashboard_beacon_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(
                    R.string.dashboard_beacon_date_status,
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.startedAtMillis ?: item.createdAtMillis)),
                    stringResource(statusLabel),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                shareUrl ?: stringResource(R.string.dashboard_beacon_link_unavailable),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        shareUrl?.let { url ->
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(context.getString(R.string.dashboard_beacon_title), url),
                            )
                            copied = true
                        }
                    },
                    enabled = shareUrl != null && !isBusy,
                ) {
                    Text(stringResource(if (copied) R.string.dashboard_beacon_copied else R.string.dashboard_beacon_copy))
                }
                onStop?.let { stop ->
                    OutlinedButton(onClick = stop, enabled = !isBusy) {
                        Text(stringResource(R.string.dashboard_beacon_stop_sharing))
                    }
                }
                onDelete?.let { delete ->
                    OutlinedButton(onClick = delete, enabled = !isBusy) {
                        Text(stringResource(R.string.dashboard_beacon_delete))
                    }
                }
            }
        }
    }
}

// Resolves whether an owner row is still live or has reached its expiry.
private fun beaconStatusLabel(item: BeaconDashboardItem, now: Long): Int = when {
    item.expiresAtMillis <= now -> R.string.dashboard_beacon_expired
    item.beaconStatus == "live" -> R.string.dashboard_beacon_status_live
    item.beaconStatus == "paused" -> R.string.dashboard_beacon_status_paused
    else -> R.string.dashboard_beacon_status_ended
}

private val ACTIVE_BEACON_STATUSES = setOf("live", "paused")
private val SHARE_SLUG_PATTERN = Regex("^[A-Za-z0-9_-]{22}$")

// Accepts only the public beacon URL shape before copying stored link data.
private fun String.isShareableBeaconUrl(): Boolean = runCatching {
    val uri = Uri.parse(this)
    val slug = uri.pathSegments.getOrNull(1)
    uri.host != null && uri.userInfo == null &&
        (uri.scheme == "https" || uri.scheme == "http" && uri.host == "localhost") &&
        uri.pathSegments.size == 2 && uri.pathSegments.first() == "b" &&
        slug != null && SHARE_SLUG_PATTERN.matches(slug) && uri.query == null && uri.fragment == null
}.getOrDefault(false)
