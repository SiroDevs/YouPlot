package com.you.plot.feature.plan.planner.view.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.you.plot.core.designsystem.theme.AppTheme
import com.you.plot.core.domain.schedule.StopKind
import com.you.plot.core.domain.schedule.StopSpec
import com.you.plot.core.domain.schedule.StopTrigger
import com.you.plot.core.domain.schedule.approxKm
import com.you.plot.core.domain.schedule.dayDurationMinutes
import com.you.plot.core.domain.schedule.formatMinutes
import com.you.plot.core.domain.schedule.resolveStops
import com.you.plot.core.domain.schedule.validate

private const val MAX_PITSTOPS = 8

private sealed interface Page {
    data object Breakfast : Page
    data object Lunch : Page
    data object OtherStops : Page
    data class Pitstop(val index: Int) : Page
    data object Review : Page
}

/** What the user has typed for one stop. Kept as text so half-typed numbers survive recomposition. */
private data class StopDraft(
    val kind: StopKind,
    val duration: String,
    val included: Boolean = true,
    val trigger: StopTrigger = StopTrigger.KM,
    val km: String = "",
    val hours: String = "",
    val minutes: String = "",
) {
    /** Null until both "when" and "how long" are filled in. */
    fun toSpec(): StopSpec? {
        if (!included) return null
        val value = when (trigger) {
            StopTrigger.KM -> km.toDoubleOrNull()
            StopTrigger.TIME ->
                if (hours.isBlank() && minutes.isBlank()) null
                else ((hours.toIntOrNull() ?: 0) * 60 + (minutes.toIntOrNull() ?: 0)).toDouble()
        } ?: return null
        val dur = duration.toIntOrNull() ?: return null
        return StopSpec(kind, trigger, value, dur.coerceIn(0, 480))
    }

    /** A skipped stop is always fine; an included one needs a complete, in-range answer. */
    fun isReady(speed: Double, dayDist: Double): Boolean =
        !included || (toSpec()?.let { it.validate(speed, dayDist) == null } ?: false)
}

/**
 * Small step-by-step popup that asks when the user wants to stop for breakfast, lunch and any
 * other stops, then hands the answers back as [StopSpec]s.
 *
 * Each stop is described either by distance (km) or by time after the start, plus how long the
 * stop takes. Whichever of km / time is left out is worked out from the average speed.
 */
