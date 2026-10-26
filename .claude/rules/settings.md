---
paths:
  - "app/src/**/ui/settings/**"
  - "app/src/**/data/backup/**"
  - "app/src/**/ResetDao.kt"
---

### The settings tab

**A menu of titles, and a page behind each** (step 38's second round — the tab
had become every box under every other). `SettingsPage` lists the pages in menu
order under three section labels; the menu shows titles and nothing else, a tap
opens the page, "‹ Einstellungen" or the system back returns. The page is held
by name in `rememberSaveable`. **Flexibilität** (step 39) follows Advanced Features
and applies at once the same way — see *Step 39* — and so does the checker of
**Pausen & Freizeit** (step 40), whose two draft answers are saved with "Sichern".
The draft follows the stored row while it is untouched; see *Step 40*. Urlaubsmodus is a row that leads straight to its
flow, Wertverfall and Absagen are listed only while the points are on, and
Tutorial is the last row, under Debug. The tutorial page lists every tutorial;
the ones about a single subject (`FeatureTutorialsBox`) are mounted a second
time under the Advanced Features switches, where "what is this?" gets asked.

- **Saving stays explicit, per page.** `SettingsViewModel.dirty` compares the
  draft with the stored row: a page offers "Sichern" (grey while there is
  nothing to save) and "Verwerfen". A page can be left with its answers changed
  — by the tab bar as well — so **the menu says "Ungesicherte Änderungen"**
  with the same two buttons; the draft is one for all pages, and so is the
  save. `setFeature` applies its change to both sides, so a switch flipped is
  never "unsaved".
- The boxes themselves are unchanged and still carry their own headings; what
  follows describes them.

`ui/settings/` holds the standing configuration, away from planning a day.
`SetupSteps.kt` retains the shared sleep and planning settings pages; first-run
onboarding uses its own routine selection and weekly calendar. The settings draft
stays null until stored answers arrive, so defaults cannot be saved by accident.

**Since step 18 only the answers that are configuration are here**: sleep and
morning (the morning steps editor is shown only while the stored morning has minutes),
the wake alarm, the still-active question, the planning times,
the four "Advanced Features" switches (`AdvancedFeaturesBox` — see *Step 36*; they
apply at once, and the points one folds the next two away), inflation, the cancellation rate, the **Sammelliste** windows (`CollectionWindowsBox`: five day steppers, one per priority plus no priority, saved with "Sichern") and the **Extras für neue Aufgaben** (`ExtrasDefaultsBox`: five switches for the extras a newly planned card starts with, saved with "Sichern"; see `quickadd-attributes.md`). Meals, housekeeping, sport,
mindfulness and work are standing *tasks* and are edited on the Listen tab. Saving
goes through `SetupRepository.saveSettings`, which regenerates only bed preparation,
the morning and the daily free time (`SETTINGS_OWNED_KEYS` in `SetupItems.kt`: `setup:bedprep`,
`setup:morning`, `setup:freetime`), never `complete` — calling `complete`
here would overwrite every edit made on the Listen tab. Free time is therefore edited
here and not on the Listen tab: an edit to `setup:freetime` there is replaced on the next save.
The weekly social budget and its `SocialTimeBox` were removed in step 38, and
`SettingsMessage.Saved` lost its conflict
count, `UserSetup.conflicts()` having described answers that no longer describe the
schedule. Afterwards today's open blocks that have not started yet are laid down again from the new answers (rule in `step-18-standing-schedule.md`); started, running, completed and called-off blocks stay.

**Individual nights** are stored in `UserSetup.nightOverrides`, keyed by wake day.
The sleep page lists these under "Einzelne Nächte" with bedtime, wake-up and reset
to the standing pattern, including an explicit `nightsByDay` schedule when set.
Pattern edits leave explicit corrections intact.
`SettingsViewModel.save` refuses a sleep-free gap longer than 24 hours, including
Sunday into Monday, and leaves the stored setup unchanged with a visible error.
The wake-alarm card describes each day's actual wake-up instead of claiming a
single hour when corrections exist.

The **Design** card at the top chooses the look and applies at once, outside the
draft — see *Step 30*; since step 44 it holds the accent, and **Navigation** is a
page of its own below it. **The menu keeps its scroll position** across a page
and back (`menuScroll`, *Step 44*). The tab also holds the Alarme card (*The planning alarm*), the ignored calendar
events, vacation mode, the open-days catch-up and the debug reset.

**Audio** applies immediately through SharedPreferences. A phone on silent or
vibrate replaces task sounds and speech with vibration; the app's **Still** mode
and DND without an override suppress vibration as well. The DND override never
unmutes the ringer. The speech probe follows the same policy without mistaking a
muted phone for a missing speech engine. See [the audio policy](alarms.md). The
help text under the Ton/Vibration/Still choice says these modes cover Eta's own
messages only; the wake alarm has no mode and always rings (issue 22). The DND
override's hint names its default, "Still bleiben" (issue 27).
The Audio page and its sound/vibration explanations were checked on a Pixel 8
emulator, including the speech probe in vibration mode without a false
missing-engine message. Physical-device audio remains a separate check.

**Where the data lives.** `BackupService` writes the whole database to a file the
user picks and reads it back. The live database does **not** move, and the screen
says so: scoped storage hands out document URIs and SQLite needs a path it can lock,
so an app cannot keep a working database in a folder of the user's choosing, and a
setting that looked like it moved the database and did not would be worse than none.
An automatic backup to a remembered folder is the natural next step and would need a
persisted tree URI. Two things the backup gets right that are easy to get wrong: all
three SQLite files travel together in one zip, because copying only `erik.db` while
write-ahead logging is on hands back a database missing the newest writes — precisely
the ones the user just made; and a restore only overwrites the files this app owns, a
zip entry naming a path elsewhere being ignored. Afterwards the app must be
**restarted**, because Room still holds the old files open, and the screen says so
rather than pretending the swap took effect.

**Debug reset** wipes every table via `ResetDao`, which thereby sends the app back to
the questionnaire. `ResetDao` lists its tables by hand on purpose, so a new table is
a visible omission rather than something that silently survives a reset. Note that
view models outlive the screen swap: anything the setup view model latches (its
`saving` flag) has to be cleared, or the reset comes back to a stuck questionnaire.

### Evening choices (#18, #44)

- **Sleep page, "Abendruhe-Hinweis" (default on):** switches the wind-down card after the
  day closing off. The card's "Nicht mehr anzeigen" does the same.
- **Wake page, "Wecken über" (Eta or Uhr-App):** shown only while the Weckruf is on. It
  is stored in `EveningStore`, not in `UserSetup`, so it needs no schema change.
- **"Offene Tage":** now only the days older than the dashboard's last seven; the
  phrase is still required for those.

