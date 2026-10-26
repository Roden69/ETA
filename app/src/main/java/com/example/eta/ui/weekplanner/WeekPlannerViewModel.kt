package com.example.eta.ui.weekplanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.eta.data.repository.InflationPreview
import com.example.eta.data.repository.ItemRepository
import com.example.eta.data.repository.PlanRepository
import com.example.eta.data.repository.ScheduleMaintenance
import com.example.eta.data.repository.SetupRepository
import com.example.eta.data.repository.WeekPlanningService
import com.example.eta.data.repository.AddItemResult
import com.example.eta.data.repository.WeekScope
import com.example.eta.domain.calendar.DateWindow
import com.example.eta.domain.chain.isWaitingFollowUp
import com.example.eta.domain.model.Category
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.withExtras
import com.example.eta.ui.attributes.TodoAttributes
import com.example.eta.domain.model.ItemType
import com.example.eta.domain.model.Priority
import com.example.eta.domain.model.Stage
import com.example.eta.domain.planning.WeekBudget
import com.example.eta.domain.planning.weekBudget
import com.example.eta.domain.planning.PullBlock
import com.example.eta.domain.planning.pullBlockOf
import com.example.eta.domain.planning.weekPool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** The one question the weekly evaluation field asks. */
const val WEEKLY_QUESTION = "Was soll in der kommenden Woche besser laufen?"

