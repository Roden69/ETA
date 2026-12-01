---
doc_type: research
status: proposed
owner: eta-maintainers
summary: Recherche, wie ein LLM-Coding-Agent ein eigenständiges, nicht generisch wirkendes Compose-Dashboard für ETA gestaltet, mit Quellen, Prompt-Bausteinen, Prüfliste und nächsten Schritten.
title: LLM-gestütztes Android-UI-Design ohne Generik-Look
---

# LLM-gestütztes Android-UI-Design ohne Generik-Look

Stand: 2026-11-30, Quellen in dieser Recherche abgerufen. Status `proposed`: Entwurf, keine Entscheidung. Alles ohne Quelle ist als `[INFERENCE]` markiert.

## Kurzfassung

1. Zuerst einen Design-Brief mit Referenzen und einer Designplanung (Farben, Typo, Layout, Prinzipien) erzeugen lassen, dann Code. Vorlage in Abschnitt 4.
2. Die Tokens in `EtaTheme` schärfen, bevor Screens angefasst werden. Der Großteil des „LLM-Looks“ entsteht durch Standardwerte, nicht durch Layouts.
3. Die Regeln als `.claude/rules/ui-foundation.md` (Abschnitt „Look“) festhalten, nicht in `AGENTS.md` duplizieren.
4. Jede Iteration mit Screenshot prüfen. Der Screenshot-Test-Weg ist durch zwei Repo-Entscheidungen blockiert (siehe Abschnitt 6, Entscheidungen).
5. Nächster konkreter Schritt: Abschnitt 6, Schritt 1.

## 1. Warum LLM-UIs generisch aussehen

### 1.1 Mechanismus