@Composable
fun ScheduleGeneratorDialog(
    avgSpeed: Double,
    dayDistKm: Double,
    numberOfDays: Int,
    startMinuteOfDay: Int,
    onDismiss: () -> Unit,
    onGenerate: (List<StopSpec>) -> Unit,
) {
    var breakfast by remember { mutableStateOf(StopDraft(StopKind.BREAKFAST, duration = "30")) }
    var lunch by remember { mutableStateOf(StopDraft(StopKind.LUNCH, duration = "45")) }
    var pitCount by remember { mutableIntStateOf(0) }
    var pits by remember { mutableStateOf(emptyList<StopDraft>()) }
    var step by remember { mutableIntStateOf(0) }

    fun setPitCount(n: Int) {
        val count = n.coerceIn(0, MAX_PITSTOPS)
        pitCount = count
        pits = List(count) { i -> pits.getOrNull(i) ?: StopDraft(StopKind.PITSTOP, duration = "10") }
    }

    val pages = remember(pitCount) {
        buildList {
            add(Page.Breakfast); add(Page.Lunch); add(Page.OtherStops)
            repeat(pitCount) { add(Page.Pitstop(it)) }
            add(Page.Review)
        }
    }
    val page = pages[step.coerceIn(0, pages.lastIndex)]

    val currentDraft: StopDraft? = when (page) {
        Page.Breakfast -> breakfast
        Page.Lunch -> lunch
        is Page.Pitstop -> pits.getOrNull(page.index)
        else -> null
    }

    fun updateDraft(d: StopDraft) {
        when (page) {
            Page.Breakfast -> breakfast = d
            Page.Lunch -> lunch = d
            is Page.Pitstop -> pits = pits.toMutableList().also { if (page.index in it.indices) it[page.index] = d }
            else -> Unit
        }
    }

    val specs = listOfNotNull(breakfast.toSpec(), lunch.toSpec()) + pits.mapNotNull { it.toSpec() }
    val canAdvance = currentDraft?.isReady(avgSpeed, dayDistKm) ?: true
    val isLast = page == Page.Review
    val canSkip = page == Page.Breakfast || page == Page.Lunch

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(max = 620.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("Plan your stops", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Step ${step + 1} of ${pages.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(
                    progress = { (step + 1f) / pages.size },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                )

                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    when (page) {
                        Page.Breakfast -> StopPage(
                            title = "Breakfast",
                            prompt = "When do you want to stop for breakfast?",
                            draft = breakfast, speed = avgSpeed, dayDist = dayDistKm,
                            onChange = { breakfast = it },
                        )

                        Page.Lunch -> StopPage(
                            title = "Lunch",
                            prompt = "When do you want to stop for lunch?",
                            draft = lunch, speed = avgSpeed, dayDist = dayDistKm,
                            onChange = { lunch = it },
                        )

                        Page.OtherStops -> OtherStopsPage(
                            count = pitCount,
                            onCountChange = ::setPitCount,
                        )

                        is Page.Pitstop -> pits.getOrNull(page.index)?.let { draft ->
                            StopPage(
                                title = "Pitstop ${page.index + 1}",
                                prompt = "When do you want to make this stop?",
                                draft = draft, speed = avgSpeed, dayDist = dayDistKm,
                                onChange = ::updateDraft,
                                note = if (pitCount > 1) "Stops are numbered in the order they happen on the road." else null,
                            )
                        }

                        Page.Review -> ReviewPage(
                            specs = specs,
                            speed = avgSpeed,
                            dayDist = dayDistKm,
                            days = numberOfDays,
                            startMinuteOfDay = startMinuteOfDay,
                        )
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { if (step == 0) onDismiss() else step-- }) {
                        Text(if (step == 0) "Cancel" else "Back")
                    }
                    Spacer(Modifier.weight(1f))
                    if (canSkip && currentDraft?.included == true) {
                        TextButton(onClick = {
                            currentDraft?.let { updateDraft(it.copy(included = false)) }
                            step++
                        }) { Text("Skip") }
                    }
                    Button(
                        enabled = canAdvance,
                        onClick = { if (isLast) onGenerate(specs) else step++ },
                    ) { Text(if (isLast) "Generate" else "Next") }
                }
            }
        }
    }
}

// ───────────────────────────── pages ─────────────────────────────

