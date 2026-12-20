# 1N0F Studio design

## Product principle

Studio is a desktop tool for one job: take a Minecraft source project and create a separate Forge-target copy using the active migration profile. The first use should not require learning migration terminology or navigating a dashboard.

The active profile is currently Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge. Keep that technical configuration in the profile and documentation, not as a persistent label in the Studio window.

The visible workflow is:

1. Drop a mod source folder or choose it with Browse.
2. Press Port to Forge.
3. Download the generated project ZIP.

There is no separate Analyze step and no separate Create copy step. Port to Forge runs source preflight, scanning, planning, and strict migration as one operation.

## Visual direction

Use the Onyx palette: near-black canvas, graphite surfaces, quiet separators, and clear typography. Keep the macOS-first FlatLaf dark theme and the host operating system's native window frame.

Only buttons may have rounded corners. All other UI surfaces are square: panels, split panes, table viewports, scroll panes, text fields, search fields, progress bars, and the logo backplate. Do not simulate rounded cards with square children inside them. Avoid pill-shaped non-button controls, large metrics, decorative badges, onboarding copy, chat-like explanations, and dashboard ornament.

Use warm orange for the main Port to Forge action and current selection. Use red and amber only for actual blockers and review items. Keep the geometric X as the only multicolour brand element.

## Main workspace

The project row contains only:
- the project path field, which accepts a dropped folder;
- Browse;
- Clear, shown only after a path is selected;
- Port to Forge.

The path field placeholder is Project folder. Keep the empty workspace to a single drop affordance. Do not show profile strings, output previews, or explanatory paragraphs in the main window. After selection, show Ready to port; while the operation runs, show Porting project…. The preflight must reject folders that are not source projects for the active profile.

Do not show a permanent output-path preview. The generated folder is created beside the source using the collision-safe name, and the source remains unchanged.

Choosing or dropping a folder only selects it. Pressing Port to Forge, or Enter in the path field, runs the full operation.

Before creating output, Studio verifies that the folder contains a Gradle build file and a recognizable NeoForge marker in build configuration, source, or metadata. A folder that does not look like a NeoForge source project is rejected with a useful explanation; it must never receive a misleading “Copy created” result.

The output is created in a new sibling folder named `<project>-forge-copy`. If that folder already exists, append `-2`, `-3`, and so on. Never overwrite an existing destination. Never modify the source folder.

## Results

The same workspace displays the result of the last port attempt.

When strict migration finds blockers, show the issue list across the available width. No output copy and no ZIP download action are shown. Keep issue labels short and allow opening the affected source file or copying its path.

When a source copy is created, label the result `Source copy created`. This state means only that the staged source transformation completed. It does not mean that Gradle ran, a mod JAR was produced, or the project passed runtime checks. Show the issue list only when findings exist. The right side becomes the primary result action: Download ZIP, with Open folder as a secondary action. The ZIP contains the generated source project and its migration report under one root folder. It is not a compiled mod JAR. Do not add a verbose technical inspector or repeat the output path in the result.

## Interaction contract

- A single project folder can be dropped anywhere on the application or directly onto the path field.
- Browse selects a folder without starting migration.
- Enter in the project path field starts the same operation as Port to Forge.
- Clear resets the selected path and all displayed results.
- Project controls are disabled while migration runs.
- Findings are selectable; double-clicking one opens its source file when supported.
- Copy path writes the selected source path to the clipboard.
- Download ZIP opens a save dialog and packages the generated project and report. Existing archives are replaced only after explicit confirmation.
- Progress and status text must report the actual operation and result.

## Brand

Use the standalone geometric X with a restrained gradient sampled from IntelliJ IDEA syntax colours. Keep the user's original XineMain.png untouched and outside the packaged Studio application.
