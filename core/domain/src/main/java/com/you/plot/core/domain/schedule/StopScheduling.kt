package com.you.plot.core.domain.schedule

import kotlin.math.roundToInt

/** The kinds of stop the schedule generator asks about. Names are derived from the kind, never from a map location. */
enum class StopKind { BREAKFAST, LUNCH, PITSTOP }

/** How the user described *when* to stop. */
enum class StopTrigger { KM, TIME }

/**
 * One stop as entered in the schedule generator.
 *
 * @param value   kilometres from the start of the day when [trigger] is [StopTrigger.KM],
 *                or minutes after the start of the day when it is [StopTrigger.TIME].
 * @param durationMin how long the stop takes.
 */
data class StopSpec(
    val kind: StopKind,
    val trigger: StopTrigger,
    val value: Double,
    val durationMin: Int,
)

/**
 * A [StopSpec] with both the km and the time worked out.
 *
 * @param minutesFromStart wall-clock minutes after the day's start at which the stop *begins*
 *                         (so it already includes the duration of every earlier stop).
 */
data class ResolvedStop(
    val name: String,
    val kind: StopKind,
    val distKm: Double,
    val minutesFromStart: Double,
    val durationMin: Int,
)

/** Names used for generated events. Anchors (begin / end of day) are not movable in the schedule editor. */
object ScheduleNames {
    const val BEGIN = "Begin activity"
    const val END_PREFIX = "End of activity"
    const val BREAKFAST = "Breakfast"
    const val LUNCH = "Lunch"
    const val PITSTOP_PREFIX = "Pitstop"

    fun end(day: Int) = "$END_PREFIX — Day $day"
    fun pitstop(n: Int) = "$PITSTOP_PREFIX $n"

    fun isAnchor(name: String) = name == BEGIN || name.startsWith(END_PREFIX)

    private val pitstopRegex = Regex("^$PITSTOP_PREFIX \\d+$")

    /** True for any event the generator itself would create (so templates don't duplicate them). */
    fun isGenerated(name: String) =
        isAnchor(name) || name == BREAKFAST || name == LUNCH || pitstopRegex.matches(name)
}

/**
 * Rough distance of a stop ignoring the time spent at earlier stops. Used to sort stops and to
 * validate a single stop before the full schedule is known.
 */
fun StopSpec.approxKm(speedKmh: Double): Double = when (trigger) {
    StopTrigger.KM -> value
    StopTrigger.TIME -> value / 60.0 * speedKmh.coerceAtLeast(1.0)
}

/** Null when the stop fits inside a day of [dayDistKm]; otherwise a short message for the user. */
fun StopSpec.validate(speedKmh: Double, dayDistKm: Double): String? {
    if (value <= 0.0) return "Enter a value greater than 0"
    val km = approxKm(speedKmh)
    return if (km >= dayDistKm)
        "That is about ${"%.1f".format(km)} km, but a day is only ${"%.1f".format(dayDistKm)} km"
    else null
}

/**
 * Works out the missing half (km or time) of every stop and puts them in order.
 *
 *  - KM stops: time = riding time for that distance + the time spent at all earlier stops.
 *  - TIME stops: km = distance ridden in (time - time spent at earlier stops).
 *
 * Stops that would land at or beyond the end of the day are dropped. Pitstops are numbered in
 * the order they actually occur, so "Pitstop 1" is always the first one on the road.
 */
fun resolveStops(
    stops: List<StopSpec>,
    speedKmh: Double,
    dayDistKm: Double,
): List<ResolvedStop> {
    val speed = speedKmh.coerceAtLeast(1.0)

    // Order by approximate riding time; exact times depend on earlier stops, so they're computed below.
    val ordered = stops
        .filter { it.value > 0.0 }
        .sortedBy {
            when (it.trigger) {
                StopTrigger.KM -> it.value / speed * 60.0
                StopTrigger.TIME -> it.value
            }
        }

    val result = mutableListOf<ResolvedStop>()
    var stoppedMinutes = 0.0
    var lastKm = 0.0
    var pitstopNumber = 0

    for (spec in ordered) {
        val rawKm = when (spec.trigger) {
            StopTrigger.KM -> spec.value
            StopTrigger.TIME -> (spec.value - stoppedMinutes).coerceAtLeast(0.0) / 60.0 * speed
        }
        val km = rawKm.coerceAtLeast(lastKm)
        if (km >= dayDistKm) continue

        val name = when (spec.kind) {
            StopKind.BREAKFAST -> ScheduleNames.BREAKFAST
            StopKind.LUNCH -> ScheduleNames.LUNCH
            StopKind.PITSTOP -> ScheduleNames.pitstop(++pitstopNumber)
        }
        result += ResolvedStop(
            name = name,
            kind = spec.kind,
            distKm = km,
            minutesFromStart = km / speed * 60.0 + stoppedMinutes,
            durationMin = spec.durationMin,
        )
        stoppedMinutes += spec.durationMin
        lastKm = km
    }
    return result
}

/** Total wall-clock minutes for one day: riding time plus every stop. */
fun dayDurationMinutes(dayDistKm: Double, speedKmh: Double, stops: List<ResolvedStop>): Double =
    dayDistKm / speedKmh.coerceAtLeast(1.0) * 60.0 + stops.sumOf { it.durationMin }

/** "1h 25m", "45m" */
fun formatMinutes(minutes: Double): String {
    val total = minutes.roundToInt().coerceAtLeast(0)
    val h = total / 60
    val m = total % 60
    return when {
        h == 0 -> "${m}m"
        m == 0 -> "${h}h"
        else -> "${h}h ${m}m"
    }
}
