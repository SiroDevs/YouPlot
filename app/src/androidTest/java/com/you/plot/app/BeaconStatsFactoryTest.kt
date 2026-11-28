package com.you.plot.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.common.entity.SportType
import com.you.plot.core.data.impls.PlanRepoImpl
import com.you.plot.core.database.AppDatabase
import com.you.plot.core.database.model.EventEntity
import com.you.plot.core.database.model.PlanEntity
import com.you.plot.core.database.model.RouteEntity
import com.you.plot.core.domain.entity.ActivityActivity
import com.you.plot.core.domain.schedule.ScheduleNames
import com.you.plot.feature.tracker.service.BeaconStatsFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

// Verifies that viewer progress follows the activity's scheduled plan day.
@RunWith(AndroidJUnit4::class)
class BeaconStatsFactoryTest {
    @Test
    fun reportsCurrentPlanDayAndTotalDays() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val routeId = database.routeDao().insertRoute(RouteEntity(
            name = "Test route", description = "", sportType = SportType.RUNNING,
            startLat = 0.0, startLng = 0.0, endLat = 0.0, endLng = 0.0,
            waypoints = "[]", elevationPoints = "[]", totalDist = 10.0,
            elevationGain = 0.0, elevationLoss = 0.0, isRoundTrip = false, createdAt = 1L,
        ))
        val planStart = 1_700_000_000_000L
        val planId = database.planDao().insertPlan(PlanEntity(
            routeId = routeId, name = "Test plan", description = "", startDate = planStart,
            numberOfDays = 4, avgSpeed = 5.0, avgDailyDist = 2.5, createdAt = 1L,
        ))
        database.eventDao().insertEvents(listOf(
            beginEvent(planId, 1, planStart),
            beginEvent(planId, 2, planStart + DAY_INTERVAL_MS),
            beginEvent(planId, 3, planStart + DAY_INTERVAL_MS * 2),
        ))
        val factory = BeaconStatsFactory(PlanRepoImpl(database.planDao(), database.eventDao()))

        val stats = factory.create(ActivityActivity(
            planId = planId,
            routeId = routeId,
            startedAt = planStart + DAY_INTERVAL_MS + 1_000L,
            distCovered = 3.5,
        ))

        assertEquals(2, stats.planDay)
        assertEquals(4, stats.planDays)
        database.close()
    }

    private fun beginEvent(planId: Long, day: Int, plannedTime: Long) = EventEntity(
        planId = planId, dayNumber = day, name = ScheduleNames.BEGIN, waypointId = null,
        plannedTime = plannedTime, duration = 0, distCovered = 0.0, orderIndex = 0,
    )
}

private const val DAY_INTERVAL_MS = 24 * 60 * 60 * 1000L
