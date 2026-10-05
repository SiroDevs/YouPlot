package com.you.plot.core.domain.schedule

import com.you.plot.core.domain.entity.Event
import kotlin.math.abs

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 3_600_000.0

/** Chronological order within a day. Ties fall back to [Event.orderIndex] so swaps of equal times still stick. */
val eventOrder: Comparator<Event> = compareBy<Event>({ it.dayNumber }, { it.plannedTime }, { it.orderIndex })

private fun clampKm(km: Double, lo: Double, hi: Double?): Double =
    km.coerceIn(lo, maxOf(lo, hi ?: Double.MAX_VALUE))

/** The fields the quick-edit dialog can change. */
data class EventEdit(
    val name: String,
    val plannedTime: Long,
    val distCovered: Double,
    val durationMin: Int,
)

/**
 * Applies a quick edit to one event and keeps the rest of that day consistent.
 *
 *  - Change only the km  -> the time is recalculated from the previous event and the average speed.
 *  - Change only the time -> the km is recalculated the same way.
 *  - Change both          -> both are taken as entered.
 *  - Any change to when the event ends (time or stop duration) shifts every later event of that
 *    day by the same amount, so a longer lunch pushes the afternoon back.
 *
 * The event can't start before the previous one ends, and its km stays between its neighbours'.
 * Events on other days are returned untouched.
 */
fun applyEventEdit(
    events: List<Event>,
    eventId: Long,
    edit: EventEdit,
    speedKmh: Double,
): List<Event> {
    val original = events.firstOrNull { it.id == eventId } ?: return events
    val speed = speedKmh.coerceAtLeast(1.0)

    val day = events.filter { it.dayNumber == original.dayNumber }.sortedWith(eventOrder)
    val pos = day.indexOfFirst { it.id == eventId }
    val prev = day.getOrNull(pos - 1)
    val next = day.getOrNull(pos + 1)
    val prevEnd = prev?.let { it.plannedTime + it.duration * MINUTE_MS }

    val timeChanged = edit.plannedTime != original.plannedTime
    val kmChanged = abs(edit.distCovered - original.distCovered) > 0.005

    var km = edit.distCovered.coerceAtLeast(0.0)
    var time = edit.plannedTime

    when {
        kmChanged && !timeChanged && prev != null && prevEnd != null -> {
            km = clampKm(km, prev.distCovered, next?.distCovered)
            time = prevEnd + ((km - prev.distCovered) / speed * HOUR_MS).toLong()
        }
        timeChanged && !kmChanged && prev != null && prevEnd != null -> {
            time = maxOf(time, prevEnd)
            km = clampKm(prev.distCovered + (time - prevEnd) / HOUR_MS * speed, prev.distCovered, next?.distCovered)
        }
        else -> {
            if (prevEnd != null) time = maxOf(time, prevEnd)
            if (prev != null) km = maxOf(km, prev.distCovered)
            if (next != null) km = minOf(km, next.distCovered)
        }
    }

    val duration = edit.durationMin.coerceAtLeast(0)
    val oldEnd = original.plannedTime + original.duration * MINUTE_MS
    val newEnd = time + duration * MINUTE_MS
    val shift = newEnd - oldEnd
    val laterIds = day.drop(pos + 1).map { it.id }.toSet()

    return events.map { e ->
        when {
            e.id == eventId -> e.copy(
                name = edit.name.trim().ifBlank { original.name },
                plannedTime = time,
                distCovered = km,
                duration = duration,
            )
            e.id in laterIds && shift != 0L -> e.copy(plannedTime = e.plannedTime + shift)
            else -> e
        }
    }
}

/**
 * Whether the event at [index] of [dayEvents] (already in [eventOrder]) may be dragged.
 * Begin / end of day are anchors and stay where they are.
 */
fun canMoveEvent(dayEvents: List<Event>, index: Int): Boolean =
    dayEvents.getOrNull(index)?.let { !ScheduleNames.isAnchor(it.name) } ?: false

/**
 * Moves the event at [from] to position [to] within one day.
 *
 * The *slots* of the day (time, km and order position) stay where they are and the events slide
 * between them, so moving Lunch above Pitstop 1 gives Lunch the earlier slot and Pitstop 1 the
 * later one. Nothing moves if an anchor (begin / end of day) sits in the way.
 *
 * Call [resolveDayOverlaps] once the drag finishes; it is kept separate so that dragging back and
 * forth never accumulates time drift.
 */
fun moveEventInDay(events: List<Event>, day: Int, from: Int, to: Int): List<Event> {
    if (from == to) return events
    val dayEvents = events.filter { it.dayNumber == day }.sortedWith(eventOrder)
    if (from !in dayEvents.indices || to !in dayEvents.indices) return events
    val lo = minOf(from, to)
    val hi = maxOf(from, to)
    if ((lo..hi).any { ScheduleNames.isAnchor(dayEvents[it].name) }) return events

    val reordered = dayEvents.toMutableList().apply { add(to, removeAt(from)) }
    val slotted = reordered.mapIndexed { i, e ->
        val slot = dayEvents[i]
        e.copy(plannedTime = slot.plannedTime, distCovered = slot.distCovered, orderIndex = slot.orderIndex)
    }.associateBy { it.id }

    return events.map { slotted[it.id] ?: it }
}

/** Pushes events later where a longer stop now runs into the next event. Never moves anything earlier. */
fun resolveDayOverlaps(events: List<Event>, day: Int): List<Event> {
    val dayEvents = events.filter { it.dayNumber == day }.sortedWith(eventOrder)
    var earliestNext = Long.MIN_VALUE
    val fixed = HashMap<Long, Event>()
    for (e in dayEvents) {
        val t = maxOf(e.plannedTime, earliestNext)
        fixed[e.id] = if (t != e.plannedTime) e.copy(plannedTime = t) else e
        earliestNext = t + e.duration * MINUTE_MS
    }
    return events.map { fixed[it.id] ?: it }
}
