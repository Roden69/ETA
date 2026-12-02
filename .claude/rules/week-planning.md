---
paths:
  - "app/src/**/ui/weekplanner/**"
  - "app/src/**/WeekPlanning*.kt"
---

### The weekly planning phase

`ui/weekplanner/` runs the three parts `Planungsphase.md` names, with the maths in
`domain/planning/WeekPlanning.kt` and `WeekPlanningService` doing the writing.

- **Each step keeps its scroll position** (`pageScrolls` in `WeekPlannerScreen`, one
  per `Step`): paging away and "Anpassungen vornehmen" (the timetable over the phase)
  both leave the page's composition, and would otherwise start it at the top (issue #7).
- **The week is the seven days after the planning day**, not a calendar week. The
  user chooses which weekday they plan on, so the plan covers the seven days that
  follow whenever that happens.
- **The devaluation reads "already applied" off the ledger**, not off a stored flag:
  the ledger is the record of what happened, and a second source of truth could
  disagree with it. Reopening the screen therefore cannot charge twice.
- **Free hours come from the blocks, not from the setup answers.** The two agree for
  a fresh setup, but a recurring task created afterwards only shows up in the blocks
  — a week computing its budget from `weeklySpans()` would be lying. Sleep comes out first. A weekly
  "social" lump used to come out as well; the question was dropped in step 38 and
  `weekBudget` no longer reads the stored figure.
- **`costOf` is what a ToDo really costs the week**: its duration plus the break it
  earns. `breakFor` reads the rule as two tiers — an hour earns 15 minutes, an hour
  and a half or more earns 25. **Assumption:** "pro 1.5 Stunden" could also mean 25
  minutes for *every* 1.5 hours, which would make long tasks far more expensive. The
  tier reading is the conservative one; say so if it is wrong.
- Overbooking is shown as "überbucht" rather than as negative time, and `freeMinutes`
  never goes below zero.
- **A week with no free time in it says so**, and so does a day in the planner before
  it is confirmed. Neither blocks: having none is allowed and the forfeit is even
  paid for, but it should be a decision rather than an oversight. Both read
  `ItemRole.FREE_TIME`, so they notice whatever the user did to their schedule.

This phase also owns the **Sperrliste sweep**. `sweepStaleCollectionItems` runs when
the screen opens: each card is judged by its own window (`CollectionWindows`, set on
the Sammelliste settings page), and a daily pass would only be noise. It had no caller before this.

**Mid-week top-up.** `WeekScope` distinguishes the scheduled phase (the week
starting tomorrow) from a top-up (the seven days from today). They differ only in
the range, but the range is what the free hours are counted over, so mixing them
would show hours belonging to a different week. **A top-up runs only the planning
step** — the retrospective belongs to the scheduled phase alone, since adding a ToDo
on a Wednesday is not the week turning over. `stepsFor` enforces that.

**Both the phase and the top-up can be walked out of**, and the Sammelliste can be
added to from inside them: a fresh setup has an empty Sammelliste, so the phase
would otherwise open on two empty columns with nothing to do but accept the
devaluation. Goals added here are created **already concretized**, since the
revolver only offers finished cards. The entry points sit where the absence is felt
— an **empty revolver** in the day planner, and the Wochenliste card on the Listen
tab. The old route was a secondary button behind a swipe on the dashboard, which is
why it looked as though the week could only be planned on the planning day. The
Sammelliste column here filters to `ItemType.TODO`: a bare recurring note is not a
week goal, it belongs to the standing schedule.

**The devaluation hangs on a weekday, not on a visit.** `isInflationDue` compares
the last `INFLATION` row against the most recent occurrence of the chosen weekday,
and `WeekPlanningService.applyInflation()` runs on **app start**, next to
`ScheduleMaintenance.topUp()`. Hanging it on finishing the weekly planning made it
optional: never opening the phase meant never paying. The ledger is the only record
of whether it ran, so it cannot run twice for one week whatever route reaches it —
and a due week with nothing saved writes a **zero row**, or the account would stay
"never applied" and be charged the moment it went positive. The day is
`UserSetup.inflationDay`, `null` meaning "follow the weekly planning day", since
planning on Sunday evening and devaluing on Monday morning is reasonable to want.
Because it has almost always been booked by the time anyone looks,
`inflationPreview()` reports the *last booked* figure backwards (pre-loss balance
and what came off it) rather than a forecast.

### The week list, and taking on new goals