Anthropic beschreibt das Problem als „distributional convergence“: Ohne Vorgabe sampelt das Modell aus dem häufigsten Muster der Trainingsdaten. Ergebnis: Inter, Lila-Verläufe auf Weiß, minimale Animation. [Quelle: https://claude.com/resources/articles/improving-frontend-design-through-skills]

Anthropic listet außerdem fünf wiederkehrende Standardmuster, die nicht zum Briefing passen müssen. Dazu zählen: warmer Cremeton mit Serif-Headline, Near-Black mit einer grellen Akzentfarbe, Zeitungslayout mit Haarlinien, „SaaS-Kartenkit“ (identische abgerundete Karten, gleicher Schatten, Verlaufs-Schleier), und Vorlagen-Chrome (gesperrte Großbuchstaben-Labels, Mittelpunkt-Metazeilen „A · B · C“, „WORT — Fragment“, `→` an Links). [Quelle: https://github.com/anthropics/skills/blob/main/skills/frontend-design/SKILL.md]

Anthropic empfiehlt konkret, Inter, Roboto, Open Sans, Lato und System-Schriften zu verbieten, Schriftgewichte mit Extremen zu setzen (100/200 gegen 800/900, nicht 400 gegen 600) und Größensprünge von 3× statt 1,5×. [Quelle: https://claude.com/resources/articles/improving-frontend-design-through-skills]

Die Cookbook-Fassung warnt, dass das Modell selbst nach Verboten auf andere Standardwahlen ausweicht (als Beispiel Space Grotesk). Ein Verbot allein reicht also nicht. [Quelle: https://platform.claude.com/cookbook/coding-prompting-for-frontend-aesthetics]

### 1.2 Tells im ETA-Repo (Ist-Zustand)

Befunde aus dem Code, mit Bewertung. Die Bewertung ist eine Einschätzung und als solche markiert.

| Tell | Beleg im Repo | Bewertung |
|---|---|---|
| Eine Systemschrift in allen Stilen, Gewichte nur 400/500/600 | `ui/theme/EtaTypography.kt`: alle sieben Stile `FontFamily.Default`, Gewichte SemiBold, Medium, Normal | Trifft die Anthropic-Warnung wörtlich. Einzige Ausnahme ist `FontFamily.Serif` im `LaunchScreen.kt:65`. |
| Gleichförmige Karten | `EtaSurface` (`ui/components/EtaSurface.kt`) mit `shapes.medium` (14 dp), 1-dp-Rahmen, `padding lg`. Alle Dashboard-Boxen (`CriticalBox`, `NowBox`, `PhaseBox`, `PointsBox`, `TasksBox`, `DeadlinesBox`, `ui/dashboard/DashboardBoxes.kt`) nutzen dieselbe Fläche. | Das ist die „SaaS-Kartenkit“ aus Anthropics Liste. Die Trennung über Rahmen statt Schatten ist eine bewusste Entscheidung im Code, die nicht falsch ist, aber gleiche Gewichtung erzeugt. [INFERENCE] |
| Emoji als Icons und Zustandsanzeige | `DashboardBoxes.kt:656` (`"🔥 ${streak.length}"`), `DashboardBoxes.kt:703` (`"Punktestand 👑"`), `ReevaluationScreen.kt:757` (`👑`), `ReevaluationScreen.kt:958` (`🎉`) | Emoji hängen vom Gerätefont ab und passen nicht zur gezeichneten Icon-Sprache. [INFERENCE] zur Gerätefont-Abhängigkeit. |
| Text-Glyphen als Icons | `DashboardBoxes.kt:476` und `planner/Timeline.kt:612` (`"✓ …"`), `planner/Timeline.kt:1097` (`"· "`), `tutorial/TutorialCoach.kt:128` (`"✓"`/`"○"`) | Funktional brauchbar, aber uneinheitlich neben der Canvas-Icon-Sprache. |
| Label über Zahl als Hero | `PointsBox` (`DashboardBoxes.kt:703`): Label „Punktestand“ über einer großen Zahl | Anthropic nennt „große Zahl mit kleinem Label“ den Standard, den man nur wählen soll, wenn er der beste ist. |
| Ein Akzent, weiße Flächen | `EtaRedColors` (`ui/theme/EtaColors.kt`): Hintergrund `#F8F6F5`, Flächen `#FFFFFF`, Akzent `#E0312C` | Solide, gut lesbar, aber ohne zweite Tonstufe oder Textur ist es die Standardform einer Akzent-Palette. [INFERENCE] |
| Zu viele gleichrangige Boxen | `.claude/rules/dashboard.md`: Kritisch, Jetzt, Punkte, Deadlines, Quick-Add, Heute anstehend, PhaseBox untereinander | Keine Box ist klar der Hero. Anthropic: „Spend your boldness in one place“. [Quelle: SKILL.md] |

Positiv im Bestand, das man behalten sollte:

- Eigene Design-Tokens über `CompositionLocal` (`EtaTheme.colors/typography/shapes/spacing`). Das ist der Weg, den Compose für Custom Design Systems vorsieht. [Quelle: https://developer.android.com/develop/ui/compose/designsystems/custom]
- Form mit Bedeutung: `shapes.draggedBlock` (rund, von Hand platziert) gegen `shapes.fixedBlock` (eckig, Wiederholung oder Kalender). Das ist die „Spannung“, die M3 als Stilmittel empfiehlt, und sie trägt Information. [Quelle: https://m3.material.io/styles/shape/overview-principles]
- Eigene Canvas-Icons (`EtaIcons.kt`, `EtaTrashButton`) statt Icon-Font. [Quelle: `.claude/rules/ui-foundation.md`]
- Eigene Canvas-Diagramme (`stats/PensumChart.kt`, `lists/WeekSchemeChart.kt`) und die Fortschrittsleiste `EtaProgressBar` (4 dp, Pill). Basis für eigene Datenvisualisierung ist also vorhanden.
- Eigener Press-State ohne Material-Ripple (`indication = null`). Das vermeidet den Material-Default-Look. [Quelle: `.claude/rules/ui-foundation.md`]

## 2. Workflow

### 2.1 Reihenfolge

1. Brief: Produkt, Zielnutzer, Hauptaufgabe und Vokabular benennen. Anthropic: Die Ästhetik kommt aus dem Fachgebiet, nicht aus einer Standardpalette. [Quelle: SKILL.md, Abschnitt „Ground your designs in the subject matter“]
2. Designplanung: 4 bis 6 benannte Hex-Farben, Schriftrollen, ASCII-Skizze, drei bis fünf Prinzipien. Danach gegen den Brief prüfen und jede generische Stelle ersetzen und begründen. [Quelle: SKILL.md, Abschnitt „Process“]
3. Tokens: Palette und Typo-Skala als Tokens festlegen, bevor Screens geändert werden.
4. Constraints: Regeln mit `paths:` in `.claude/rules/` (lädt nur bei UI-Arbeit). Lange Prozeduren als Skill. Die `CLAUDE.md` nur mit dem, was der Agent nicht aus dem Code erschließen kann. [Quelle: https://code.claude.com/docs/en/best-practices]
5. Umsetzung in kleinen Schritten, je Screen ein Commit-Umfang.
6. Prüfung per Screenshot gegen die Planung (Abschnitt 2.3).
7. Menschliche Art-Direktion: Der Agent liefert Varianten, der Mensch entscheidet. Anthropic: „Spend your boldness in one place“ und die Chanel-Regel („Vor dem Verlassen ein Accessoire weglassen“). [Quelle: SKILL.md]

### 2.2 Constraints: Form

Empfohlen ist eine Liste aus Muss-, Darf-nicht- und Beleg-Regeln. Beispiel in Abschnitt 4.2. Anthropic und Claude Code empfehlen, Regeln, die keine Ausnahmen haben, deterministisch zu machen (Hook oder Prüfskript), nicht nur im Prompt. [Quelle: https://code.claude.com/docs/en/best-practices, Abschnitt „Deterministic and non-deterministic instructions“]

Beispiel für eine deterministische Prüfung [INFERENCE]: ein Skript, das `app/src/**/ui/**` auf Emoji-Codepoints und `androidx.compose.material` durchsucht. Das ist ein Vorschlag, kein bestehender Hook. Das Repo hat laut `AGENTS.md` keine Git-Hooks.

### 2.3 Iteration mit Screenshots

Claude Code empfiehlt, dem Agenten eine Prüfung zu geben, die pass/fail zurückgibt, und als Beispiel einen Browser-Screenshot neben dem Mockup zu nennen. Nach einer Behauptung „fertig“ Belege anfordern: Befehl und Ausgabe oder Screenshot. [Quelle: https://code.claude.com/docs/en/best-practices]

Werkzeuge für Compose:

| Option | Stand | Passt zu ETA? |
|---|---|---|
| Compose Preview Screenshot Testing, Legacy-Plugin `com.android.compose.screenshot` | Als nicht mehr gepflegt markiert, Ersatz sind AGP-Test-Suites. [Quelle: https://developer.android.com/studio/preview/compose-screenshot-testing] | Nein. |
| Compose Screenshot mit AGP-Test-Suites | Benötigt AGP 9.5.0-alpha03 oder neuer und Engine 0.0.1-alpha16; die Doku nennt den Stand „experimentell“. Repo: `agp = "9.3.3"` (`gradle/libs.versions.toml`). [Quelle: https://developer.android.com/studio/preview/compose-screenshot-testing-with-testsuites] | Nicht ohne AGP-Upgrade. Außerdem setzt es `@PreviewTest` und `@Preview` voraus, und `AGENTS.md` verbietet `@Preview`s. |
| Paparazzi (Cash App) | Rendert Screens ohne Gerät, `paparazzi.snapshot { … }` auch für Compose. Snapshots als Golden Files. [Quelle: https://github.com/cashapp/paparazzi] | Technisch passend, aber zusätzliche Abhängigkeit und eigenes Snapshot-Verzeichnis. [INFERENCE] |
| Roborazzi | JVM-Test mit Robolectric (`GraphicsMode.Mode.NATIVE`), Compose-Screenshots mit `ComposeScreenshot`, kein `@Preview` nötig. Das Repo nutzt bereits `androidx.compose.ui:ui-test-junit4`. [Quelle: https://github.com/takahirom/roborazzi, Abschnitt „Try it out“] | Wahrscheinlich der geringste Eingriff. [INFERENCE] Braucht Gradle-Plugin und Robolectric. |
| Android CLI (`android`) | `android screen capture -o <file>` speichert ein PNG, `android layout` liefert den UI-Baum als JSON, `android emulator` verwaltet virtuelle Geräte. `android preview` rendert dagegen nur Compose-Previews. [Quelle: https://developer.android.com/tools/agents/android-cli und https://raw.githubusercontent.com/android/skills/main/devtools/android-cli/SKILL.md] | Passt für die Sichtkontrolle auf Emulator oder Gerät. `android preview` scheidet aus, solange `AGENTS.md` `@Preview`s verbietet. Kein Regressionstest. |

### 2.4 Design-Tool-Übergabe

- Figma MCP-Server: Remote-Endpunkt `https://mcp.figma.com/mcp`, unterstützt Claude Code. Kann Variablen, Komponenten und Layoutdaten in den Agenten holen, und mit Full-Seat auch Inhalte zurückschreiben. Kommentare lesen geht mit „Can view“. [Quelle: https://developers.figma.com/docs/figma-mcp-server/]
- Stitch (Google Labs): Die offizielle Ankündigung beschreibt ein KI-Designcanvas, MCP-Server, SDK und DESIGN.md als „agent-friendly markdown file“ zum Import und Export von Designregeln. Export in AI Studio und Antigravity. Eine Android-/Compose-Ausgabe ist dort nicht genannt. [Quelle: https://blog.google/innovation-and-ai/models-and-research/google-labs/stitch-ai-ui-design/]
- Die offizielle Stitch-Doku zu DESIGN.md war in dieser Recherche nur als Meta-Zusammenfassung abrufbar („What is DESIGN.md? A design system document that AI agents read…“). [Quelle: https://stitch.withgoogle.com/docs/design-md/overview]
- Sekundär, nicht verifiziert gegen Primärquelle: Stitch-Code-Export ist HTML/Tailwind und oft nur Referenz, die Nacharbeit braucht. Das passt nicht direkt zu Compose. [Quelle, sekundär: https://www.aisuites.ai/blog/stitch-ai/ und https://uxplanet.org/google-stitch-for-ui-design-544cf8b42d52]
- Empfehlung [INFERENCE]: Übernehmen Sie aus Figma oder Stitch nur Tokens (Farben, Typo-Werte, Radien), nie den generierten Layout-Code. Die Tokens werden in `EtaColors.kt` und `EtaTypography.kt` gepflegt.

### 2.5 Plugins, Skills und MCP-Server für UI-Arbeit

Alle Skills folgen dem offenen Agent-Skills-Format (`SKILL.md`). Nichts davon ist in dieser Recherche installiert oder ausprobiert worden; die Einschätzung zur Eignung für ETA ist `[INFERENCE]`.

| Werkzeug | Was es laut Primärquelle tut | Installation | Eignung für ETA |
|---|---|---|---|
| `frontend-design` (Anthropic) | Art-Direction-Skill: erst Designplan (Farben, Typo, Layout, Prinzipien), dann Prüfung gegen den Brief, dann Code; benennt fünf Standardmuster generierter UIs. [Quelle: https://github.com/anthropics/skills/blob/main/skills/frontend-design/SKILL.md] | `/plugin install frontend-design@claude-plugins-official` (Installationsweg aus Sekundärquelle, nicht gegen Anthropic-Doku geprüft) | Höchster Nutzen gegen den Generik-Look. Beispiele und Begriffe sind auf Web (CSS, Hero-Sektion) ausgelegt, die Prozess- und Typo-Regeln übertragen sich. Verstärkt den Constraint-Block 4.2, ersetzt ihn nicht. |
| `android/skills` (Google) | Offizielle Android-Skills; die Maintainer priorisieren Bereiche, in denen Evaluierungen Schwächen der LLMs zeigen, und lassen etablierte Compose-Grundlagen bewusst aus. Enthalten u. a. `jetpack-compose/adaptive`, `system/edge-to-edge`, `jetpack-compose/jetpack-compose-performance`, `system/glance-canonical-layouts`, `system/glance-appwidget-updates-and-memory`, `devtools/android-cli`. [Quelle: https://github.com/android/skills, Dateiliste per GitHub-API] | `/plugin marketplace add android/skills`, dann `/plugin install android-skills@android-skills`; alternativ `android skills add --all` | Kein Skill für Ästhetik. Nützlich für Edge-to-Edge, adaptive Layouts und das Quick-Add-Widget (Glance-Skills; ETA nutzt `RemoteViews`, daher nur eingeschränkt [INFERENCE]). |
| Android CLI (`android`) | Siehe 2.3; `android init` installiert den Skill `android-cli`, der den Agenten anleitet, Screenshots und `android layout` zu nutzen. [Quelle: https://developer.android.com/tools/agents/android-cli] | Linux: `curl -fsSL https://dl.google.com/android/cli/latest/linux_x86_64/install.sh \| bash`, dann `android init` | Schließt die Screenshot-Schleife (bauen, installieren, Screenshot, kritisieren). Der Installer lädt ein Skript aus dem Netz: vor dem Ausführen lesen. Die CLI sendet Nutzungsdaten, abschaltbar mit `--no-metrics` (Quelle ebd.). |
| `stitch-skills` (Google Labs) | Skills für den Stitch-MCP-Server: `generate-design`, `extract-design-md`, `design-md`, `taste-design` (erzeugt `DESIGN.md` mit Anti-Generik-Regeln); Build-Skills erzeugen React, React Native, shadcn/ui, Remotion, kein Compose. Voraussetzung ist der separat eingerichtete Stitch-MCP-Server. [Quelle: https://github.com/google-labs-code/stitch-skills, README] | `npx plugins add google-labs-code/stitch-skills --scope project --target claude-code` (README) | Nur für die Entwurfsphase. Als Quelle für Anti-Muster-Listen taugt `taste-design`, Code für Compose entsteht daraus nicht. Seine Regeln sind Web-spezifisch (z. B. `Inter`-Verbot, `min-h-[100dvh]`). |
| Figma-Plugin und MCP | Remote-Server `https://mcp.figma.com/mcp`; Figma-Engineering bestätigt laut Sekundärquelle, dass der Code-Output React + Tailwind als Referenz bleibt. [Quelle: https://developers.figma.com/docs/figma-mcp-server/; sekundär: https://mcpverdict.com/mcp/servers/design/figma/] | `claude plugin install figma@claude-plugins-official` (Sekundärquelle) | Nur sinnvoll, wenn jemand in Figma gestaltet. Übernehmen: Tokens, nicht Layout-Code (siehe 2.4). |
| `mobile-mcp` (mobile-next) | MCP-Server, der Emulator und Geräte per Accessibility-Baum und Screenshot steuert. [Quelle: https://github.com/mobile-next/mobile-mcp] | `claude mcp add mobile-mcp -- npx -y @mobilenext/mobile-mcp@latest` (README laut Suchzusammenfassung, nicht direkt gelesen) | Alternative zur Android CLI. Eines von beiden genügt [INFERENCE]. |
| UI UX Pro Max (Drittanbieter, `nextlevelbuilder`) | Durchsuchbare Datenbank für Stile, Paletten, Schriftpaarungen, UX-Regeln. [Quelle: https://github.com/nextlevelbuilder/ui-ux-pro-max-skill, nur Suchzusammenfassung gelesen] | `/plugin marketplace add nextlevelbuilder/ui-ux-pro-max-skill` | Unbestätigt, ob Jetpack Compose als Stack abgedeckt ist (genannt werden u. a. React, Vue, SwiftUI, Flutter). Beliebtheit ist kein Qualitätsbeleg. Höchstens als Ideenquelle, vor Einsatz Skill-Inhalt lesen. |

Konsequenzen:

- Ein generischer Skill ersetzt weder den Design-Brief (4.1) noch die Regeln in `ui-foundation.md` (4.2). Der Skill liefert den Prozess, die Regeldatei die ETA-spezifischen Verbote.
- Skills und Plugins laden Fremdtext in den Kontext des Agenten und können Befehle ausführen lassen. Vor der Installation `SKILL.md` und Skripte lesen; das gilt besonders für Drittanbieter und die `curl | bash`-Installation.
- Reihenfolge mit dem geringsten Aufwand [INFERENCE]: `frontend-design` und Android CLI zuerst; `android/skills` bei Bedarf (Edge-to-Edge, adaptive Layouts); Stitch und Figma nur bei einem Designer-Workflow.

## 3. Gestalterische Hebel

### 3.1 Typografie

- Eigene Schrift statt Systemschrift: Eine Schrift in `app/src/main/res/font/` einbinden und in `FontFamily(Font(R.font.…, FontWeight.…))` verwenden. Die Doku zeigt genau diesen Weg. [Quelle: https://developer.android.com/develop/ui/compose/text/fonts]
- Downloadable Fonts (`ui-text-google-fonts`) laden asynchron und brauchen Google Play Services und einen Fallback. [Quelle: https://developer.android.com/develop/ui/compose/text/fonts] Für ETA empfehlenswert: Schrift bündeln. [INFERENCE] Grund: offline Verfügbarkeit, keine neue Abhängigkeit auf Play Services.
- Zahlen: `TextStyle.fontFeatureSettings` nimmt CSS-Syntax an („smcp“ als Beispiel in der Doku). [Quelle: https://developer.android.com/reference/kotlin/androidx/compose/ui/text/TextStyle] Für Punkte, Timer und Uhrzeiten vermutlich `"tnum"` (tabellarische Ziffern), damit Zahlen nicht springen. [INFERENCE] Im Repo ist keine Verwendung vorhanden (grep ohne Treffer).
- Skala: Material 3 nennt 15 Stile, empfiehlt aber nicht alle zu nutzen. ETA hat sieben Stile, das ist bereits sparsam. [Quelle: https://developer.android.com/develop/ui/compose/designsystems/material3] Die Verbesserung liegt in den Abständen: 3× statt 1,5× Sprünge (Anthropic) und Gewichte an den Enden.
- Die Schrift Space Grotesk nicht als Ersatz für Inter wählen. Anthropic nennt sie selbst als wiederkehrende Standardwahl. [Quelle: Cookbook]

### 3.2 Farbe

- Dominante Fläche mit scharfem Akzent wirkt eigenständiger als gleichmäßig verteilte Farben. [Quelle: Cookbook, Abschnitt „Color & Theme“]
- Kontrast: Fließtext mindestens 4,5:1, große Texte und Nicht-Text-Grafik mindestens 3:1. Die Kanten von Bedienelementen und Fortschrittsbalken zählen dazu. [Quelle: https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html und https://www.w3.org/WAI/WCAG22/Understanding/non-text-contrast.html]
- ETA wendet die Methode bereits an: Der Kommentar in `EtaRedDarkColors` nennt 3,8:1 für Weiß auf dem Rot und begründet, warum auf diesem Rot der fast schwarze Grund die Schrift trägt. Das sollte für jede Zusammenstellung gelten.
- Kategorie-Farben (Fokus, Nebenbei, Achtsam) tragen Bedeutung und dürfen nicht für Deko genutzt werden. Das gilt auch für den Kalender-Ocker (`colors.calendar`) [Quelle: `.claude/rules/ui-foundation.md`].
- Material 3 baut aus fünf Schlüsselfarben jeweils eine Tonpalette mit 13 Tönen. Das ist eine Vorlage für eine eigene Tonskala, ohne Material-Abhängigkeit. [Quelle: https://developer.android.com/develop/ui/compose/designsystems/material3]

### 3.3 Form, Tiefe, Dichte

- Form nur mit Bedeutung. M3: „Avoid making shapes literal“ und „Use abstract shapes sparingly“. Erlaubt ist Spannung zwischen eckig und rund, wenn sie etwas zeigt. [Quelle: https://m3.material.io/styles/shape/overview-principles]
- Das bestehende `draggedBlock`/`fixedBlock`-Paar ist ein gutes Muster. Weitere Formen sollten nach dem gleichen Prinzip entstehen: Eine Form, eine Bedeutung.
- Ein Radius für alles ist ein Tell. Eine Vorgabe von zwei bis drei Radien mit Zweck (Karte, Chip, Zustand) ist besser. Die Werte in `EtaShapes`/`EtaRedShapes` (8/14/20 bzw. 10/18/26) sind gut, nur die Zuweisung muss Zweck haben. [INFERENCE]
- Trennung über Haarlinie statt Karte: Sektionen ohne Fläche, nur mit Trennlinie oder Abstand, wenn sie keine Aktion tragen. [INFERENCE] Die Dashboard-Boxen sind das Hauptziel dafür.

### 3.4 Hierarchie und Hero

- Ein Hero pro Screen: das Element, das „was jetzt?“ beantwortet. Die `NowBox` (`ui/dashboard/DashboardBoxes.kt`, Zeile ~158) beantwortet genau diese Frage laut `.claude/rules/dashboard.md`. Sie ist der natürliche Kandidat.
- Reihenfolge ist eine dokumentierte Produktentscheidung (`dashboard.md`): Kritisch oben, dann Jetzt. Eine Umstellung ist Owner-Entscheidung, nicht Agent-Entscheidung.
- Der Rest wird ruhiger: keine Fläche, keine Zusatzlabel, kein Akzent, außer wenn er Information trägt.

### 3.5 Datenvisualisierung

- Hero-Metrik als Ring oder Bogen (Canvas): geplante Stunden gegen erledigte, mit Zahl in der Mitte. [INFERENCE] Vorhandene Canvas-Muster: `PensumChart.kt`, `WeekSchemeChart.kt`.
- Canvas-Hinweis: Text auf dem Canvas mit `rememberTextMeasurer` messen und `Modifier.drawWithCache` nutzen, weil Textzeichnen teuer ist. [Quelle: https://developer.android.com/develop/ui/compose/graphics/draw/overview]
- WCAG 1.4.11: Grafikobjekte, die zum Verständnis nötig sind, brauchen 3:1 gegen den Hintergrund. Wenn Werte als Text daneben stehen, darf die Grafik dieses Kriterium verfehlen. Text im Diagramm muss 4,5:1 erreichen. [Quelle: https://www.w3.org/WAI/WCAG22/Understanding/non-text-contrast.html]

### 3.6 Bewegung

- M3: Expressive für Hero-Momente und Schlüsselinteraktionen, Standard für funktionale, zurückhaltende Produkte. ETA ist eher Standard, mit gezielten Ausnahmen (Abhaken, Hero). [INFERENCE] für die konkrete Zuordnung. [Quelle: https://m3.material.io/styles/motion/overview/how-it-works]
- M3: Räumliche Animationen (Position, Größe, Form) dürfen überschwingen. Farb- und Deckkraftänderungen nicht. [Quelle: https://m3.material.io/styles/motion/overview/how-it-works]
- Im Compose-Code sind Federn über `spring(dampingRatio, stiffness)` verfügbar. Die M3-Motion-Schemata liegen in Material 3 und dürfen laut Owner-Entscheidung nicht eingebunden werden. Der Vorschlag ist, eigene Werte in einem `EtaMotion`-Objekt zu sammeln. [INFERENCE] Das M3-Blog-Beispiel `spring(dampingRatio = 0.6f, stiffness = 700f)` ist ein Beispiel, kein offizielles Token. [Quelle: https://m3.material.io/blog/m3-expressive-motion-theming]
- Anthropic: Eine orchestrierte Bewegung wirkt besser als viele kleine. Bewegung, die auf eine Nutzeraktion antwortet (öffnen, aufklappen, bestätigen), ist gewollt. [Quelle: SKILL.md]
- Compose-Animationen über `animate*AsState` und `Transition`. [Quelle: https://developer.android.com/develop/ui/compose/animation/value-based]

### 3.7 Haptik

- Haptik ist im Repo derzeit nicht vorhanden (keine Treffer für `haptic`). [Beleg: grep in `app/src/main/java`]
- Android-Empfehlung: Predefined Constants nutzen (`HapticFeedbackConstants`), Stärke an Wichtigkeit koppeln, bei häufigen Ereignissen sehr leise, keine Einmal-Vibrationen (`createOneShot`, `vibrate(long)`). [Quelle: https://developer.android.com/develop/ui/views/haptics/haptics-principles und https://developer.android.com/develop/ui/views/haptics/haptic-feedback]
- Vorschlag für ETA [INFERENCE]: `CONFIRM` beim Abhaken im Heute-Tab, `REJECT` bei abgelehnten Aktionen (z. B. „Doch einplanen“ mit Konflikt), `VIRTUAL_KEY` für Stepper. Die Compose-Schnittstelle (vermutlich `LocalHapticFeedback`) ist in dieser Recherche nicht gegen Doku geprüft.

### 3.8 Leere Zustände und Mikrotexte

- Anthropic: Ein leerer Screen ist eine Einladung zum Handeln. Fehler entschuldigen sich nicht und nennen die Ursache. Aktion behält ihren Namen durch den ganzen Ablauf. Wörter nach dem, was der Nutzer versteht, nicht nach Systemstruktur benennen. [Quelle: SKILL.md, Abschnitt „More on writing in design“]
- ETA-Beispiel: `StreakBadge` zeigt „keine Serie“ bzw. „—“. Das ist sachlich und sollte Vorbild sein.
- Die Regeln zu deutschen Texten in `.claude/rules/ui-foundation.md` gelten: Kosten, Zeit, Umfang und Ausnahmen müssen erhalten bleiben, wenn gekürzt wird.

### 3.9 Icons und Illustration

- Keine Emoji in Oberflächen. Stattdessen die Canvas-Icon-Sprache (`EtaIcons.kt`) erweitern: gleiche Strichstärke, gleiche Kappen, gleiche Größe. Emoji sind nicht gestaltbar und zeigen je Gerät anderes Aussehen. [INFERENCE]
- Dekorative Formen nur bei Bildmaterial oder Leerzuständen, nicht als Füllmaterial. [Quelle: M3 Shape, „Emphasize aesthetic moments with shape“]
- Hintergrundtexturen (Verläufe, Körnung) nur, wenn die Planung sie für einen bestimmten Ort vorsieht. Anthropic empfiehlt Atmosphäre, aber für eine Planungs-App mit dichter Information ist das ein Risiko. [INFERENCE]

## 4. Prompt- und Konfigurationsbausteine

Sprache: Prompts und Snippets in Englisch, wie gewünscht. Die Regeln in `.claude/rules/` sind bereits überwiegend englische Prosa mit deutschen UI-Texten; das passt.

### 4.1 Brief- und Planungsprompt (pro Screen)

```text
Redesign the "Heute" dashboard in ETA (DashboardScreen.kt and ui/dashboard/DashboardBoxes.kt).
Do not write code yet.

1. Brief: one sentence on the subject. ETA is a German daily planner with
   self-contracts, reward points and a rewards shop. The user plans the day in
   the morning and settles it in the evening. Name three words the user already
   uses (Tagesabschluss, Sperrliste, Punkte) and keep them.
2. Design plan:
   - 4 to 6 named hex colors. Reuse the roles of EtaRedColors and EtaRedDarkColors.
   - Type roles using only EtaTheme.typography tokens.
   - One ASCII wireframe. Name the single hero element and why it is the hero.
   - Three to five principles, one sentence each.
3. Review the plan against the brief. For every part that could appear in any
   productivity app unchanged, replace it and write down what you changed and why.
4. Only after step 3, edit code, following .claude/rules/ui-foundation.md "Look".
```

### 4.2 Constraint-Block für `.claude/rules/ui-foundation.md` (Abschnitt „Look“)

Diesen Text in die kanonische Regeldatei schreiben, nicht in `AGENTS.md` kopieren (`docs/workflow.md` verbietet das Kopieren zwischen diesen Orten).

```markdown
### Look: design direction

- One hero per screen: the element that answers "what now". Everything else is
  quieter: no surface, divider or label unless it carries information.
- Shape carries meaning only. Rounded = placed by hand, square = fixed or imported
  (`shapes.draggedBlock`, `shapes.fixedBlock`). Do not add a radius for decoration.
- No emoji in UI text or as icons. Icons come from `EtaIcons` (Canvas strokes,
  same stroke width and cap). Add a missing glyph there.
- Counters, points and timers use tabular figures (`fontFeatureSettings = "tnum"`).
- Forbidden: all-caps eyebrow labels, "A · B · C" meta strings, decorative
  gradients, an accent on one word of a headline, a label above a number that
  does not need one, a right-arrow glyph on links.
- Motion answers a user action (open, expand, confirm). At most one enter
  animation per screen. Springs come from `EtaMotion` (to be created); no tween
  unless the value must be linear.
- Haptics: `CONFIRM` when a task is ticked off, `REJECT` when an action is
  refused. No one-shot vibrations.
- Contrast: text at least 4.5:1, icons, chart marks and focus rings at least 3:1
  against their neighbour.
- Before reporting a screen as done, render it and check the list in
  docs/research/llm-android-ui-design.md section 5.
```

### 4.3 Projekt-Skill (Prozedur, nicht Regel)

Datei `.claude/skills/eta-ui-design/SKILL.md` (Vorschlag, noch nicht angelegt):

```markdown
---
name: eta-ui-design
description: Design or review Compose screens in the ETA app. Use for changes under app/src/**/ui/**.
---
1. Read the "Look" section of .claude/rules/ui-foundation.md.
2. Write the design plan first (4.1). Do not edit files before it exists.
3. Edit only the files the plan names.
4. Render each changed screen (screenshot test or emulator screenshot).
5. Run the review checklist (section 5). Fix only the findings.
6. Report the screenshot path and the findings, not a summary of intent.
```

### 4.4 Screenshot-Critique-Prompt

```text
Compare the rendered screen with the design plan. Report in this order:
1. Any forbidden pattern from "Look" in ui-foundation.md, with file and line.
2. Any element without a clear job.
3. Text below 4.5:1 contrast or graphics below 3:1 against their neighbour.
4. Whether the hero is the largest and most central element on screen.
Fix only these findings. Show the new screenshot next to the old one.
```

### 4.5 Aesthetics-Block (Anthropic-Vorlage, angepasst für ETA)

Die Original-Vorlage aus dem Cookbook ist für Web-HTML formuliert. Die folgende Fassung übernimmt die Struktur und ersetzt web-spezifische Teile. [Quelle: https://platform.claude.com/cookbook/coding-prompting-for-frontend-aesthetics]

```text
<eta_aesthetics>
You tend toward generic, default outputs. Avoid them. For ETA, pick one
distinctive direction from the design plan and commit to it.
- Typography: a bundled font from res/font; no Inter, Roboto, system default,
  Arial or Space Grotesk. Use weight extremes and size jumps of 3x for display text.
- Color: one dominant surface and one sharp accent. Every color has a role.
- Motion: one orchestrated entrance on the hero; otherwise motion only answers
  a tap.
- Surfaces: no decorative gradients. Separation by spacing or a hairline.
Interpret creatively, but keep the planner dense and readable: the user reads
it every morning in under ten seconds.
</eta_aesthetics>
```

## 5. Prüfliste für einen LLM-Screen

Jeder Punkt ist mit Ja oder Nein zu beantworten. Ein Nein ist ein Befund.

1. Gibt es genau einen Hero, und ist er das größte Element?
2. Haben alle Karten denselben Radius und dasselbe Gewicht? (Dann wahrscheinlich generisch.)
3. Gibt es Emoji in Text oder als Icon?
4. Gibt es Labels oberhalb von Zahlen, die sich selbst erklären?
5. Gibt es Großbuchstaben-Eyebrows, „·“-Metazeilen oder „→“ an Links?
6. Ist nur die Systemschrift im Einsatz?
7. Haben Zahlen tabellarische Ziffern, wo sie sich bewegen (Timer, Punkte)?
8. Sind Fließtexte mindestens 4,5:1 und Grafik- oder Bedienelemente mindestens 3:1 kontrastiert?
9. Hat jede Form eine Bedeutung, oder ist sie Deko?
10. Hat jede Farbe eine Rolle (Kategorie, Zustand, Akzent)?
11. Hat jede Animation eine Nutzeraktion als Auslöser?
12. Ist eine Haptik gesetzt, die zur Wichtigkeit passt, oder fehlt sie bewusst?
13. Sind leere Zustände handlungsorientiert formuliert?
14. Sind Fehler ohne Entschuldigung und mit Ursache formuliert?
15. Wurden Screenshots gegen die Planung verglichen, und liegen sie vor?
16. Ist der Code frei von Material-Imports (`androidx.compose.material`)?

## 6. Nächste Schritte für ETA

Reihenfolge ist absichtlich klein gehalten. Zeitangaben sind Schätzungen [INFERENCE].

1. Design-Brief und Planung für den Heute-Tab erstellen (Prompt 4.1). Ergebnis: eine Planungsnotiz, nicht Code. Etwa 30 bis 60 Minuten.
2. Constraint-Block 4.2 in `.claude/rules/ui-foundation.md` als Abschnitt „Look“ einfügen. Das ist die einzige kanonische Stelle. Etwa 15 Minuten.
3. Schrift festlegen und bündeln: Datei in `app/src/main/res/font/`, `FontFamily` in `ui/theme/EtaTypography.kt`. Entscheidung Owner (Abschnitt 7). Etwa einen halben Tag inklusive Test auf dem Gerät.
4. Tonskala und Motion-Token: `ui/theme/EtaColors.kt` um eine Tonstufe erweitern, neue Datei `ui/theme/EtaMotion.kt` mit Federwerten. Etwa einen Nachmittag.
5. Hero-Entscheidung: `NowBox` in `ui/dashboard/DashboardBoxes.kt` (ab Zeile ~158) als einzige Fläche mit Gewicht; `CriticalBox`, `DeadlinesBox`, `PointsBox` auf Haarlinie-Stil umstellen. Owner-Entscheidung zur Reihenfolge (Abschnitt 7) vorher.
6. Emoji ersetzen: `DashboardBoxes.kt:656` (🔥), `DashboardBoxes.kt:703` (👑), `ReevaluationScreen.kt:757` (👑), `ReevaluationScreen.kt:958` (🎉). Danach `✓`-Glyphen in `Timeline.kt:612` und `DashboardBoxes.kt:476` durch `EtaIcons` ersetzen. Etwa 1 bis 2 Stunden.
7. Haptik an drei Stellen: Abhaken und Ablehnen in `TasksBox`/`TaskRow` (`DashboardBoxes.kt`, ab Zeile ~770). Etwa 1 Stunde, plus Gerätetest.
8. Screenshot-Prüfung einrichten, sobald die Entscheidung in Abschnitt 7 gefallen ist. Etwa einen halben bis einen ganzen Tag.
9. Review-Lauf: Prüfliste (Abschnitt 5) auf den Heute-Tab anwenden und Befunde als nächste Liste festhalten.

## 7. Entscheidungen für den Owner

Diese Punkte kann der Agent nicht allein entscheiden:

1. `AGENTS.md` verbietet `@Preview`s. Die offizielle Screenshot-Lösung von Compose setzt sie voraus. Option A: Roborazzi ohne Preview. Option B: Preview-Ausnahme für `screenshotTest`.
2. AGP-Upgrade auf 9.5.0-alpha03 oder neuer nötig für Test-Suites. Aktuell `9.3.3`.
3. Schrift: gebündelt (empfohlen [INFERENCE]) oder Google Fonts herunterladen (Play Services nötig).
4. Haptik einführen: ja oder nein. Das Repo hat heute keine.
5. Reihenfolge der Dashboard-Boxen: `.claude/rules/dashboard.md` legt sie fest. Eine Änderung braucht eine Freigabe.
6. Foundation-only bleibt gesetzt. Eine Motion-Abhängigkeit aus Material 3 ist damit ausgeschlossen. Die Werte werden kopiert, nicht eingebunden.

## 8. Was diese Recherche nicht belegt

- Keine App-Code-Änderung, kein Build, keine Tests, keine Screenshots. Das ist nicht Teil dieser Aufgabe.
- Die M3-Seiten zu Farbe und Typografie haben im Abruf nur den Cookie-Hinweis geliefert. Die Aussagen zu Farbrollen stammen daher aus der Compose-Entwicklerdoku.
- Die Compose-Haptik-Seite war nicht abrufbar (404). Die Compose-Schnittstelle ist daher `[INFERENCE]`.
- Die offizielle Stitch-DESIGN.md-Doku war nur als Meta-Zusammenfassung verfügbar. Format-Details stammen aus sekundären Quellen (`md-design.io`, `vucense.com`) und sind nicht verifiziert.
- Die Beschreibungen zu `mobile-mcp`, UI UX Pro Max und den Plugin-Installationsbefehlen (`frontend-design`, Figma) stammen aus Suchzusammenfassungen; abgerufen und gelesen wurden nur `anthropics/skills/.../frontend-design/SKILL.md`, das README und `taste-design` von `stitch-skills`, die Dateiliste und das README von `android/skills`, der Skill `android-cli` und die Android-CLI-Doku.
- Die Eignung der Skills für Compose ist nicht an einem ETA-Screen getestet.
- Apple Human Interface Guidelines wurden nicht ausgewertet, da ETA eine Android-App ist.

## 9. Quellen

Primär:

- Anthropic, „Improving frontend design through Skills“ (2025-11-12): https://claude.com/resources/articles/improving-frontend-design-through-skills
- Anthropic, Skill `frontend-design` (Apache-2.0): https://github.com/anthropics/skills/blob/main/skills/frontend-design/SKILL.md und https://github.com/anthropics/skills/blob/main/skills/frontend-design/LICENSE.txt
- Anthropic Cookbook, „Prompting for frontend aesthetics“: https://platform.claude.com/cookbook/coding-prompting-for-frontend-aesthetics
- Claude Code, „Best practices“: https://code.claude.com/docs/en/best-practices
- Material Design 3 (Google): https://m3.material.io/
- M3 Motion, „How it works“: https://m3.material.io/styles/motion/overview/how-it-works
- M3 Motion in Compose (Blog, 2025-05-20): https://m3.material.io/blog/m3-expressive-motion-theming
- M3 Shape, Prinzipien: https://m3.material.io/styles/shape/overview-principles
- Android Developers, Material 3 in Compose: https://developer.android.com/develop/ui/compose/designsystems/material3
- Android Developers, Custom design systems in Compose: https://developer.android.com/develop/ui/compose/designsystems/custom
- Android Developers, Fonts in Compose: https://developer.android.com/develop/ui/compose/text/fonts
- Android Developers, `TextStyle`: https://developer.android.com/reference/kotlin/androidx/compose/ui/text/TextStyle
- Android Developers, Drawing in Compose: https://developer.android.com/develop/ui/compose/graphics/draw/overview
- Android Developers, Value-based animation in Compose: https://developer.android.com/develop/ui/compose/animation/value-based
- Android Developers, Haptics-Prinzipien: https://developer.android.com/develop/ui/views/haptics/haptics-principles
- Android Developers, Haptic Feedback: https://developer.android.com/develop/ui/views/haptics/haptic-feedback
- Android Developers, Compose Screenshot Testing: https://developer.android.com/studio/preview/compose-screenshot-testing
- Android Developers, Screenshot Testing mit AGP-Test-Suites: https://developer.android.com/studio/preview/compose-screenshot-testing-with-testsuites
- W3C WCAG 2.2, 1.4.3 Contrast (Minimum): https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html
- W3C WCAG 2.2, 1.4.11 Non-text Contrast: https://www.w3.org/WAI/WCAG22/Understanding/non-text-contrast.html
- Figma, MCP-Server (Entwicklerdoku): https://developers.figma.com/docs/figma-mcp-server/
- Google Labs, Stitch „vibe design“ (2026-03-18): https://blog.google/innovation-and-ai/models-and-research/google-labs/stitch-ai-ui-design/
- Stitch Docs, DESIGN.md (nur Meta-Zusammenfassung abrufbar): https://stitch.withgoogle.com/docs/design-md/overview
- Android Developers, Android CLI: https://developer.android.com/tools/agents/android-cli
- Google, `android/skills` (Apache-2.0): https://github.com/android/skills und Skill `android-cli`: https://raw.githubusercontent.com/android/skills/main/devtools/android-cli/SKILL.md
- Google Labs, `stitch-skills` (Apache-2.0): https://github.com/google-labs-code/stitch-skills und `taste-design`: https://raw.githubusercontent.com/google-labs-code/stitch-skills/main/plugins/stitch-utilities/skills/taste-design/SKILL.md

Drittquellen, nur als Hinweis, nicht als Beleg:

- Paparazzi (Cash App), README: https://github.com/cashapp/paparazzi
- Roborazzi, README und Doku: https://github.com/takahirom/roborazzi
- Stitch-Code-Export, sekundär: https://www.aisuites.ai/blog/stitch-ai/ und https://uxplanet.org/google-stitch-for-ui-design-544cf8b42d52
- DESIGN.md-Format, sekundär: https://vucense.com/dev-corner/google-labs-stitch-design-md-open-source-2026/
- Skill-Verzeichnisse und Mirror (Installationsbefehle, nicht verifiziert): https://github.com/mobile-next/mobile-mcp, https://github.com/nextlevelbuilder/ui-ux-pro-max-skill, https://mcpverdict.com/mcp/servers/design/figma/
