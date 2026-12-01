package com.example.eta.ui.lists

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.eta.domain.model.Item
import com.example.eta.domain.planning.MINUTES_PER_DAY
import com.example.eta.domain.recurrence.RecurringGroup
import com.example.eta.domain.recurrence.RecurringTask
import com.example.eta.domain.recurrence.Rhythm
import com.example.eta.domain.recurrence.freeSpans
import com.example.eta.domain.recurrence.overlapLanes
import com.example.eta.domain.setup.WEEK
import com.example.eta.domain.model.WeekParity
import com.example.eta.ui.components.EtaButton
import com.example.eta.ui.components.EtaButtonStyle
import com.example.eta.ui.components.EtaText
import com.example.eta.ui.format.formatClock
import com.example.eta.ui.format.formatShort
import com.example.eta.ui.format.formatVeryShort
import com.example.eta.ui.format.formatWeekdays
import com.example.eta.ui.theme.EtaTheme
import com.example.eta.ui.theme.colorOf
import kotlinx.datetime.DayOfWeek

/**
 * The standing week, drawn once and named once.
 *
 * Every recurring task is **one chip**, however many days and hours it has. Tapping
 * a chip picks the task: its stretches stand out in the week below and everything
 * else steps back, and a strip under the picture says when it runs and opens it.
 * Tapping a stretch in the picture picks its task the same way; tapping bare ground
 * lets go. With nothing picked the week is shown in each task's own colour.
 *
 * This replaces a chart with seven unlabelled bars and a list that repeated every
 * task once per hour: the two had to be matched by eye, by colour, and several
 * tasks share the colour of their category. Here the match is made by touch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StandingWeek(
    tasks: List<RecurringTask>,
    booked: Map<DayOfWeek, List<IntRange>>,
    stretches: Map<DayOfWeek, List<Pair<IntRange, Item>>>,
    selected: String?,
    onSelect: (String?) -> Unit,
    /** The popup of a variant: its days and hour, ending it, a second time slot. */
    onOpen: (RecurringGroup) -> Unit,
    /** The edit view of a variant, straight away. */
    onEdit: (RecurringGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    // A task that has gone (deleted, renamed) is no longer picked.
    val picked = selected?.takeIf { name -> tasks.any { it.name == name } }
    // Not remembered: the colour of a task is read from the theme, which can change.
    val bars = stretches.mapValues { (_, spans) ->
        spans.map { (range, item) -> ChartBar(range, colorOf(item), item.name) }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(EtaTheme.spacing.md),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm),
        ) {
            tasks.forEach { task ->
                TaskChip(
                    task = task,
                    isSelected = task.name == picked,
                    onClick = { onSelect(if (task.name == picked) null else task.name) },
                    // A task with several hours is edited at its first; the others are
                    // one tap further, in the strip under the week.
                    onLongClick = { onEdit(task.variants.first().group) },
                )
            }
        }

        WeekGrid(booked = booked, bars = bars, picked = picked, onSelect = onSelect)

        val task = tasks.firstOrNull { it.name == picked }
        if (task != null) {
            TaskDetail(task = task, onOpen = onOpen)
        } else {
            EtaText(
                text = "Antippen zeigt die Aufgabe im Plan, lange drücken bearbeitet sie.",
                style = EtaTheme.typography.caption,
                color = EtaTheme.colors.textMuted,
            )
        }
    }
}

