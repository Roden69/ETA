---
paths:
  - "app/src/**/ui/components/**"
  - "app/src/**/ui/theme/**"
  - "app/src/**/ui/root/**"
---

### UI: Foundation only

There is no Material dependency. `EtaTheme` provides four token sets through static
CompositionLocals — `colors`, `typography`, `shapes`, `spacing` — read as
`EtaTheme.colors.accent`, the same shape as `MaterialTheme`. Which values fill the
tokens is the chosen **design** — see *Step 30*.

Base components in `ui/components/` stand in for the Material ones: `EtaText` (on
`BasicText`), `EtaTextField` (on `BasicTextField`), `EtaSurface`, `EtaButton`,
and `EtaScreen` in place of `Scaffold`. Input without Material pickers is covered
by `EtaStepper`, `EtaTimePicker`, `EtaDurationPicker`, `EtaChoice`,
`EtaWeekdayPicker` and the `EtaField` label wrapper; `EtaTabBar` carries the
tabs, `EtaExpander` the heading-count-chevron folds, and `EtaTrashButton` is a
wastebasket drawn on a `Canvas` in six strokes — there is no icon set, and one file
of vector assets for one glyph would be worse than drawing it. Build new UI from
these rather than reaching for raw `Box`/`BasicText` per screen.

`SwipeRightToAct` (`ui/components/SwipeToAct.kt`) is the one swipe in the app. The row
follows the finger to the right only and reveals a strip with its label (`danger` for
delete and cancel). Past 40% of the width (`swipeCommits`) the release calls `onSwiped`;
every release springs the row back to rest, so callers need no reset. Only a drag to the
right is claimed (`awaitHorizontalTouchSlopOrCancellation` consumes only a rightward
slop), so a drag to the left still reaches a pager around the row — the weekly
planning's pages turn from a card — and vertical scrolling and the taps and long
presses inside the row work as before. The strip is composed only while the row is
pulled, so at rest its label is not a second text node (UI tests find the row's own
text once). The action is also offered to accessibility as a custom action with the
same label.

`EtaTimePicker` is a hand-built clock dial in `androidx.compose.ui.window.Dialog`
(compose-ui, not Material): tap the field, pick the hour, then the minute, the way
Android's own picker works. It is one `Canvas` — numbers, hand and knob are all
drawn — so hit testing and drawing share one coordinate system. In hour mode it
carries two rings, 1–12 outside and 13–24 inside, chosen by distance from the
centre; minutes snap to five. `EtaTimePickerDialog` was extracted from it so a list
row can offer a clock without a full picker field swamping the list. Durations keep
the `EtaStepper`, since a length is not a point on a clock face. There was **no date
picker** until step 36, which is why most dates are still a day stepper with ±1-week
buttons; `EtaDatePickerDialog` is the calendar, used for "Freigeschaltet ab".

Four tokens carry meaning, not taste: `shapes.draggedBlock` (rounded) versus
`shapes.fixedBlock` (square) is how the planner shows whether a block was placed by
hand or came from a recurrence or the calendar; `colorOf(category)` maps
Fokus/Nebenbei/Achtsam so no screen hand-rolls that mapping; `colors.calendar` —
ochre — is worn by imported appointments in place of a category colour, because what
it says is not "this is Fokus" but "this came from outside and is not yours to
move", and it is warm where all three category colours are cool; and the soft pair
`colors.dangerSoft` / `successSoft` exist as tokens rather than `danger`/`success`
with an alpha, so the dark theme picks its own wash instead of getting a washed-out
red or green over near-black.

Press feedback is a scale-and-fade driven by an `interactionSource` with
`indication = null`; ripple lives in the Material artifacts this project omits.

### Navigation: tabs and flows

`ui/root/EtaApp.kt` decides what the app opens on: the questionnaire until
`user_setup` has a row, the dashboard afterwards. `RootDestination.Loading` is a
state of its own so the questionnaire does not flash on every cold start. Past the
setup, `MainScaffold` splits everything into **tabs** and **flows**, and that split
is the point:

- A **tab** is a place you can always get back to — Dashboard (called Heute until
  step 39, and with Heute · Morgen · Woche as tabs of its own inside), Listen, Verträge,
  Erinnerungen, Ziele (the Growth-Tasks tab until step 42), Belohn-o-mat, Statistiken, Notiz-Merger (both step 43), Einstellungen, in that order since step 35;
  Verträge, Ziele and Belohn-o-mat only while their feature is switched on (*Step 36*) — so `EtaTabBar` stays put beneath it.
- A **flow** is something you are in the middle of: a planning phase, the
  concretizing step, the holiday editor. It covers the bar and leaves by finishing
  or by going back.

