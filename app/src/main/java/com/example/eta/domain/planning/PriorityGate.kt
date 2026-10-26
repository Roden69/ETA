package com.example.eta.domain.planning

import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Priority

/** Where one priority stands in the planner's bar — see [TierOverview]. */
enum class TierState {
    /** On offer: the revolver shows its open cards. */
    CURRENT,

    /** Waits below the one on offer. */
    LOCKED,

    /** Above the offer, and nothing of it fits the day any more. */
    PASSED_NO_FIT,

    /** Above the offer, waved past by hand ("Stufe überspringen"). */
    SKIPPED_TIER,

    /** Cards exist, but every one of them was skipped by hand ("ToDo überspringen"). */
    SKIPPED_ITEMS,

    /** No card of this priority is in the week. */
    EMPTY,
}

/**
 * One entry of the priority bar. The bar names every priority in order, so a
 * tier that is not on offer reads as what it is — empty, passed, skipped or
 * simply still waiting — rather than as one that went missing.
 */
data class TierOverview(
    val priority: Priority?,
    /** Cards still in play: neither skipped by hand nor placed on the day. */
    val open: Int,
    /** Cards skipped by hand in this planning session. */
    val skipped: Int,
    val state: TierState,
)

/** What the revolver is currently allowed to offer, and what it is holding back. */
data class PriorityTier(
    val priority: Priority?,
    /** The open cards of the tier on offer; skipped cards are not among them. */
    val items: List<Item>,
    /** Tiers still locked below this one — what a manual unlock would reveal. */
    val lockedBelow: Int,
    /**
     * Tiers above this one that were passed **by themselves**, nothing in them
     * fitting the day any more. Said on the screen, so a tier that is suddenly
     * not on offer does not read as one that went missing.
     */
    val passedAbove: Int = 0,
    /** Every priority in descending order, with counts and state — the bar. */
    val overview: List<TierOverview> = emptyList(),
)

/**
 * The revolver offers **one priority at a time**: the highest still outstanding,
 * and nothing below it until that tier is empty.
 *
 * "Outstanding" means a tier with at least one **open** card. A card the user
 * skipped by hand ([skippedItems]) leaves the revolver for this planning session
 * but not the week; a tier whose cards are all skipped no longer holds the gate,
 * so the next tier opens by itself.
 *
 * The one way this rule can go wrong is a tier that cannot be placed — nothing
 * left in the day fits it — which would hold the whole revolver shut and hide
 * everything below. Three answers to that:
 *
 * - **[fits]** is asked of every open card, and a tier in which nothing open
 *   fits is passed by itself. That is not a way round the rule: what is passed
 *   could not have been planned anyway. A tier with even one open card that fits
 *   holds.
 * - **[skippedItems]** is the single-ToDo skip, always available: the card is
 *   taken out of the revolver, the rest of its tier stays on offer.
 * - **[skippedTiers]** is the priorities the user has waved past as a whole —
 *   "Stufe überspringen", which exists only for someone who switched on the
 *   Flexibilität setting. The caller passes nothing otherwise.
 *
 * Skipped cards and skipped tiers are kept as sets of ids and priorities, not as
 * a count, so skipping a card of a tier that was already waved past does not
 * shift the offer onto a tier nobody asked to skip.
 *
 * When nothing open fits anywhere the top open tier is offered as it always was:
 * the drop is refused with its own message, and a revolver that showed nothing
 * would only hide why.
 *
 * When every card of the week is skipped, no tier is on offer: [PriorityTier.priority]
 * is null and [PriorityTier.items] is empty. The [PriorityTier.overview] still names
 * every tier with its skipped count, and "Von vorn" brings the cards back.
 *
 * [Priority] is declared highest-first, so its natural order is the ranking.
 * Items without a priority sort last; they are what a Quick-Add becomes before
 * anyone has said how much it matters.
 */
fun priorityTier(
    candidates: List<Item>,
    skippedTiers: Set<Priority> = emptySet(),
    skippedItems: Set<String> = emptySet(),
    fits: (Item) -> Boolean = { true },
): PriorityTier {
    if (candidates.isEmpty()) return PriorityTier(null, emptyList(), lockedBelow = 0)

    val byPriority = candidates.groupBy { it.priority }
    // Every priority, highest first, so the bar always names all four; the
    // no-priority tier only when it has cards.
    val order = buildList<Priority?> {
        addAll(Priority.entries)
        if (byPriority.containsKey(null)) add(null)
    }

    fun cardsOf(priority: Priority?): List<Item> = byPriority[priority].orEmpty()
    fun isOpen(item: Item): Boolean = item.id !in skippedItems
    fun isWavedPast(priority: Priority?): Boolean = priority != null && priority in skippedTiers

    // Tiers still holding an open card, highest first. The gate runs over these only.
    val live = order.filter { priority -> cardsOf(priority).any { isOpen(it) } }

    val passed = live
        .indexOfFirst { priority -> cardsOf(priority).any { isOpen(it) && fits(it) } }
        .coerceAtLeast(0)
    // Stepping from the first fitting tier past every tier waved by hand. When
    // everything from there on was waved past, the last tier holds.
    val index = if (live.isEmpty()) {
        -1
    } else {
        (passed..live.lastIndex).firstOrNull { !isWavedPast(live[it]) } ?: live.lastIndex
    }

    val onOffer: Priority? = if (index >= 0) live[index] else null
    val items = if (index >= 0) cardsOf(onOffer).filter { isOpen(it) } else emptyList()

    val overview = order.map { priority ->
        val cards = cardsOf(priority)
        val skipped = cards.count { !isOpen(it) }
        val open = cards.size - skipped
        val state = when {
            cards.isEmpty() -> TierState.EMPTY
            open == 0 -> TierState.SKIPPED_ITEMS
            else -> {
                val position = live.indexOf(priority)
                when {
                    position == index -> TierState.CURRENT
                    position > index -> TierState.LOCKED
                    position < passed -> TierState.PASSED_NO_FIT
                    else -> TierState.SKIPPED_TIER
                }
            }
        }
        TierOverview(priority = priority, open = open, skipped = skipped, state = state)
    }

    return PriorityTier(
        priority = onOffer,
        items = items,
        lockedBelow = if (index >= 0) live.lastIndex - index else 0,
        passedAbove = passed,
        overview = overview,
    )
}
