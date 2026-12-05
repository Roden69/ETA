---
paths:
  - "app/src/**/domain/streak/**"
  - "app/src/**/ui/reevaluation/**"
  - "app/src/**/CatchUpService.kt"
  - "app/src/**/PlanningPhaseService.kt"
---

### The streak, and what keeps a day honest

Three layers hold the daily phase together: **the alarm** rings every five minutes
until the phase is done, **`PhaseBox`** on the dashboard says what is still owed so
a dismissed notification does not leave the day untracked, and **the streak**
(`domain/streak/Streak.kt`) counts consecutive settled days.

`streakOf` measures from **yesterday** while today is still unsettled: a day being
lived has not been skipped, and a streak that read zero every morning would say
nothing. Miss an evening and the run is gone; there is no partial credit, and that
consequence is the mechanic rather than a side effect of one.

**"Done" means both halves.** `PlanningPhaseService.isCompleted(DAILY)` requires
today to be *settled* and tomorrow *confirmed* — `DayPlan` carries `settledAt`
beside `confirmedAt` for exactly this. Reading one as the other let a day be planned
ahead at lunchtime and then never settled: the alarm went quiet and the harvest
vanished without a word.

**Only one missed evening can be made up.** Yesterday (`DAILY_CATCH_UP_DAYS = 1`) is
offered on the dashboard as "Tagesabschluss vom … nachholen" and settled by the
ordinary reevaluation, one tap: a missed evening is the most common way the rhythm
breaks, so its repair is not hidden. It can be skipped with "Überspringen", which
leaves it unsettled. Two evenings missed in a row cannot both be repaired: the older
one stays unsettled, is never offered again and books nothing, so the streak starts
over (it is derived from the settled days). `CatchUpService.dailyDays()` selects the
day with the pure rule `unsettledDays` (`domain/reevaluation/CatchUp.kt`).
A caught-up evening (`ReevaluationUiState.catchUp`, the date before today) asks no
contracts and pays none: a contract is checked on its evening, and a late answer must
not pay it or move `lastCheckedOn` back. Its journal gets the note "Nachgeholt".

`ReevaluationService.settle` serializes settlement calls and checks the persisted
`DayPlan.isSettled` marker before writing points, contract verdicts, rewards or
growth. Reopening a completed date or closing it from two screens does not book
it twice; the ViewModel's click guard is only the first line of protection.

The earlier phrase route for older days (`TECHNISCHE SCHWIERIGKEITEN`, "Offene Tage" in
the settings tab) is gone: an evening older than yesterday cannot be made up.

**"Ausrangieren" ends the whole standing task** (issue #63), as "Beenden" on the Listen tab
does: `ReevaluationViewModel.retireRecurring` retires every weekday row of the group through
`RecurringTaskService.endGroup` and re-arms the task alarms. The row then reads
"Ausrangiert" instead of offering the button again.

**"Nachholen" puts the task into the week list.** On the evening, a dropped occurrence
of a one-off ToDo offers "Nachholen" (`MakeUpOffer`); a dropped occurrence of a
standing task offers nothing (`consequenceOf`: `NONE`), because its next occurrence
comes by itself. `DayClosingService.makeUpIntoWeek` lays the ToDo — the same card
coming back from the Sammelliste — in `Stage.WEEK`, stamped with the running cycle, so
tomorrow's planner offers it. A card that is not concretized stays in the Sammelliste
(`weekStageOf`). "Lassen" leaves it there. The dropped block itself stays dropped: the
offer holds the block as it was before the drop, so `makeUpIntoWeek` and `makeUp`
write the make-up link onto a freshly read row. `makeUp` (a "Nachholen von …" in the
Sammelliste) is still what a calendar conflict uses.

### Reevaluation: every block answered before moving on

The first step of the Tagesabschluss gates both the "Weiter" button and the pager
swipe until no block is `isOpen`. An unanswered block is neither harvest nor
forfeit and costs the points either way, and the streak rests on that settlement. A
day with nothing planned leaves the gate open; going back is never blocked. A group
whose steps are not all ticked offers to carry the rest over — see *Step 23*.

**Steps are ticked here too** (#67). A block with steps shows "Schritte: n von m
abgehakt" and opens `SubtaskCheckDialog` (without the task's own tick); a tick is
written at once for that block and the remainder offer follows it.

**Pager.** System Back turns back one page while the Tagesabschluss is not on its
first page, and only then leaves it. Each page keeps its own scroll position, held by
the screen rather than the page, because the pager composes only the pages near the
one in front.

### Making up a missed evening

- **The run.** `CatchUpBannerViewModel.start` reads the days afresh and yields a
  `CatchUpRun`: the days oldest first, and whether today is still to be planned
  (`planTodayAfterCatchUp`: neither confirmed nor already settled).
  Each day opens `ReevaluationScreen` for that date (`ReevaluationViewModel(date)`),
  with the same verdicts and the same booking as an evening. "Überspringen" and the
  final booking both move on. Once the list is empty the run ends in today's planner
  when today is still to be planned, and on the dashboard otherwise. A today that is
  settled already (its evening was closed first) is never planned afterwards.
- **Booked once.** The view model reads `DayPlan.settledAt` on every refresh. A day
  already booked, for instance by an alarm that opened the evening late, leaves the
  screen at once; a second booking while one is running is refused.
- **Not in the tutorial.** The dashboard offer is not composed in the sandbox.

### The evening after the day closing (#18, #44)

After tomorrow's plan is confirmed and the planner is closed, `ui/evening/EveningScreen`
shows what applies, in order (`eveningSteps` in `domain/planning/Evening.kt`):

1. **The wake question**, only with the clock app as wake route (`EveningStore`), the
   wake alarm wanted, and tomorrow confirmed: "Soll ich deinen Wecker für HH:MM in …
   stellen?" A yes hands one alarm to the clock app (`ClockAppAlarms.setOnce`: hour,
   minute, message, no weekdays). A clock app that has gone is named, and Eta rings
   instead. The question is put at most once a night, whatever the answer.
2. **The wind-down hint** ("Abendruhe"): a calm card with "Gute Nacht" and "Nicht mehr
   anzeigen", which switches the Settings toggle "Abendruhe-Hinweis" off. Today's
   bed-preparation steps are listed when they are set up. Nothing is locked.

With nothing to say, the screen ends at once and the flow returns to the dashboard.

