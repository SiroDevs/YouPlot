package com.you.plot.core.domain.usecase.plan

import com.you.plot.core.domain.entity.ActivityPlan
import com.you.plot.core.domain.entity.Event
import com.you.plot.core.domain.repos.PlanRepo
import com.you.plot.core.domain.repos.RouteRepo
import com.you.plot.core.domain.schedule.ScheduleNames
import com.you.plot.core.domain.schedule.StopSpec
import com.you.plot.core.domain.schedule.dayDurationMinutes
import com.you.plot.core.domain.schedule.resolveStops
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetAllPlansUseCase @Inject constructor(
    private val repository: PlanRepo
) {
    operator fun invoke(): Flow<List<ActivityPlan>> = repository.getAllPlans()
}

class GetPlansByRouteUseCase @Inject constructor(
    private val repository: PlanRepo
) {
    operator fun invoke(routeId: Long): Flow<List<ActivityPlan>> =
        repository.getPlansByRouteId(routeId)
}

class GetPlanByIdUseCase @Inject constructor(
    private val repository: PlanRepo
) {
    suspend operator fun invoke(id: Long): ActivityPlan? = repository.getPlanById(id)
}

class SavePlanUseCase @Inject constructor(
    private val planRepo: PlanRepo,
    private val routeRepo: RouteRepo,
) {
    suspend operator fun invoke(plan: ActivityPlan): Long {
        require(plan.name.isNotBlank()) { "Plan name cannot be empty" }
        requireNotNull(routeRepo.getRouteById(plan.routeId)) {
            "Route ${plan.routeId} does not exist"
        }
        return planRepo.savePlan(plan)
    }
}

class DeletePlanUseCase @Inject constructor(
    private val repository: PlanRepo
) {
    /** Soft-deletes; moves the plan into the trash bin. */
    suspend operator fun invoke(id: Long) = repository.softDeletePlan(id)
}

class GetTrashedPlansUseCase @Inject constructor(private val repository: PlanRepo) {
    operator fun invoke() = repository.getTrashedPlans()
}

class GetFavoritePlansUseCase @Inject constructor(private val repository: PlanRepo) {
    operator fun invoke() = repository.getFavoritePlans()
}

class SetPlanFavoriteUseCase @Inject constructor(private val repository: PlanRepo) {
    suspend operator fun invoke(id: Long, favorite: Boolean) =
        repository.setPlanFavorite(id, favorite)
}

class RestorePlanUseCase @Inject constructor(private val repository: PlanRepo) {
    suspend operator fun invoke(id: Long) = repository.restorePlan(id)
}

class PermanentlyDeletePlanUseCase @Inject constructor(private val repository: PlanRepo) {
    suspend operator fun invoke(id: Long) = repository.deletePlan(id)
}

/**
 * Duplicates an existing plan starting from a new date; events are shifted by the
 * date delta and reparented so the caller can then edit them.
 */
class ClonePlanUseCase @Inject constructor(
    private val repository: PlanRepo,
) {
    suspend operator fun invoke(sourceId: Long, newStartDate: Long, newName: String? = null): Long? {
        val source = repository.getPlanById(sourceId) ?: return null
        val offset = newStartDate - source.startDate
        val cloned = source.copy(
            id = 0L,
            name = newName ?: "${source.name} (Copy)",
            startDate = newStartDate,
            createdAt = System.currentTimeMillis(),
            deletedAt = null,
            isFavorite = false,
            events = source.events.map {
                it.copy(id = 0L, planId = 0L, plannedTime = it.plannedTime + offset)
            },
        )
        return repository.savePlan(cloned)
    }
}

/**
 * Generates the daily schedule from route + speed parameters and the stops the user described
 * in the schedule generator (breakfast, lunch, pitstops).
 *
 * Every day gets a "Begin activity" event, the stops (named Breakfast / Lunch / Pitstop n, never
 * by map location) and an "End of activity" event. Stops repeat on each day, measured from that
 * day's start. Generated events carry temporary negative ids so the editor can tell them apart;
 * the planner resets them to 0 before saving so the database assigns real ones.
 */
class GenerateEventsUseCase @Inject constructor(
    private val routeRepo: RouteRepo,
) {
    suspend operator fun invoke(
        plan: ActivityPlan,
        stops: List<StopSpec> = emptyList(),
    ): List<Event> {
        val route = routeRepo.getRouteById(plan.routeId) ?: return emptyList()
        val events = mutableListOf<Event>()
        val distancePerDay = if (plan.avgDailyDist > 0)
            plan.avgDailyDist else route.totalDist / plan.numberOfDays
        val speed = plan.avgSpeed.coerceAtLeast(1.0)
        val resolved = resolveStops(stops, speed, distancePerDay)
        val minutesPerDay = dayDurationMinutes(distancePerDay, speed, resolved)

        var dayStart = plan.startDate
        var cumulativeDistance = 0.0
        var orderIndex = 0
        var tempId = -1L

        for (day in 1..plan.numberOfDays) {
            events += Event(
                id = tempId--,
                planId = plan.id,
                dayNumber = day,
                name = ScheduleNames.BEGIN,
                plannedTime = dayStart,
                duration = 0,
                distCovered = cumulativeDistance,
                orderIndex = orderIndex++,
            )

            resolved.forEach { stop ->
                events += Event(
                    id = tempId--,
                    planId = plan.id,
                    dayNumber = day,
                    name = stop.name,
                    plannedTime = dayStart + (stop.minutesFromStart * 60_000).toLong(),
                    duration = stop.durationMin,
                    distCovered = (cumulativeDistance + stop.distKm).coerceAtMost(route.totalDist),
                    orderIndex = orderIndex++,
                )
            }

            val dayEndMillis = dayStart + (minutesPerDay * 60_000).toLong()
            val dayEndDistance = cumulativeDistance + distancePerDay

            events += Event(
                id = tempId--,
                planId = plan.id,
                dayNumber = day,
                name = ScheduleNames.end(day),
                plannedTime = dayEndMillis,
                duration = 0,
                distCovered = dayEndDistance.coerceAtMost(route.totalDist),
                orderIndex = orderIndex++,
            )

            cumulativeDistance = dayEndDistance
            dayStart = dayEndMillis + 10 * 3_600_000L
        }
        return events
    }
}
