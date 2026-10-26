package com.example.eta.domain

import com.example.eta.domain.model.Category
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Priority
import com.example.eta.domain.planning.TierState
import com.example.eta.domain.planning.priorityTier
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriorityGateTest {

    private val now = Instant.parse("2026-09-01T08:00:00Z")

    private fun todo(name: String, priority: Priority) = Item.newTodo(
        name = name,
        category = Category.FOKUS,
        priority = priority,
        targetDate = LocalDate(2026, 9, 10),
        estimatedDuration = 1.hours,
        now = now,
    )

    @Test
    fun `nothing to offer yields an empty tier`() {
        val tier = priorityTier(emptyList())
        assertNull(tier.priority)
        assertTrue(tier.items.isEmpty())
        assertEquals(0, tier.lockedBelow)
        assertTrue(tier.overview.isEmpty())
    }

    @Test
    fun `only the highest outstanding priority is offered`() {
        val candidates = listOf(
            todo("später", Priority.WANT),
            todo("dringend", Priority.URGENT_MUST),
            todo("muss", Priority.MUST),
        )
        val tier = priorityTier(candidates)

        assertEquals(Priority.URGENT_MUST, tier.priority)
        assertEquals(listOf("dringend"), tier.items.map { it.name })
        assertEquals(2, tier.lockedBelow)
    }

    @Test
    fun `everything of one priority is offered at once`() {
        val candidates = listOf(
            todo("a", Priority.MUST),
            todo("b", Priority.MUST),
            todo("c", Priority.WANT),
        )
        val tier = priorityTier(candidates)
        assertEquals(setOf("a", "b"), tier.items.map { it.name }.toSet())
    }

    @Test
    fun `the next tier unlocks once the one above is gone`() {
        // Placing the urgent one takes it out of the candidates entirely.
        val tier = priorityTier(listOf(todo("muss", Priority.MUST), todo("später", Priority.WANT)))
        assertEquals(Priority.MUST, tier.priority)
        assertEquals(1, tier.lockedBelow)
    }

    @Test
    fun `skipping a tier by hand reveals the next one`() {
        val candidates = listOf(
            todo("dringend", Priority.URGENT_MUST),
            todo("muss", Priority.MUST),
            todo("später", Priority.WANT),
        )
        assertEquals(Priority.MUST, priorityTier(candidates, skippedTiers = setOf(Priority.URGENT_MUST)).priority)
        assertEquals(
            Priority.WANT,
            priorityTier(candidates, skippedTiers = setOf(Priority.URGENT_MUST, Priority.MUST)).priority,
        )
    }

    @Test
    fun `skipping past the last tier stays on the last tier`() {
        val candidates = listOf(todo("a", Priority.MUST), todo("b", Priority.WANT))
        val tier = priorityTier(candidates, skippedTiers = setOf(Priority.MUST, Priority.WANT))

        assertEquals(Priority.WANT, tier.priority)
        assertEquals(0, tier.lockedBelow)
    }

    @Test
    fun `items without a priority come last`() {
        val bare = Item.newQuickTodo("noch unklar", now)
        val tier = priorityTier(listOf(bare, todo("später", Priority.WANT)))

        assertEquals(Priority.WANT, tier.priority)
        assertEquals(Priority.WANT, priorityTier(listOf(bare, todo("x", Priority.WANT))).priority)
        assertNull(priorityTier(listOf(bare)).priority)
    }

    @Test
    fun `a tier of which nothing fits the day is passed by itself`() {
        val candidates = listOf(
            todo("zu lang", Priority.URGENT_MUST),
            todo("passt", Priority.MUST),
            todo("später", Priority.WANT),
        )
        val tier = priorityTier(candidates, fits = { it.name != "zu lang" })

        assertEquals(Priority.MUST, tier.priority)
        assertEquals(1, tier.passedAbove)
        assertEquals(1, tier.lockedBelow)
    }

    @Test
    fun `a tier holds as long as one of its cards still fits`() {
        val candidates = listOf(
            todo("zu lang", Priority.URGENT_MUST),
            todo("kurz", Priority.URGENT_MUST),
            todo("muss", Priority.MUST),
        )
        val tier = priorityTier(candidates, fits = { it.name != "zu lang" })

        assertEquals(Priority.URGENT_MUST, tier.priority)
        assertEquals(0, tier.passedAbove)
        // The whole tier is offered; the card that does not fit refuses its own drop.
        assertEquals(2, tier.items.size)
    }

    @Test
    fun `when nothing fits anywhere the top tier is offered as before`() {
        val candidates = listOf(todo("a", Priority.MUST), todo("b", Priority.WANT))
        val tier = priorityTier(candidates, fits = { false })

        assertEquals(Priority.MUST, tier.priority)
        assertEquals(0, tier.passedAbove)
    }

    @Test
    fun `a tier skip by hand counts from the tier that was reached`() {
        val candidates = listOf(
            todo("zu lang", Priority.URGENT_MUST),
            todo("muss", Priority.MUST),
            todo("später", Priority.WANT),
        )
        val tier = priorityTier(
            candidates,
            skippedTiers = setOf(Priority.MUST),
            fits = { it.name != "zu lang" },
        )

        assertEquals(Priority.WANT, tier.priority)
    }

    @Test
    fun `skipping one card keeps its tier while others remain`() {
        val a = todo("a", Priority.MUST)
        val b = todo("b", Priority.MUST)
        val c = todo("c", Priority.WANT)
        val tier = priorityTier(listOf(a, b, c), skippedItems = setOf(a.id))

        assertEquals(Priority.MUST, tier.priority)
        assertEquals(listOf("b"), tier.items.map { it.name })
        assertEquals(1, tier.lockedBelow)
    }

    @Test
    fun `skipping every card of a tier opens the next tier by itself`() {
        val a = todo("a", Priority.MUST)
        val b = todo("b", Priority.MUST)
        val c = todo("c", Priority.WANT)
        val tier = priorityTier(listOf(a, b, c), skippedItems = setOf(a.id, b.id))

        assertEquals(Priority.WANT, tier.priority)
        assertEquals(listOf("c"), tier.items.map { it.name })
        assertEquals(0, tier.lockedBelow)
    }

    @Test
    fun `a skipped card stays skipped when the fits answer changes`() {
        val a = todo("a", Priority.MUST)
        val b = todo("b", Priority.MUST)
        val c = todo("c", Priority.WANT)
        val candidates = listOf(a, b, c)

        // b no longer fits the day: MUST is passed by itself, and the skipped a
        // does not come back to hold the tier open.
        val passed = priorityTier(candidates, skippedItems = setOf(a.id), fits = { it.name != "b" })
        assertEquals(Priority.WANT, passed.priority)
        assertEquals(1, passed.passedAbove)
        val mustRow = passed.overview.single { it.priority == Priority.MUST }
        assertEquals(1, mustRow.skipped)
        assertEquals(1, mustRow.open)
        assertEquals(TierState.PASSED_NO_FIT, mustRow.state)

        // Once b fits again, MUST is offered with b alone; a stays out.
        val back = priorityTier(candidates, skippedItems = setOf(a.id))
        assertEquals(Priority.MUST, back.priority)
        assertEquals(listOf("b"), back.items.map { it.name })
    }

    @Test
    fun `the overview names every priority in order with counts and state`() {
        val x = todo("x", Priority.URGENT_MUST)
        val y = todo("y", Priority.MUST)
        val z = todo("z", Priority.MUST)
        val tier = priorityTier(listOf(x, y, z), skippedItems = setOf(y.id))

        assertEquals(
            listOf(Priority.URGENT_MUST, Priority.MUST, Priority.URGENT_WANT, Priority.WANT),
            tier.overview.map { it.priority },
        )
        val byPriority = tier.overview.associateBy { it.priority }
        assertEquals(TierState.CURRENT, byPriority.getValue(Priority.URGENT_MUST).state)
        assertEquals(1, byPriority.getValue(Priority.MUST).open)
        assertEquals(1, byPriority.getValue(Priority.MUST).skipped)
        assertEquals(TierState.LOCKED, byPriority.getValue(Priority.MUST).state)
        assertEquals(TierState.EMPTY, byPriority.getValue(Priority.URGENT_WANT).state)
        assertEquals(TierState.EMPTY, byPriority.getValue(Priority.WANT).state)
    }

    @Test
    fun `a tier passed by hand is shown as skipped and the one reached as current`() {
        val a = todo("a", Priority.URGENT_MUST)
        val b = todo("b", Priority.MUST)
        val byPriority = priorityTier(listOf(a, b), skippedTiers = setOf(Priority.URGENT_MUST))
            .overview.associateBy { it.priority }

        assertEquals(TierState.SKIPPED_TIER, byPriority.getValue(Priority.URGENT_MUST).state)
        assertEquals(TierState.CURRENT, byPriority.getValue(Priority.MUST).state)
    }

    @Test
    fun `when every card is skipped nothing is on offer and each tier says so`() {
        val a = todo("a", Priority.MUST)
        val b = todo("b", Priority.WANT)
        val tier = priorityTier(listOf(a, b), skippedItems = setOf(a.id, b.id))

        assertNull(tier.priority)
        assertTrue(tier.items.isEmpty())
        assertEquals(0, tier.lockedBelow)
        val byPriority = tier.overview.associateBy { it.priority }
        assertEquals(TierState.SKIPPED_ITEMS, byPriority.getValue(Priority.MUST).state)
        assertEquals(TierState.SKIPPED_ITEMS, byPriority.getValue(Priority.WANT).state)
        assertEquals(TierState.EMPTY, byPriority.getValue(Priority.URGENT_MUST).state)
    }

    @Test
    fun `the no-priority tier appears in the overview only when it has cards`() {
        val bare = Item.newQuickTodo("noch unklar", now)

        assertEquals(4, priorityTier(listOf(todo("a", Priority.MUST))).overview.size)
        val withBare = priorityTier(listOf(bare, todo("a", Priority.MUST))).overview
        assertEquals(5, withBare.size)
        assertNull(withBare.last().priority)
        assertEquals(1, withBare.last().open)
    }

    @Test
    fun `clearing the skips brings every card back`() {
        val a = todo("a", Priority.MUST)
        val b = todo("b", Priority.MUST)
        val candidates = listOf(a, b)

        assertEquals(listOf("b"), priorityTier(candidates, skippedItems = setOf(a.id)).items.map { it.name })
        assertEquals(setOf("a", "b"), priorityTier(candidates).items.map { it.name }.toSet())
    }
}
