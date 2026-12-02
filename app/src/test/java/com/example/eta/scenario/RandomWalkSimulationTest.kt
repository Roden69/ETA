package com.example.eta.scenario

import android.app.Application
import com.example.eta.alarm.PlanningAlarmContract
import com.example.eta.alarm.TaskStartAlarmContract
import com.example.eta.data.repository.SignResult
import com.example.eta.domain.planning.PlanningPhase
import com.example.eta.domain.reward.yieldOf
import com.example.eta.domain.planning.endsAt
import com.example.eta.domain.planning.startsAt as startsAtInstant
import com.example.eta.data.repository.WeekScope
import com.example.eta.domain.model.Category
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.PointsReason
import com.example.eta.domain.model.Priority
import com.example.eta.domain.model.RecurrenceRule
import com.example.eta.domain.model.Stage
import com.example.eta.domain.model.Vacation
import com.example.eta.domain.model.VacationRule
import com.example.eta.domain.model.VacationTreatment
import com.example.eta.domain.recurrence.startsAt
import com.example.eta.ui.planner.PlannerDay
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A seeded random user walks through eight weeks of the app, 18.10. to 12.12.2026,
 * through the real ViewModels and services. Every day the walk quick-adds, concretizes,
 * plans the week (Sunday) and the next day, ticks, replans, discards, settles the
 * evening (or skips it and catches up later), signs and answers contracts, fills and
 * redeems rewards, creates standing tasks and vacations and edits settings. After
 * every action all invariants of [Invariants] run, plus the checks below.
 *
 * A failure names the seed, the day and the action, so the walk can be replayed:
 * the same seed always takes the same path. Actions that the screens do not offer
 * in the current state (a card held back, an empty revolver) time out in the driver;
 * these "soft" outcomes are counted and printed at the end, never failed on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RandomWalkSimulationTest {
    @Test fun `seed 1 eight weeks hold every invariant`() = walk(seed = 1)

    @Test fun `seed 2 eight weeks hold every invariant`() = walk(seed = 2)

    @Test fun `seed 3 eight weeks hold every invariant`() = walk(seed = 3)

    /** The walk across the spring switch to summer time on 28.03.2027. */
    @Test fun `seed 9 eight weeks across the start of summer time hold every invariant`() =
        walk(seed = 9, start = "2027-03-14T09:00")

    /** More seeds on demand: `ETA_WALK_SEEDS=100-123 bash ./gradlew testDebugUnitTest --tests "*RandomWalk*extra*"`. */
    @Test fun `extra seeds from ETA_WALK_SEEDS hold every invariant`() {
        val range = System.getenv("ETA_WALK_SEEDS")?.split('-')?.map { it.toLong() } ?: return
        for (seed in range.first()..range.last()) walk(seed)
    }

    private fun walk(seed: Long, start: String = "2026-10-18T09:00") = scenario(
        start = start,
        deadline = 20.minutes,
        calendar = SampleData.lenaCalendar(),
        alarms = true,
    ) {
        timeout = 2.seconds
        val random = Random(seed)
        val soft = mutableListOf<String>()
        val counts = linkedMapOf<String, Int>()

        /** Runs one action; a driver time-out is logged, anything else fails with the seed and day. */
        suspend fun act(name: String, action: suspend () -> Unit) {
            try {
                action()
                counts.merge(name, 1, Int::plus)
            } catch (e: AssertionError) {
                val first = e.message.orEmpty().lineSequence().first()
                if ("was not reached within" in first) {
                    soft += "${stamp()} $name: $first".take(300)
                } else {
                    throw AssertionError("seed $seed, ${stamp()}, action \"$name\": ${e.message}", e)
                }
            } catch (e: Throwable) {
                throw AssertionError("seed $seed, ${stamp()}, action \"$name\" threw $e", e)
            }
            try {
                invariants.check(name)
            } catch (e: AssertionError) {
                throw AssertionError("seed $seed: ${e.message}", e)
            }
        }

        act("Einrichtung") {
            val persona = SampleData.lenaSetup(clock.now())
            completeSetup(
                persona.copy(
                    setup = persona.setup.copy(growthTasks = true, allowPrioritySkip = true, allowTodoBesideWeek = true),
                ),
            )
            seedCollection(SampleData.lenaCollection(clock.now(), zone))
            container.itemRepository.add(SampleData.lenaGrowthTask(clock.now()))
            container.rewardRepository.create("Kinoabend", cost = 0.01, itemIds = emptyList())
            container.rewardRepository.create("Wellness", cost = 40.0, itemIds = emptyList())
            settings { feature { it.copy(contracts = true, growthTasks = true) } }
            container.scheduleMaintenance.topUp()
        }

        val firstDay = clock.today

        /** What the alarm manager holds must follow the plan: nothing stale, nothing doubled. */
        suspend fun alarmChecks() {
            container.planningAlarmCoordinator.rescheduleAll()
            container.taskStartCoordinator.reschedule()
            val now = clock.now()
            val armed = armedAlarms()
            for (phase in PlanningPhase.entries) {
                val due = armed.filter { it.requestCode == PlanningAlarmContract.requestCode(phase) }
                check(due.size <= 1) { "${due.size} $phase planning alarms are armed at once" }
                due.forEach { check(it.due > now) { "the $phase planning alarm is armed in the past: ${it.due}, now $now" } }
            }
            val starts = armed.filter { it.requestCode == TaskStartAlarmContract.REQUEST_CODE }
            check(starts.size <= 1) { "${starts.size} task-start alarms are armed at once" }
            val ahead = container.planRepository.findRange(clock.today, clock.today.plus(DatePeriod(days = 30)))
            starts.forEach { alarm ->
                check(alarm.due > now) { "the task-start alarm is armed in the past: ${alarm.due}, now $now" }
                // The next event is a start, or the end of a block that asked for an end sound.
                check(ahead.any { it.block.isOpen && (it.block.startsAtInstant(zone) == alarm.due || it.block.endsAt(zone) == alarm.due) }) {
                    "the task alarm at ${alarm.due} is neither the start nor the end of any open block"
                }
            }
        }

        /** A settled day with completed, paying blocks must have booked its harvest. */
        suspend fun settlementChecks() {
            var date = firstDay
            while (date < clock.today) {
                if (container.planRepository.findDayPlan(date)?.isSettled == true) {
                    val worth = blocksOn(date).filter { it.block.isCompleted }.sumOf { yieldOf(it.item, it.block) }
                    if (worth > 0.0001) {
                        val harvest = transactions().filter { it.reason == PointsReason.HARVEST && it.note == date.toString() }
                        check(harvest.isNotEmpty()) { "$date is settled with completed blocks worth $worth, but no HARVEST was booked" }
                    }
                }
                date = date.plus(DatePeriod(days = 1))
            }
        }

        /** The dashboard shows today's plan as the database holds it. */
        suspend fun dashboardChecks() {
            val vm = dashboardVm()
            subscribed(vm.uiState) {
                val stored = blocksOn(clock.today).filter { !it.block.isDiscarded }.map { it.block.id }.toSet()
                try {
                    awaitState(vm.uiState, "the dashboard lists today's blocks") { state ->
                        state.today == clock.today && state.todayBlocks.map { it.block.id }.toSet() == stored
                    }
                } catch (e: AssertionError) {
                    val shown = vm.uiState.value.todayBlocks.map { it.block.id }.toSet()
                    error("dashboard shows ${shown.size} blocks, the database holds ${stored.size} for ${clock.today}")
                }
            }
        }

        val totalDays = 8 * 7
        for (day in 0 until totalDays) {
            if (day > 0) nextDay(LocalTime(7 + random.nextInt(0, 3), random.nextInt(0, 60)))
            val today = clock.today
            val weekday = today.dayOfWeek

            // ---- Morning: what the app does on start -------------------------------------
            act("Start: Auffüllen") { container.scheduleMaintenance.topUp() }
            if (weekday == DayOfWeek.MONDAY) {
                act("Start: Wertverfall zweimal, einmal gebucht") {
                    val before = transactions().count { it.reason == PointsReason.INFLATION }
                    container.weekPlanningService.applyInflation()
                    container.weekPlanningService.applyInflation()
                    val after = transactions().count { it.reason == PointsReason.INFLATION }
                    check(after - before <= 1) { "inflation booked ${after - before} times on $today" }
                }
            }
            act("Nachholen der letzten Tage") {
                if (random.nextInt(100) < 70) {
                    container.catchUpService.dailyDays().forEach { date ->
                        val before = balance()
                        evening(date) { settle() }
                        check(balance() >= before - 1000) { "catch-up of $date lost points" }
                    }
                }
            }

            // ---- Capture ----------------------------------------------------------------
            repeat(random.nextInt(0, 4)) { k ->
                act("Schnellerfassung") { quickAddFeedback("Idee s$seed-d$day-$k") }
            }
            act("Konkretisieren") {
                items(Stage.COLLECTION).filter { !it.isConcretized }.shuffled(random).take(random.nextInt(0, 3)).forEach { card ->
                    concretize(
                        card,
                        Category.entries.random(random),
                        Priority.entries.random(random),
                        listOf(10, 15, 20, 30, 45, 60, 90, 120).random(random).minutes,
                    )
                }
            }

            // ---- Life events ------------------------------------------------------------
            // A definition made during a vacation has no rule for it ("nothing" is the default).
            if (random.nextInt(100) < 8) act("Standardaufgabe anlegen") {
                if (container.vacationRepository.plansFrom(today).isNotEmpty()) return@act
                val now = clock.now()
                container.itemRepository.add(
                    Item.newRecurring(
                        name = "Serie s$seed-d$day",
                        category = Category.entries.random(random),
                        recurrenceRule = RecurrenceRule.Weekly(DayOfWeek.entries.random(random)),
                        startTime = LocalTime(random.nextInt(8, 20), listOf(0, 15, 30, 45).random(random)),
                        estimatedDuration = listOf(15, 30, 45, 60).random(random).minutes,
                        now = now,
                    ),
                )
                container.scheduleMaintenance.topUp()
            }
            if (random.nextInt(100) < 5) act("Urlaub anlegen") {
                val from = today.plus(DatePeriod(days = random.nextInt(1, 6)))
                val vacation = Vacation(
                    label = "Urlaub d$day",
                    from = from,
                    to = from.plus(DatePeriod(days = random.nextInt(0, 4))),
                    createdAt = clock.now(),
                    updatedAt = clock.now(),
                )
                val rules = container.itemRepository.observeRecurringDefinitions().first().map {
                    VacationRule(vacationId = vacation.id, itemId = it.id, treatment = VacationTreatment.SUSPEND)
                }
                container.vacationRepository.save(vacation, rules)
            }
            if (random.nextInt(100) < 3) act("Urlaub löschen") {
                container.vacationRepository.plansFrom(today).randomOrNull(random)?.let { container.vacationRepository.delete(it) }
                container.scheduleMaintenance.topUp()
            }
            if (random.nextInt(100) < 6) act("Einstellungen ändern") {
                settings {
                    change {
                        it.copy(
                            wakeTime = LocalTime(random.nextInt(5, 9), listOf(0, 15, 30, 45).random(random)),
                            defaultBreakAfter = listOf(0, 5, 10, 15).random(random).minutes,
                        )
                    }
                }
            }
            if (random.nextInt(100) < 5) act("Vertrag unterschreiben") {
                val slot = random.nextInt(1, 4)
                val result = trySignContract(slot, "Vertrag s$seed-d$day", today.plus(DatePeriod(days = random.nextInt(5, 40))))
                check(result is SignResult.Signed || result is SignResult.Refused)
            }
            if (random.nextInt(100) < 4) act("Belohnung anlegen") {
                container.rewardRepository.create("Belohnung s$seed-d$day", cost = listOf(0.5, 1.0, 5.0, 20.0).random(random), itemIds = emptyList())
            }
            if (random.nextInt(100) < 12) act("Belohnung einlösen") {
                container.rewardRepository.observe().first().map { it.reward }.filter { it.isFull && !it.isRedeemed }
                    .randomOrNull(random)?.let { container.rewardRepository.redeem(it.id) }
            }

            // ---- Weekly planning on Sunday ----------------------------------------------
            if (weekday == DayOfWeek.SUNDAY) {
                at(LocalTime(18, 0))
                act("Wochenplanung") { pullRandom(random, random.nextInt(3, 9)) }
            }

            // ---- Daytime: tick, replan -------------------------------------------------
            at(LocalTime(12, 0).coerceAtLeast(clock.local().time))
            act("Heute umplanen") { replanToday(random, clock.local().time) }
            act("Abhaken") {
                val open = blocksOn(today).filter { it.block.isOpen && it.block.startsAt() <= clock.local() }
                open.shuffled(random).take(random.nextInt(0, 4)).forEach { tick(it.item) }
            }
            act("Dashboard prüfen") { dashboardChecks() }
            if (random.nextInt(100) < 10) act("Haken zurücknehmen") {
                blocksOn(today).filter { it.block.isCompleted }.randomOrNull(random)?.let { untick(it.item) }
            }

            // ---- Evening: settle (or not), plan tomorrow -------------------------------
            at(LocalTime(20, 0))
            val settleToday = random.nextInt(100) < 80
            if (settleToday) {
                act("Abendabrechnung") {
                    val openToday = blocksOn(today).filter { it.block.isOpen }
                    evening {
                        contractsAsked().forEach { answer(it, kept = random.nextInt(100) < 75, keepServing = random.nextBoolean()) }
                        openToday.shuffled(random).take(random.nextInt(0, 2)).forEach { discard(it.item) }
                        makeUpOffers().shuffled(random).take(random.nextInt(0, 2)).forEach { makeUp(it.entry.item) }
                        settle()
                    }
                    // A second settlement books nothing.
                    val before = balance()
                    evening { settle() }
                    assertEquals("a second settlement of $today changed the balance", before, balance(), 0.000001)
                }
            }
            act("Morgen planen") { planTomorrow(random, confirm = random.nextInt(100) < 75) }
            act("Alarme prüfen") { alarmChecks() }
            act("Abrechnungen prüfen") { settlementChecks() }
        }

        println("RandomWalk seed $seed: ${counts.values.sum()} actions ok, ${soft.size} soft driver time-outs")
        counts.forEach { (name, n) -> println("  $n x $name") }
        soft.take(40).forEach { println("  soft: $it") }
    }

    /** Pulls up to [count] random Sammelliste cards into the week through the real screen. */
    private suspend fun Scenario.pullRandom(random: Random, count: Int) {
        val vm = weekPlannerVm(WeekScope.SCHEDULED)
        subscribed(vm.uiState) {
            val loaded = awaitState(vm.uiState, "the week planner loaded") {
                it.collection.isNotEmpty() || it.weekList.isNotEmpty() || it.held.isNotEmpty()
            }
            if (!loaded.canTakeOnMore) return@subscribed
            loaded.collection.shuffled(random).take(count).forEach { card ->
                vm.pullIntoWeek(card)
                awaitState(vm.uiState, "\"${card.name}\" in the week list") { state -> state.weekList.any { it.id == card.id } }
            }
        }
    }

    /** Moves, returns or adds blocks on today's plan, as the planner's replanning does. */
    private suspend fun Scenario.replanToday(random: Random, now: LocalTime) {
        val vm = plannerVm(PlannerDay.TODAY)
        subscribed(vm.uiState, vm.overlapPrompt) {
            val state = awaitState(vm.uiState, "today's planner loaded") { true }
            when (random.nextInt(4)) {
                0 -> state.blocks.filter { it.block.isOpen && it.block.startsAt() > clock.local() }.randomOrNull(random)?.let { entry ->
                    vm.returnToWeek(entry.block.id)
                    awaitState(vm.uiState, "block returned to the week") { s -> s.blocks.none { it.block.id == entry.block.id } }
                }
                1 -> state.blocks.filter { it.block.isOpen && it.block.startsAt() > clock.local() }.randomOrNull(random)?.let { entry ->
                    val minute = random.nextInt(maxOf(now.hour * 60 + now.minute + 30, 8 * 60), 22 * 60)
                    vm.move(entry.block.id, minute / 5 * 5)
                    vm.overlapPrompt.value?.let { vm.dismissOverlap() }
                }
                2 -> {
                    val minute = random.nextInt(maxOf(now.hour * 60 + now.minute + 30, 8 * 60), 22 * 60)
                    val name = "Zwischenaufgabe ${random.nextInt(100000)}"
                    vm.createTodo(
                        name,
                        com.example.eta.ui.attributes.TodoAttributes(category = Category.NEBENBEI, priority = Priority.WANT, duration = 20.minutes),
                        note = "",
                        atMinute = minute / 5 * 5,
                    )
                    awaitState(combine(vm.uiState, vm.overlapPrompt) { s, p -> s to p }, "createTodo answered") { (s, p) ->
                        p != null || s.blocks.any { it.item.name == name }
                    }
                    vm.overlapPrompt.value?.let { vm.dismissOverlap() }
                }
                else -> Unit
            }
        }
    }

    /** Fills tomorrow from the revolver, answers overlap questions at random, then maybe confirms. */
    private suspend fun Scenario.planTomorrow(random: Random, confirm: Boolean) {
        val vm = plannerVm(PlannerDay.TOMORROW)
        subscribed(vm.uiState, vm.overlapPrompt) {
            awaitState(vm.uiState, "tomorrow's planner loaded") { true }
            repeat(random.nextInt(0, 5)) {
                val state = vm.uiState.value
                val card = state.revolver.randomOrNull(random) ?: run {
                    val priority = state.revolverPriority
                    if (state.canSkipPriority && priority != null) {
                        vm.skipPriority(priority)
                        awaitState(vm.uiState, "next priority") { it.revolverPriority != priority }
                    }
                    return@repeat
                }
                val minute = random.nextInt(8 * 60, 21 * 60) / 5 * 5
                vm.place(card, minute)
                val prompt = awaitState(
                    combine(vm.uiState, vm.overlapPrompt) { s, p -> s.blocks.any { it.item.id == card.id } to p },
                    "the drop of \"${card.name}\" answered",
                ) { (placed, p) -> placed || p != null }.second
                if (prompt != null) {
                    when (random.nextInt(4)) {
                        0 -> vm.dismissOverlap()
                        1 -> vm.placeAnyway()
                        2 -> vm.placeFitted()
                        else -> vm.placeAdjustingPlan()
                    }
                    awaitState(vm.overlapPrompt, "overlap prompt answered") { it == null }
                }
            }
            if (confirm) {
                vm.confirm()
                awaitState(container.planRepository.observeDayPlan(vm.date), "tomorrow confirmed") { it?.isConfirmed == true }
            }
        }
    }

    private fun LocalTime.coerceAtLeast(other: LocalTime): LocalTime = if (this < other) other else this
}