@Composable
private fun TaskChip(
    task: RecurringTask,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colour = colorOf(task.variants.first().group.representative)
    val haptics = EtaTheme.haptics
    // Through State: `pointerInput` keeps the lambdas it launched with.
    val latestClick by rememberUpdatedState(onClick)
    val latestLongClick by rememberUpdatedState(onLongClick)
    Row(
        modifier = Modifier
            .background(
                if (isSelected) EtaTheme.colors.hero else EtaTheme.colors.inset,
                EtaTheme.shapes.pill,
            )
            .pointerInput(task.name) {
                detectTapGestures(
                    onTap = { latestClick() },
                    onLongPress = {
                        haptics.confirm()
                        latestLongClick()
                    },
                )
            }
            .semantics(mergeDescendants = true) {
                this.selected = isSelected
                onLongClick(label = "Bearbeiten") { latestLongClick(); true }
            }
            .padding(horizontal = EtaTheme.spacing.md, vertical = EtaTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm),
    ) {
        Box(Modifier.size(8.dp).background(colour, CircleShape))
        EtaText(
            text = task.name,
            style = EtaTheme.typography.label,
            color = if (isSelected) EtaTheme.colors.onHero else EtaTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Where a stretch is drawn: the rectangle in the column, shared with the others of its cluster. */
private fun barRects(bars: List<ChartBar>, x: Float, columnWidth: Float, perMinute: Float, inset: Float): List<Rect> {
    if (bars.isEmpty()) return emptyList()
    val lanes = overlapLanes(bars.map { it.range })
    return bars.mapIndexed { i, bar ->
        val laneWidth = columnWidth / lanes[i].laneCount
        val left = x + lanes[i].lane * laneWidth + inset
        Rect(
            left = left,
            top = bar.range.first * perMinute,
            right = left + laneWidth - 2 * inset,
            bottom = ((bar.range.last + 1) * perMinute).coerceAtLeast(bar.range.first * perMinute + 3f),
        )
    }
}

private val HOUR_MARKS = listOf(6, 12, 18)

@Composable
private fun WeekGrid(
    booked: Map<DayOfWeek, List<IntRange>>,
    bars: Map<DayOfWeek, List<ChartBar>>,
    picked: String?,
    onSelect: (String?) -> Unit,
) {
    val bookedColor = EtaTheme.colors.border
    val freeColor = EtaTheme.colors.surface
    val accent = EtaTheme.colors.accent
    val gridColor = EtaTheme.colors.border
    val labelStyle = EtaTheme.typography.caption.copy(color = EtaTheme.colors.textMuted)
    val measurer = rememberTextMeasurer()
    val freeByDay = remember(booked) { WEEK.associateWith { freeSpans(booked[it].orEmpty()) } }
    val latestPicked by rememberUpdatedState(picked)
    val latestSelect by rememberUpdatedState(onSelect)
    val gutter = 28.dp

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = gutter, bottom = EtaTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            WEEK.forEach { day ->
                EtaText(
                    text = day.formatVeryShort(),
                    style = EtaTheme.typography.caption,
                    color = EtaTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .semantics { contentDescription = "Wochenplan der wiederkehrenden Aufgaben" }
                .pointerInput(bars) {
                    detectTapGestures { tap ->
                        val gutterPx = gutter.toPx()
                        val gap = 4.dp.toPx()
                        val columnWidth = (size.width - gutterPx - gap * (WEEK.size - 1)) / WEEK.size
                        val perMinute = size.height.toFloat() / MINUTES_PER_DAY
                        var hit: String? = null
                        WEEK.forEachIndexed { index, day ->
                            val x = gutterPx + index * (columnWidth + gap)
                            val rects = barRects(bars[day].orEmpty(), x, columnWidth, perMinute, 0.5.dp.toPx())
                            rects.forEachIndexed { i, rect ->
                                // A little give around a thin stretch, or a quarter hour is untappable.
                                if (rect.inflate(6.dp.toPx()).contains(tap)) hit = bars[day]!![i].label
                            }
                        }
                        // The same stretch again lets go, like the chip.
                        latestSelect(hit.takeIf { it != latestPicked })
                    }
                },
        ) {
            val gutterPx = gutter.toPx()
            val gap = 4.dp.toPx()
            val columnWidth = (size.width - gutterPx - gap * (WEEK.size - 1)) / WEEK.size
            val perMinute = size.height / MINUTES_PER_DAY
            val corner = CornerRadius(3.dp.toPx())

            fun block(rect: Rect, color: Color) = drawRoundRect(
                color = color,
                topLeft = rect.topLeft,
                size = Size(rect.width, rect.height),
                cornerRadius = corner,
            )

            WEEK.forEachIndexed { index, day ->
                val x = gutterPx + index * (columnWidth + gap)
                block(Rect(x, 0f, x + columnWidth, size.height), bookedColor)
                freeByDay.getValue(day).forEach {
                    block(Rect(x, it.first * perMinute, x + columnWidth, (it.last + 1) * perMinute), freeColor)
                }
            }

            // Where the hours are: three marks are enough to read a time off by.
            HOUR_MARKS.forEach { hour ->
                val y = hour * 60 * perMinute
                drawLine(gridColor, Offset(gutterPx, y), Offset(size.width, y), strokeWidth = 1.dp.toPx(), alpha = 0.6f)
                val label = measurer.measure("%02d".format(hour), labelStyle)
                drawText(label, topLeft = Offset(0f, y - label.size.height / 2f))
            }

            WEEK.forEachIndexed { index, day ->
                val x = gutterPx + index * (columnWidth + gap)
                val dayBars = bars[day].orEmpty()
                val rects = barRects(dayBars, x, columnWidth, perMinute, 0.5.dp.toPx())
                // The others first, so the picked task is never covered by one of them.
                dayBars.forEachIndexed { i, bar ->
                    if (picked == null) block(rects[i], bar.color)
                    else if (bar.label != picked) block(rects[i], bar.color.copy(alpha = 0.28f))
                }
                dayBars.forEachIndexed { i, bar ->
                    if (picked != null && bar.label == picked) block(rects[i], accent)
                }
            }
        }
    }
}

@Composable
private fun TaskDetail(task: RecurringTask, onOpen: (RecurringGroup) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // The wash of the colour the picked task is drawn in above, so strip and
            // stretches read as one thing; and not the tone of the button inside it.
            .background(EtaTheme.colors.accentSoft, EtaTheme.shapes.medium)
            .padding(EtaTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm),
    ) {
        EtaText(text = task.name, style = EtaTheme.typography.heading)
        task.variants.forEach { variant ->
            val group by rememberUpdatedState(variant.group)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EtaTheme.spacing.md),
            ) {
                Column(Modifier.weight(1f)) {
                    EtaText(
                        text = formatWeekdays(variant.weekdays),
                        style = EtaTheme.typography.bodyStrong,
                    )
                    rhythmLabel(variant.group.rhythm)?.let {
                        EtaText(
                            text = it,
                            style = EtaTheme.typography.caption,
                            color = EtaTheme.colors.textMuted,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    EtaText(text = variant.startTime.formatClock(), style = EtaTheme.typography.bodyStrong)
                    variant.duration?.let {
                        EtaText(
                            text = it.formatShort(),
                            style = EtaTheme.typography.caption,
                            color = EtaTheme.colors.textSecondary,
                        )
                    }
                }
                EtaButton(
                    text = "Öffnen",
                    style = EtaButtonStyle.Secondary,
                    compact = true,
                    onClick = { onOpen(group) },
                )
            }
        }
    }
}

/** How often, when it is not simply every week. */
private fun rhythmLabel(rhythm: Rhythm): String? = when (rhythm) {
    Rhythm.Weekly -> null
    is Rhythm.Biweekly -> if (rhythm.parity == WeekParity.EVEN) "gerade KW" else "ungerade KW"
    is Rhythm.Monthly -> "${rhythm.weekOfMonth}. im Monat"
    is Rhythm.EveryWeeks -> "alle ${rhythm.weeks} Wochen"
}