Mixing them is what made the earlier flat `AppScreen` enum awkward: it made the
evening reevaluation a peer of the dashboard, which it is not. Back leaves a flow
first, then returns to the first tab. Still no navigation library — two pieces of
state, `tab` and `flow`, do the whole job, and both are `rememberSaveable` by enum
name so a rotation does not throw the screen away. Reach for a library when deep
links or a real back stack arrive, not before.

**The bar has five slots, equal in width, and nothing scrolls.** Six labels (now nine)
in one phone width cut "Erinnerungen" and "Einstellungen" off, and a scrolling row hid
the rest; so up to five tabs share the bar, and with more it keeps four (`pinned` in
`EtaApp`: Dashboard, Listen, Belohn-o-mat, Erinnerungen, in that order) plus **Mehr**,
a sheet with the others. When the open tab is behind "Mehr", that slot wears its icon
and name. The open tab sits in a pill of `accentSoft`. **Since step 44 the user may have
icons, names, or both** (`TabStyle`, *Step 44*). The default is **both**
(`TabStyle.DEFAULT`). An install that never picked a style moves to it on update; one
that did keeps its pick (`DesignStore`, flag `tabStyleChosen`). Icons are one per tab
(`EtaIcon`); a tab without one keeps its name. Tab screens pass `bottomInset = false`
to `EtaScreen`: the bar already sits over the navigation bar, and insetting twice
leaves a gap. Tests tap a tab with `ComposeTestRule.tap`, which scrolls only when
there is something to scroll.

### Look: design direction

The `ETA` design separates by **tone, not outline**: panels are `surfaceRaised` on a
darker `background`, and `panelEdge` is transparent (`LEGACY` keeps its hairline).
A box that carries a state passes its own colour as `borderColor`. Every rule below
was a tell of generated UI before it was a rule.

- **One hero per screen** (`EtaHero`, `colors.hero`): the block that answers "what
  now". Ink on a light day, paper at night, `shapes.large`. Content is composed in
  `EtaHeroTheme`, so `EtaText`, `EtaCheckbox` and `EtaButton` turn inside out with no
  variant. Everything else is quieter: no panel for a figure that can stand on the
  ground (`PointsBox`).
- **Type:** Bricolage Grotesque for figures, display, title and heading; Figtree for
  reading (`res/font`, static Latin subsets, OFL texts in `third_party/fonts/`).
  `figure` (52 sp) is the one number a screen is about. Counters, points and clocks
  use `tnum`. No system font.
- **Controls are tonal too:** a secondary button, a text field and an unchosen
  option are `colors.inset` on the panel, outlined with `panelEdge` only where a
  design has one. A focused text field gets a 2 dp accent ring, the only frame it
  has in `ETA`. Chips on the ground are `surfaceRaised`.
- **Folds** use `EtaChevron(expanded)` (rotates, no overshoot), never `▾`/`▴`. Page
  titles are `typography.display`. A coloured stripe down a card's side is a tell:
  use a dot or a heading colour.
- **Shape carries meaning only.** Radii have jobs: `small` chips and fields,
  `medium` panels, `large` the hero. Do not add a radius for decoration.
- **No emoji and no text glyphs as icons** (`✓`, `·` as a bullet). Icons are
  `EtaIcon` (Canvas, one stroke width); add a missing glyph there. `EtaIconImage`
  takes a `size`.
- **Motion answers a user action** and comes from `EtaMotion` (springs). Position
  and size may overshoot, colour and opacity never do (`fade`).
- **Haptics** through `EtaTheme.haptics` only: `tick` for small repeated gestures
  (every `EtaButton`), `confirm` for ticking a task off, `reject` for a refused
  action, `celebrate` (a real vibration pattern) for the rare moment. One switch
  in the settings, "Haptik", silences all four.
- **Forbidden:** all-caps eyebrow labels, `A · B · C` meta strings, decorative
  gradients, one accented word in a headline, a label above a number that explains
  itself, `→` on links.
- **Contrast:** text 4.5:1 (`ThemeContrastTest`), icons, chart marks and focus
  rings 3:1. `heroAccent` is the accent fitted to the hero (`fittedOn`), for bars
  and rings, never for small text.
- Check a changed screen on an emulator (`android screen capture`) before calling
  it done; compilation proves nothing about looks.

### Visible German copy

User-facing German text stays in the existing Kotlin literals and widget string
resources. Use correct spelling and grammar, and keep explanations as short as
their necessary information allows. Preserve established feature names and
distinguish task selection from task completion in reward-binding help.
Shortening must retain costs, timing, scope and exceptions; cancellation help
describes the configured hourly rate, not a fixed price. Count summaries can use
`Weitere Überschneidungen: …` to remain grammatical for both one and several.
These are wording changes only: no behavior, layout or persistence changes.