**New goals only once the last cycle's are worked off.** `Item.weekStartedOn` stamps
a ToDo with the planning cycle it was taken on in, because the week list itself
cannot answer the question — an item leaves `Stage.WEEK` the moment it is planned
into a day, long before it is done. Goals stamped for *this* cycle never block, so a
week can still be filled in one sitting; leftovers from an earlier one do. Handing an
item back to the Sammelliste clears the stamp: giving up a commitment is allowed,
quietly carrying it forever is not.

**The gate counts `Stage.WEEK` only, not `Stage.DAY`.** What is left to work off is
what is still *lying there*: a goal planned into a day has been dealt with as far as
this question goes, and the day it sits on is what holds it now. Counting Stage.DAY
too meant a week could be planned out completely — revolver empty, nothing left to
place — and still refuse anything new, the opposite of the rule's intent. An emptied
revolver now always means the week can be filled again.


**The gate is solvable in place (issue #54b).** Open goals used to hold the whole
Sammelliste with nothing on the page that could be done about it: the column said
"Nichts verplanbar" and the goals sat unnamed in a text box, so a week that had been
planned out could not take anything new without a way out being found by accident.
The goals now sit at the **top of the Sammelliste column**, each with two actions:
**"In diese Woche übernehmen"** re-stamps `weekStartedOn` to the current cycle (an
explicit choice, never a silent carry-over; `takeUnfinishedIntoWeek`), and **"Zurück
in die Sammelliste"** is `returnToCollection`. The column opens as soon as none is left,
because `observeUnfinishedWeekGoals` is a flow. The Listen tab's notices point here.

**Swipes in the planning step (issue #61).** A card in "Diese Woche" swiped to the right
goes back to the Sammelliste through `returnToCollection`, the same call as its tap. A
card in the Sammelliste column swiped to the right asks "Löschen?" and then calls
`WeekPlannerViewModel.delete`. Both rows use `SwipeRightToAct`, which springs back when
nothing is confirmed.

**Nothing leaves the Sammelliste column without a reason.** `weekPool`
(`domain/planning/WeekPool.kt`) splits the ToDos into pullable and held, and each held
card carries its `PullBlock`: a follow-up still waiting for its predecessor, an unlock
day after the week's end ("Einplanbar ab …"), or open goals of an earlier cycle. Held
cards are listed greyed out under "Noch nicht in dieser Woche". `pullIntoWeek` checks
the same `pullBlockOf` rule, so a stale tap cannot take in what the screen would hold
back. A pull writes stage and stamp only from the screen's copy of the card: it
persists, and the Listen tab shows it straight away.

**Every ToDo in `Stage.WEEK` is concretized (issue #54b).** The revolver offers only
finished cards, so a bare one in the week could never be planned. `weekStageOf`
(`domain/planning/WeekPool.kt`) is the one rule: a card that is not `isConcretized`
lands in the Sammelliste, not the week. `ItemRepository.takeIntoWeek` and `moveTo(WEEK)`
apply it, so every path in (the weekly planning, the Listen tab, the day planner's
return, the calendar's conflict answers) is covered. The screen never offers a bare
card the week: a tap on an unfinished Sammelliste card opens the same ToDo form the
concretizing step uses (`GoalDialog` over `TodoAttributeFields`), and saving it
answers the card **and** takes it into the week in one step; cancelling leaves it where
it was. `pullIntoWeek` refuses an unfinished card as a stale-tap guard.

**Stranded cards are fixable.** A ToDo that reached `Stage.WEEK` without its answers
(earlier versions allowed it) is shown in the week column with the same dialog, which
answers it in place and keeps its stamp. `ConcretizeViewModel.pending` includes such
cards, so the concretizing step lists them too. No migration.

**The calendar page leads on.** Both phases start on the calendar, which is still the
first page (appointments before the week is filled). Its "Weiter zu deinen ToDos"
action animates the pager to the Sammelliste and says how many ToDos are ready, or —
while open goals hold everything — why, in one phrase.

**Look (branch `feat/ui-redesign-v2`):** the footer with "Zurück"/"Weiter"/"Woche steht" is a raised
sheet; "keine Freizeit vorgesehen" is an `EtaNotice`. The week tab's Aktuell/Generell switch is a
pill with the chosen half in `accentSoft`, the weekday chip on screen is filled with the hero ink,
the legend wraps into as many rows as it needs (`FlowRow`).
