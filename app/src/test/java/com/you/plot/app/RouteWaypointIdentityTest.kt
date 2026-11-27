package com.you.plot.app

import com.you.plot.core.common.entity.LatLng
import com.you.plot.core.database.converter.withStableProgressWaypointIds
import com.you.plot.core.database.converter.withStableWaypointIds
import com.you.plot.core.domain.entity.Waypoint
import com.you.plot.core.domain.entity.WaypointProgress
import org.junit.Assert.assertEquals
import org.junit.Test

// Covers stable route-local waypoint identities for routes and restored activities.
class RouteWaypointIdentityTest {
    // Repairs legacy route waypoints whose serialized IDs all defaulted to zero.
    @Test
    fun routeWaypointsUseUniqueOrderBasedIds() {
        val routeId = 42L
        val waypoints = listOf(waypoint(0), waypoint(1), waypoint(2))

        val normalized = waypoints.withStableWaypointIds(routeId)

        assertEquals(listOf(0L, 1L, 2L), normalized.map { waypoint -> waypoint.id })
        assertEquals(listOf(routeId, routeId, routeId), normalized.map { waypoint -> waypoint.routeId })
    }

    // Repairs persisted activity progress before tracker stop and ETA operations use its IDs.
    @Test
    fun restoredProgressUsesStableRouteOrderIds() {
        val routeId = 73L
        val progress = listOf(0, 1).map { orderIndex ->
            WaypointProgress(
                waypoint = waypoint(orderIndex),
                plannedArrival = 1_000L,
                estimatedArrival = 1_000L,
                distRemaining = 2.0,
            )
        }

        val normalized = progress.withStableProgressWaypointIds(routeId)

        assertEquals(listOf(0L, 1L), normalized.map { item -> item.waypoint.id })
        assertEquals(listOf(routeId, routeId), normalized.map { item -> item.waypoint.routeId })
    }

    private fun waypoint(orderIndex: Int) = Waypoint(
        routeId = 0L,
        name = "Waypoint $orderIndex",
        position = LatLng(orderIndex.toDouble(), 0.0),
        orderIndex = orderIndex,
    )
}
