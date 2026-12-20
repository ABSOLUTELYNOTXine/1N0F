# 1N0F Studio design

## Product principle

Studio is a desktop tool for one job: take a Minecraft source project and create a separate Forge-target copy using the active migration profile. The first use should not require learning migration terminology or navigating a dashboard.

The active profile is currently Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge. Show this direction in the title bar. Do not imply that arbitrary Minecraft versions or loaders are supported.

The visible workflow is:

1. Drop a mod source folder or choose it with Browse.
2. Confirm the destination folder shown under the path.
3. Press Port to Forge.
4. Read the result and open the generated copy or report.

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

The active profile direction remains visible in the title bar. The path field placeholder is Mod source folder. The empty workspace gives one direct affordance: Drop a mod source folder here. State that the accepted input is a Gradle source project, not a JAR, and that unsupported changes are reported instead of guessed. Browse is already visible in the project row and must not be repeated as empty-state text. After selection, replace the drop prompt with a quiet Ready to port state; while work runs, show Porting project….

Below the row, show the planned output folder name and state that the original is never changed. Once a valid folder is selected, preview the actual collision-safe destination name. Do not make the user guess where the result goes.

Choosing or dropping a folder only selects it. Pressing Port to Forge, or Enter in the path field, runs the full operation.

Before creating output, Studio verifies that the folder contains a Gradle build file and a recognizable NeoForge marker in build configuration, source, or metadata. A folder that does not look like a NeoForge source project is rejected with a useful explanation; it must never receive a misleading “Copy created” result.

The output is created in a new sibling folder named `<project>-forge-copy`. If that folder already exists, append `-2`, `-3`, and so on. Never overwrite an existing destination. Never modify the source folder.

## Results

The same workspace displays the result of the last port attempt.

When strict migration finds blockers, show how many items must be fixed, how many additional items need review, and state that no copy was created. Use plain statuses such as Must fix, Review, and Info rather than internal enum names.

The findings table must reserve enough width for status and file path while leaving the remaining space for the explanation. Do not truncate the useful part of a finding when there is room to display it.

Selecting an item explains:
- what was found;
- why it matters;
- the next concrete action.

Keep these explanations stacked naturally near the top of the inspector. Do not stretch short explanations across the full panel height and leave huge empty gaps. Allow opening the affected source file and copying its path.

When a copy is created, show its exact output path and provide Open output, Open report, and Copy report actions. The result must state that build and Minecraft tests have not run. A created copy is not a verified working mod.

## Interaction contract

- A single project folder can be dropped anywhere on the application or directly onto the path field.
- Browse selects a folder without starting migration.
- Enter in the project path field starts the same operation as Port to Forge.
- Clear resets the selected path and all displayed results.
- Project controls are disabled while migration runs.
- Findings are selectable; double-clicking one opens its source file when supported.
- Copy path and Copy report write their exact contents to the clipboard.
- The output preview changes when the selected folder or an existing destination changes.
- Progress and status text must report the actual operation and result.

## Brand

Use the standalone geometric X with a restrained gradient sampled from IntelliJ IDEA syntax colours. Keep the user's original XineMain.png untouched and outside the packaged Studio application.
