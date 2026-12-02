---
paths:
  - "app/src/**/ui/planner/**"
  - "app/src/**/domain/planning/DayTimeline*.kt"
  - "app/src/**/domain/planning/DragScroll*.kt"
  - "app/src/**/domain/planning/NowAndNext*.kt"
  - "app/src/**/PlannedBlock*.kt"
---

### The day planner

`ui/planner/` builds the screen from `Paint Draft Dayplanner.png`: the revolver on
top, the day below, one gesture connecting them. `domain/planning/DayTimeline.kt`
holds everything worth testing without a screen — minute arithmetic, overlap,
snapping, and where a block can actually go.

- **A drop becomes a time.** `DayTimeline` reports its own position and how tall a
  minute is via `onGeometry`; the screen turns the finger's position into a minute
  from that. The report comes out of layout, so it stays right while the day scrolls
  under the finger — no scroll bookkeeping of our own.
- **A drop onto another movable block asks.** "Tasks gruppieren?" — with "Nur
  verschieben" as one of the answers, because the slide below is a gesture a dense
  day needs. See *Step 23*.
- **A block moved onto occupied time slides.** `firstFreeStart` finds the next
  place it fits. Something **new** put on occupied time is asked about instead,
  since step 41 — see *Step 41*.
- **Turn versus pull.** Both gestures live on the centre chamber, so the *first*
  direction the finger takes decides which one it is, and that decision is held
  until the finger lifts. Anything else and a hesitant drag does both. `onPullStart`
  fires at the moment the direction is decided, which is the same moment `pulling`
  becomes true — it used to fire on any touch while `onPullEnd` only fired for a
  real pull, so turning the revolver left the screen holding a drag that never
  ended.
