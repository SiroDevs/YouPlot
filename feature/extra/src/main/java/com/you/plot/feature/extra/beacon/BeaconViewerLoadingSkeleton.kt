package com.you.plot.feature.extra.beacon

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.you.plot.feature.extra.R

// Shows a pulsing structure placeholder while the embedded viewer loads.
@Composable
fun BeaconViewerLoadingSkeleton() {
    val transition = rememberInfiniteTransition(label = "beacon-viewer-loading")
    val alpha by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "beacon-viewer-skeleton-alpha",
    )
    val placeholder = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.beacon_viewer_loading), Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
        })
        SkeletonBlock(Modifier.fillMaxWidth().height(28.dp), placeholder)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(STAT_PLACEHOLDER_COUNT) {
                SkeletonBlock(Modifier.weight(1f).height(58.dp), placeholder)
            }
        }
        SkeletonBlock(Modifier.fillMaxWidth().weight(1f), placeholder)
        SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(18.dp), placeholder)
    }
}

// Draws one softly pulsing rounded placeholder block.
@Composable
private fun SkeletonBlock(modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
    Box(modifier.background(color, RoundedCornerShape(3.dp)))
}

private const val STAT_PLACEHOLDER_COUNT = 3