@Composable
private fun StopPage(
    title: String,
    prompt: String,
    draft: StopDraft,
    speed: Double,
    dayDist: Double,
    onChange: (StopDraft) -> Unit,
    note: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

        if (!draft.included) {
            Text(
                "You skipped this stop.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { onChange(draft.copy(included = true)) }) { Text("Add $title") }
            return@Column
        }

        Text(prompt, style = MaterialTheme.typography.bodyMedium)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.trigger == StopTrigger.KM,
                onClick = { onChange(draft.copy(trigger = StopTrigger.KM)) },
                label = { Text("At a distance") },
            )
            FilterChip(
                selected = draft.trigger == StopTrigger.TIME,
                onClick = { onChange(draft.copy(trigger = StopTrigger.TIME)) },
                label = { Text("At a time") },
            )
        }

        when (draft.trigger) {
            StopTrigger.KM -> OutlinedTextField(
                value = draft.km,
                onValueChange = { raw ->
                    // Some locales' decimal keyboards type a comma.
                    val v = raw.replace(',', '.')
                    if (v.isDecimalInput()) onChange(draft.copy(km = v))
                },
                label = { Text("Kilometres from the start") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            StopTrigger.TIME -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.hours,
                    onValueChange = { v -> if (v.isDigitsInput(2)) onChange(draft.copy(hours = v)) },
                    label = { Text("Hours") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.minutes,
                    onValueChange = { v -> if (v.isDigitsInput(2)) onChange(draft.copy(minutes = v)) },
                    label = { Text("Minutes") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Live hint: the half the user did not enter, or what is wrong with what they did enter.
        val spec = draft.toSpec()
        val problem = spec?.validate(speed, dayDist)
        val hint = when {
            spec == null -> when (draft.trigger) {
                StopTrigger.KM -> "A day is ${"%.1f".format(dayDist)} km."
                StopTrigger.TIME -> "Time after you start moving."
            }

            problem != null -> problem
            spec.trigger == StopTrigger.KM ->
                "≈ ${formatMinutes(spec.value / speed.coerceAtLeast(1.0) * 60.0)} after you start (before other stops)"

            else -> "≈ ${"%.1f".format(spec.approxKm(speed))} km into the day (before other stops)"
        }
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider()

        Text("How long will the stop take?", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = draft.duration,
            onValueChange = { v -> if (v.isDigitsInput(3)) onChange(draft.copy(duration = v)) },
            label = { Text("Minutes") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10, 15, 30, 45, 60).forEach { m ->
                FilterChip(
                    selected = draft.duration == m.toString(),
                    onClick = { onChange(draft.copy(duration = m.toString())) },
                    label = { Text("$m") },
                )
            }
        }

        note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OtherStopsPage(count: Int, onCountChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Other stops", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Will you have any other stops?", style = MaterialTheme.typography.bodyMedium)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = count == 0,
                onClick = { onCountChange(0) },
                label = { Text("No") },
            )
            FilterChip(
                selected = count > 0,
                onClick = { if (count == 0) onCountChange(1) },
                label = { Text("Yes") },
            )
        }

        if (count > 0) {
            Text("How many?", style = MaterialTheme.typography.bodyMedium)
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                ),
            ) {
                Row(
                    Modifier.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onCountChange(count - 1) }) {
                        Icon(Icons.Default.Remove, contentDescription = "Fewer stops", modifier = Modifier.size(18.dp))
                    }
                    Text(
                        "$count",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(36.dp),
                    )
                    IconButton(onClick = { onCountChange(count + 1) }, enabled = count < MAX_PITSTOPS) {
                        Icon(Icons.Default.Add, contentDescription = "More stops", modifier = Modifier.size(18.dp))
                    }
                }
            }
            Text(
                "You'll be asked about each one next: Pitstop 1${if (count > 1) " to Pitstop $count" else ""}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReviewPage(
    specs: List<StopSpec>,
    speed: Double,
    dayDist: Double,
    days: Int,
    startMinuteOfDay: Int,
) {
    val resolved = remember(specs, speed, dayDist) { resolveStops(specs, speed, dayDist) }
    val totalMinutes = dayDurationMinutes(dayDist, speed, resolved)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Your day", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

        ReviewRow("Start", "${clock(startMinuteOfDay.toDouble())} · 0.0 km", null)
        resolved.forEach { stop ->
            ReviewRow(
                title = stop.name,
                detail = "${clock(startMinuteOfDay + stop.minutesFromStart)} · ${"%.1f".format(stop.distKm)} km",
                trailing = if (stop.durationMin > 0) "${stop.durationMin} min stop" else null,
            )
        }
        ReviewRow(
            "Finish",
            "${clock(startMinuteOfDay + totalMinutes)} · ${"%.1f".format(dayDist)} km",
            null,
        )

        if (resolved.isEmpty()) {
            Text(
                "No stops added. Each day will just have a start and a finish.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (days > 1) {
            Text(
                "These stops repeat on each of the $days days. You can still tap or drag any event afterwards.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "You can still tap or drag any event afterwards.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReviewRow(title: String, detail: String, trailing: String?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            trailing?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ───────────────────────────── helpers ─────────────────────────────

private fun String.isDecimalInput() = length <= 6 && all { it.isDigit() || it == '.' } && count { it == '.' } <= 1
private fun String.isDigitsInput(maxLen: Int) = length <= maxLen && all { it.isDigit() }

/** Minutes since midnight (may exceed 24h) as HH:mm. */
private fun clock(minutes: Double): String {
    val total = minutes.toInt().coerceAtLeast(0) % (24 * 60)
    return "%02d:%02d".format(total / 60, total % 60)
}

@Preview(showBackground = true)
@Composable
private fun ScheduleGeneratorDialogPreview() {
    AppTheme {
        ScheduleGeneratorDialog(
            avgSpeed = 18.0,
            dayDistKm = 96.0,
            numberOfDays = 5,
            startMinuteOfDay = 6 * 60,
            onDismiss = {},
            onGenerate = {},
        )
    }
}
