package com.you.plot.feature.dashboard.view.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme

// Shimmers placeholder rows that match the dashboard's local sections.
@Composable
fun DashboardLoadingSkeleton(modifier: Modifier = Modifier) {
    val shimmer by rememberInfiniteTransition(label = "dashboard-loading")
        .animateFloat(0.2f, 0.65f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "dashboard-skeleton")
    val skeletonColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(8.dp))
        SkeletonBlock(0.42f, 18.dp, skeletonColor, shimmer)
        repeat(2) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBlock(0.75f, 14.dp, skeletonColor, shimmer)
                SkeletonBlock(1f, 12.dp, skeletonColor, shimmer)
            }
        }
        SkeletonBlock(0.34f, 18.dp, skeletonColor, shimmer)
        repeat(3) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonBlock(0.28f, 72.dp, skeletonColor, shimmer)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(0.72f, 14.dp, skeletonColor, shimmer)
                    SkeletonBlock(1f, 12.dp, skeletonColor, shimmer)
                }
            }
        }
    }
}

// Draws one fading block that matches a loaded dashboard row.
@Composable
private fun SkeletonBlock(widthFraction: Float, height: androidx.compose.ui.unit.Dp, color: Color, alpha: Float) {
    Spacer(
        Modifier.fillMaxWidth(widthFraction).height(height).alpha(alpha)
            .background(color, RoundedCornerShape(3.dp)),
    )
}