data class WeekPlannerUiState(
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val collection: List<Item> = emptyList(),
    val weekList: List<Item> = emptyList(),
    val budget: WeekBudget = WeekBudget(0, 0, 0),
    /**
     * Goals of an earlier cycle still lying unplanned in the week list. While any
     * remain, the week list takes on nothing new — but a goal that has been
     * planned into a day is no longer one of them, so an emptied revolver always
     * means the week can be filled again.
     */
    val unfinished: List<Item> = emptyList(),
    /**
     * ToDos a group can swallow as steps.
     *
     * Derived from the two lists this screen already reads rather than from a query
     * of its own: the week's goals and the Sammelliste's ToDos are exactly the set
     * `observeFoldCandidates` returns.
     */
    val foldable: List<Item> = emptyList(),
    /**
     * Sammelliste ToDos the week may not take on yet, each with the reason. Shown
     * greyed out instead of being left off the column.
     */
    val held: List<Pair<Item, PullBlock>> = emptyList(),
) {
    /** New goals only once what was already committed to is worked off. */
    val canTakeOnMore: Boolean get() = unfinished.isEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class WeekPlannerViewModel(
    private val weekPlanningService: WeekPlanningService,
    private val itemRepository: ItemRepository,
    planRepository: PlanRepository,
    private val scheduleMaintenance: ScheduleMaintenance,
    setupRepository: SetupRepository,
    private val scope: WeekScope = WeekScope.SCHEDULED,
    private val clock: Clock = Clock.System,
) : ViewModel() {

    /**
     * The stretch being planned, and so the stretch the free hours are counted
     * over. The scheduled phase lays out the week starting tomorrow; a mid-week
     * top-up covers the seven days from today, since that is what the user is
     * adding to. The budget is a seven-day measure (`weekBudget`); the calendar
     * step reads its own window ([calendarWindow]) up to the next planning day.
     */
    val weekStart: LocalDate = when (scope) {
        WeekScope.SCHEDULED -> weekPlanningService.weekStart()
        WeekScope.MIDWEEK -> weekPlanningService.today()
    }
    val weekEnd: LocalDate = weekPlanningService.weekEnd()
    val isMidWeek: Boolean = scope == WeekScope.MIDWEEK

    /**
     * The planning day this cycle began on. Only known once the setup is read, so
     * the gate's query hangs off a flow rather than a value captured too early —
     * reading it at construction would have asked about the wrong cycle.
     */
    private val cycleStart = MutableStateFlow(weekPlanningService.today())

    private val _calendarWindow = MutableStateFlow<DateWindow?>(null)

    /**
     * The stretch the calendar step reads for this planning: today through the day
     * before the next weekly planning day. Null until the setup has been read.
     */
    val calendarWindow: StateFlow<DateWindow?> = _calendarWindow.asStateFlow()

    init {
        viewModelScope.launch { _calendarWindow.value = weekPlanningService.calendarWindow() }
    }

    private val _inflation = MutableStateFlow<InflationPreview?>(null)
    val inflation: StateFlow<InflationPreview?> = _inflation.asStateFlow()

    private val _evaluation = MutableStateFlow("")
    val evaluation: StateFlow<String> = _evaluation.asStateFlow()

    private val _banned = MutableStateFlow<Int?>(null)
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun dismissNotice() {
        _notice.value = null
    }

    val banned: StateFlow<Int?> = _banned.asStateFlow()

    val uiState: StateFlow<WeekPlannerUiState> = combine(
        itemRepository.observeStage(Stage.COLLECTION),
        itemRepository.observeStage(Stage.WEEK),
        planRepository.observeRange(weekStart, weekEnd),
        setupRepository.observe(),
        cycleStart.flatMapLatest { itemRepository.observeUnfinishedWeekGoals(it) },
    ) { collection, weekList, blocks, setup, unfinished ->
        val pool = weekPool(collection, weekEnd, unfinished.size)
        WeekPlannerUiState(
            unfinished = unfinished,
            weekStart = weekStart,
            weekEnd = weekEnd,
            // What may be pulled now, and every held-back card with its reason — see
            // `weekPool`. Nothing is dropped from the screen without saying why.
            collection = pool.pullable,
            held = pool.held,
            weekList = weekList,
            // As `observeFoldCandidates`: a follow-up still waiting is not a card to fold yet.
            foldable = weekList + collection.filter { it.type == ItemType.TODO && !it.isWaitingFollowUp() },
            budget = weekBudget(setup, blocks, weekList),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WeekPlannerUiState(weekStart, weekEnd),
    )

    init {
        viewModelScope.launch {
            cycleStart.value = weekPlanningService.cycleStart()
            // The week being planned has to exist before its free hours can be counted.
            scheduleMaintenance.topUpUntil(weekEnd)
            _inflation.value = weekPlanningService.inflationPreview()
            // The ban is checked when the weekly planning opens, not daily: each card
            // runs on its own window, and a daily check would only add noise.
            _banned.value = weekPlanningService.sweepStaleCollectionItems().takeIf { it > 0 }
        }
    }

    /**
     * Leaving the phase, by whichever door.
     *
     * Nothing is booked here any more: the devaluation hangs off its own weekday
     * and has already happened by the time this screen opens. The exit stays a
     * single point so the screen has one story about how it is left.
     */
    fun leave(onDone: () -> Unit) {
        onDone()
    }

    fun setEvaluation(text: String) {
        _evaluation.update { text }
    }

    /**
     * Takes a Sammelliste ToDo into the week.
     *
     * The gate is the phase's own rule, so it is checked here as well as drawn on
     * screen: a tap on a card that was offered a frame ago must not take in what
     * the week may not hold — an unlock day after the week's end, or goals of an
     * earlier cycle still lying unplanned. A card without its answers is refused
     * as well: the screen asks for them first, see [concretizeGoal].
     */
    fun pullIntoWeek(item: Item) {
        if (!item.isConcretized) return
        if (pullBlockOf(item, weekEnd, uiState.value.unfinished.size) != null) return
        viewModelScope.launch { itemRepository.takeIntoWeek(item, cycleStart.value) }
    }

    /**
     * Hands an unfinished goal of an earlier cycle on to this one.
     *
     * An explicit choice, never a silent carry-over. The gate does not apply: the
     * goal is already in the week and only gets this cycle's stamp.
     */
    fun takeUnfinishedIntoWeek(item: Item) {
        if (!item.isConcretized) return
        viewModelScope.launch { itemRepository.takeIntoWeek(item, cycleStart.value) }
    }

    /**
     * Gives a card its answers from the concretize dialog and, when [intoWeek], takes
     * it into the week in the same step. Cancelling the dialog writes nothing, so the
     * card stays where it was.
     *
     * [intoWeek] with a Sammelliste card is a pull: the gate is checked before anything
     * is written, and again on the answered card, whose unlock day may now lie after the
     * week's end. Without [intoWeek] the card is already a week goal and stays one.
     */
    fun concretizeGoal(item: Item, name: String, attributes: TodoAttributes, intoWeek: Boolean) {
        val openGoals = uiState.value.unfinished.size
        if (intoWeek && item.stage == Stage.COLLECTION && pullBlockOf(item, weekEnd, openGoals) != null) return
        viewModelScope.launch {
            val now = clock.now()
            itemRepository.concretize(
                item = if (name.isNotBlank() && name != item.name) item.renamed(name.trim(), now) else item,
                category = attributes.category,
                priority = attributes.priority,
                targetDate = attributes.unlockFrom,
                estimatedDuration = attributes.duration,
                travelBefore = attributes.travelBefore,
                returnAfter = attributes.returnAfter,
                breakAfter = attributes.breakAfter,
                endSound = attributes.endSound,
                extras = attributes.extras,
                // The dialog does not show existing steps; an empty list must not wipe them.
                subtasks = attributes.subtasks.takeIf { it.isNotEmpty() },
                folded = attributes.foldedItemIds,
            )
            if (!intoWeek) return@launch
            val fresh = itemRepository.findById(item.id) ?: return@launch
            if (fresh.stage == Stage.COLLECTION && pullBlockOf(fresh, weekEnd, openGoals) != null) {
                _notice.value = "»${fresh.name}« ist jetzt ausgefüllt und bleibt in der Sammelliste: " +
                    "die Woche nimmt sie gerade nicht auf."
                return@launch
            }
            itemRepository.takeIntoWeek(fresh, cycleStart.value)
        }
    }

    /**
     * Back to the Sammelliste. [ItemRepository.moveTo] restarts the timeout clock
     * on the way in, which is what keeps a deliberately deferred ToDo safe from
     * the ban it would otherwise walk into.
     */
    fun returnToCollection(item: Item) {
        viewModelScope.launch { itemRepository.moveTo(item, Stage.COLLECTION) }
    }

    /**
     * Throws a Sammelliste ToDo away. The screen asks first; a waiting step's
     * successors are handled by [ItemRepository.delete].
     */
    fun delete(item: Item) {
        viewModelScope.launch { itemRepository.delete(item) }
    }

    val today: LocalDate get() = weekPlanningService.today()

    /**
     * A goal thought of during the planning, straight into the Sammelliste.
     *
     * Concretized on the spot: a bare note could be pulled into the week and then
     * never planned, because the revolver only offers finished cards. The
     * Sperrliste can still veto the name — that check is the whole point of it.
     */
    fun addToCollection(name: String, attributes: TodoAttributes, onDone: () -> Unit) {
        viewModelScope.launch {
            val now = clock.now()
            val result = itemRepository.add(
                Item.newTodo(
                    name = name,
                    category = attributes.category,
                    priority = attributes.priority,
                    targetDate = attributes.unlockFrom,
                    estimatedDuration = attributes.duration,
                    now = now,
                ).copy(
                    travelBefore = attributes.travelBefore,
                    returnAfter = attributes.returnAfter,
                    breakAfter = attributes.breakAfter,
                    endSound = attributes.endSound,
                ).withExtras(attributes.extras),
                subtasks = attributes.subtasks,
                folded = attributes.foldedItemIds,
                followUps = attributes.followUps,
            )
            when (result) {
                is AddItemResult.Added -> onDone()
                is AddItemResult.BlockedByLock -> {
                    val blockedName = result.lockedName ?: name
                    _notice.value = "»$blockedName« steht auf der Sperrliste. " +
                        "Die Aufgabe und ihre Folgeaufgaben wurden nicht gespeichert."
                }
            }
        }
    }

    /** Closes the phase: the retrospective, then the same exit as any other. */
    fun finish(onDone: () -> Unit) {
        viewModelScope.launch {
            weekPlanningService.recordEvaluation(WEEKLY_QUESTION, _evaluation.value)
            leave(onDone)
        }
    }
}