- Corners carry meaning (`shapes.draggedBlock` vs `shapes.fixedBlock`): rounded is a block
  placed by hand or dragged off its hour, square one the schedule laid down. **Every block but a
  calendar appointment is dragged** (`PlannedBlock.isDraggable`, issue #65); a standing
  occurrence moves for that one day and is marked `flexible` by the drop, so a dynamic
  growth task does not move it back. Grouping and "Vom Tag nehmen" stay with
  `isHandPlaced`.
- **A drag snaps and says where it will land.** The block reports its candidate
  minute upward while the finger is down, the timeline draws the same
  `DropIndicator` a revolver drop draws, and the block's own offset follows the
  *snapped* minute rather than the finger: the imprecision was that the finger
  covers the target and nothing said what time it had reached.
- **Dragging to the top or bottom scrolls the day under the block.**
  `domain/planning/DragScroll.kt` holds how fast and from how close to the edge, and
  the speed ramps with proximity so the last quarter-hour is still placeable. The
  awkward part is keeping the drag honest while the ground moves: a block drag is
  **relative** — it accumulates the finger's own travel, which preserves the grab
  point on a two-hour block — so the screen publishes how far it has scrolled and
  the block adds that to its own travel, both read as `State` in composition. A
  revolver drag needs none of that, being **absolute**: a position on screen turned
  into a minute through the timeline's reported geometry, so it follows a scroll for
  free. The auto-scroll stands down over the revolver, since reaching it means
  dragging up out of the day.
- **Dropping a block on the revolver unplans it** — the block goes and the ToDo
  returns to `Stage.WEEK`, exactly what "Vom Tag nehmen" does in the edit dialog.
  Offered only for a movable block.
- **A tap opens `BlockEditDialog`** on an unconfirmed day (issue #65); only a drag moves.
  On a confirmed day, and in the week tab, a tap still shows the full name, time and note
  in a bubble above the day, for as long as the block stays selected: a quarter-hour
  block is 16dp tall and will never hold its own label.
- **Long-press also opens `BlockEditDialog`.** Name and category are edited on the
  **item** and so change every future occurrence; start and duration on the
  **block**. The dialog says which is which rather than hiding the split, and folds
  its per-occurrence rows into an `EtaExpander`. A SPEND item gets `RateField` in
  the category's place — a category pays it nothing — and `edit` writes
  `pointsPerHour` to the item, safe there because a points entry has exactly one
  block.
- **A standing occurrence shows its task read-only** in `BlockEditDialog`: name,
  category, note for every occurrence and the end sound are said to belong to the
  task and are changed in "Generell" or on the Listen tab. Only the block's own
  start, length, margins and note are editable there.
- **Steps in a block** (issue #43): listed in the block when every step fits the
  room below the name and time; otherwise the time line says "n Schritte". A tap
  opens the bubble, which lists them all. The same block draws them in the week tab.
- **Long-press also offers a copy into the week list**, for a task that did not
  finish inside the time it was given. That copy is a **new ToDo, not a moved one**:
  the occurrence keeps its history and stays on its day, and the copy carries name,
  category, note and the block's duration, is stamped with the current cycle via
  `takeIntoWeek`, and skips the Sperrliste check for the same reason a make-up does.
- **"Ganzen Tag absagen"** sits below the end of the day: it calls off everything
  still open and hands the dragged ToDos back to the week list — one decision rather
  than a long press per card. Its dialog counts both halves before it happens,
  because they are different acts and only one of them is reversible by re-planning.
- Confirming writes the `DayPlan`; the screen then reads as "Liste für Morgen" and a
  long press anywhere reopens it.
- **The revolver folds away**, a long press on an empty stretch leaves a box that
  becomes a ToDo, and the box is pushed and pinched into shape first — all three
  since step 39, see *Step 39*. The timeline's new parameters (`movable`, `draft`,
  `onEmptyLongPress`, `onBlockResized`, `sleepLabels`) are there because the week
  timetable is drawn by the same `DayTimeline`.

- **The priority bar names all four priorities, always.** Each shows its open count
  and state (`TierOverview`/`TierState` from `priorityTier`): current, waiting,
  passed because nothing fits, skipped, or empty. Every card of the revolver can be
  skipped with "ToDo überspringen" — no setting needed; it is transient in
  `DayPlannerViewModel.skippedItems` and "Von vorn" restores it. Passing a whole tier
  stays behind Flexibilität ("Stufe überspringen"). The revolver index is taken
  modulo the list, since a skipped card shrinks it.

The revolver holds `Stage.WEEK` items, which the weekly planning phase fills.
`PlannerDay` decides which day is on the screen: the planning phase is `TOMORROW`,
`TODAY` is the same screen turned on the day already running, reached from the
dashboard's "Heute umplanen" and opening at the hour before now rather than at
seven. Only `TOMORROW` is locked by its confirmation — see *Step 10*.

The daily flow runs end to end in the order `Planungsphase.md` gives it:
`ui/reevaluation/` (phase 1) → `ui/concretize/` (phase 2) → the calendar step →
the planner (3 and 4), each handing on to the next. Phase 2 is where a Quick-Add
note gets its category, priority, target date and duration — without it a jotted
line can never reach the revolver, which only offers `isConcretized` cards.

### A block that brings its own margins

Confirmed with the user: **duration columns on the block, not extra blocks.**
`PlannedBlock.travelBefore`, `returnAfter` and `breakAfter` are nullable durations,
in the order they happen — you come back, and then you rest:

```
containerStartMinute() = start − travelBefore
containerEndMinute()   = end   + returnAfter + breakAfter
```

The block still starts when it says it starts; the **container** is what everything
about *time* is asked — `overlaps`, `canPlace`, `firstFreeStart`, `plannedMinutes`,
the weekly free-hour maths, the drawn frame and the drag. What everything about
*points* is asked stays `effectiveDuration`: margins pay nothing, and `yieldOf` never
sees them.

Why not child blocks with a parent id: each would need an `Item`, which means an
extra definition per task, two more entries in every list, two more questions in the
evening, and a moved task that has to drag two rows along atomically. Every one of
those is a place for them to come apart. As columns there is nothing to keep in step.

- **Drawn** as one enclosing box around two or three, travel above the task and the
  break below, both in a dimmed fill, with the task keeping its own box inside. The
  frame carries no gestures.
- **Dragging moves the container** by construction: the finger grabs the task, the
  task's start moves, the margins are offsets from it. (On screen the frame used to
  sit still while the task slid out of it, which is also what made the lost margins
  of step 12 look like a deletion; `DayTimeline` now knows which block is being
  dragged and offsets the frame with it.)
- **`Item.travelBefore` / `returnAfter` / `breakAfter` are the defaults**, stamped
  onto every block the definition produces, each defaulting to **15 minutes** when
  ticked. Every margin picker steps in **5-minute** units from a minimum of 5
  (`MARGIN_STEP`, `MIN_MARGIN` in `ui/attributes/ItemAttributes.kt`), in the Listen tab
  and in the block dialog alike, so no value appears off the grid. `BlockEditDialog` edits them **per occurrence** — adding a journey to today
  does not add one to every Tuesday — while the Listen tab edits the definition's
  defaults. They travel with both copies the app makes of a task,
  `Item.newMakeUpTodo` and "in die Woche kopieren", both being the same work on
  another day.
- **The break is the part that yields when the day is full.** Since step 41 that
  is the first thing "ToDo anpassen" tries (`fittedSpan`) — the dialog of its own,
  `BreakDroppedDialog`, is gone. The **journeys are never dropped**: they are time
  the task actually takes, in either direction, and a task planned without them is
  planned wrong.
- **"Als Nächstes" reads the container**, not the task's own span, and says which
  part is meant. `nowAndNext` used to report a dentist's appointment at 17:15 as
  starting at 17:15, by which time you should be in the chair; it now reads
  "Zahnarzt · Anfahrt" from 17:00. **Next** is the first block whose container
  begins after now, labelled by the phase at that boundary; **now** spans the whole
  container, so the Rückweg and the Pause are things you are in the middle of rather
  than gaps between blocks. `BlockPhase` is the suffix; the task itself gets none,
  being what the block is named after. The asymmetry is the user's own and it is
  right: a break belongs to what you are doing now, never to what is coming.


### "Flexibel": a standing occurrence that was put somewhere (step 37, reshaped by issue #65)

`PlannedBlock.flexible`. There is **no checkbox any more**: every standing occurrence can be
dragged in the day planner (`isDraggable`), and the drop sets the flag. Flexible occurrences
are drawn with rounded corners. Database **version 26**.

- **On the block, never on the definition**: the flag is set by a drag of that one
  occurrence, and the next occurrence is as fixed as ever.
- **`isMovable` now only answers "may it be dragged"** — hand-placed, or a flexible
  standing occurrence. **`isHandPlaced`** (`origin == DRAGGED`) is the question the
  rest used to ask of `isMovable` when the two were the same thing: "Vom Tag
  nehmen", the drop onto the revolver, "Ganzen Tag absagen", the calendar's
  conflict relief, and grouping. A flexible occurrence can be moved and cannot be
  taken off the day — expansion would only lay it down again — and it is neither
  grouped nor grouped into, on either side of the drop. **A new caller has to pick
  the right one of the two.**
- `DayPlannerViewModel.moveAnyway` writes the flag, and only on a recurring block; a
  calendar import is not draggable at all. `edit` leaves it as it is.
- **A dynamic growth occurrence that was dragged stays where it is put**:
  `placeDynamicGrowth` treats it as an obstacle instead of moving it back, which
  is the one exception to "a dynamic growth block moved by hand moves back".
- **Known limit:** an edit to the standing task relays its open occurrences after
  the confirmed days (`relayOccurrences`), so a flexible block moved on a day
  beyond those is laid down again at the task's own hour, flag gone. Today, and a
  confirmed tomorrow, keep it.
- Pinned in `YieldTest` beside the older movability test.

### A planned break (step 29, reshaped in step 41)

There was a Pause revolver, a third one beside ToDos and Punkte. **All but the
first are gone since step 41**: a break is one of the three things a box held
into the day can become, as long as the box, made by
`DayPlannerViewModel.createBreak` — see *Step 41*. What it *is* has not changed:
the card the dashboard already slips in after a finished task —
`Item.spontaneousBreak`, `ItemRole.BREAK`, no category — so it neither earns nor
costs, the still-active question skips it, and the evening asks about it like any
block.

- **A new item per break**, because the unique index allows an item one occurrence
  a day. The Sperrliste is not consulted.
- **Length and category are changed on the block**, by a long press, like any
  other.
- **A planned break left unticked is unplanned time** in the evening, the same as
  the spontaneous one — a break costs nothing, but its quarter of an hour is still
  a quarter of an hour the day has to account for.
- **A break is on no list.** `Item.isOneOffBreak` (a TODO carrying `ItemRole.BREAK`,
  as opposed to the questionnaire's standing Pause, which is recurring) is the
  handle. Dropped back on the revolver, or swept up by "Tag absagen", the block
  **and the item** are deleted and the banner says "vom Tag genommen" — it used to
  land in the week list like a ToDo. Called off — "Absagen" in the planner, "Fällt
  aus" in the evening — it stays a discarded block and is **not** sent to the
  Sammelliste: `consequenceOf` answers `NONE` for it. That also covers the break
  the dashboard slips in after a finished task, which had the same leak.

## Look of the day (branch `feat/ui-redesign-v2`)

- **Blocks that share time stand side by side** in the planner (`DayTimeline(splitOverlaps =
  true)`, lanes from `overlapLanes`, the same ones the week scheme uses), so a long press names
  the block it lands on; only a called-off block, which stays full width, still asks which one.
  The standing week in "Generell" keeps its deliberate overlap (alternating weeks).
- **Blocks are opaque tonal sheets** (category colour thinned onto `surfaceRaised`), separated by a
  ring in the ground colour; only the tapped block is outlined in its colour.
- **A now-line** (`nowMinute`) runs across today's day, in the planner and in the week tab's
  "Aktuell" view.
- **The tiers are one pill row** (`PriorityBar`): the tier on offer is filled with the hero's ink,
  the others show their open count; the words (`stateLabel`) go to the screen reader.
- **The revolver is one card, not three circles** (92 dp instead of 172): the card facing the user
  in the middle (tinted with its category, outlined while it is pulled), its neighbours as small
  cards at the edges. The gestures are unchanged — swipe sideways to turn, pull down to place,
  long press — and the pull now reports the card's own position (`centreInRoot`) rather than the
  revolver's.
- **"ToDo überspringen" and "Stufe überspringen" share one row** under the revolver
  (`RevolverFold`, issue #64): the same compact button at half width each, side by side,
  above the fold toggle. "Von vorn" stays in the priority bar.
- **Notices** (no free time, break findings, week without free time) are `EtaNotice`; the footer is a
  raised sheet with rounded top corners.
