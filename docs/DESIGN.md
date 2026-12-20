# 1N0F Studio design system

## Product principle

Studio is a focused desktop workbench for inspecting and migrating a project. It is not a setup wizard, dashboard, game client, or chat-style assistant. The interface should feel like a considered macOS desktop application: quiet, precise, readable, and predictable.

The main workspace should make the selected project and its available actions obvious without teaching the user how to use the application.

## Visual direction

Use the Onyx palette: near-black canvas, layered graphite surfaces, restrained separators, and clear typography. The visual language is macOS-first, not iOS/mobile. Use FlatLaf's macOS dark look and feel, native-feeling control proportions, restrained semantic colors, and desktop spacing. On other operating systems, keep their native window frame while retaining the macOS-inspired component styling.

Use a consistent, moderate corner radius for controls and content surfaces. Rounded components must clip their children to the same rounded geometry. A rounded outline around a square viewport is not rounded: tables, viewports, and scroll content must not paint square corners over rounded surfaces. Use the same geometry for panels, scroll panes, text fields, buttons, and segmented navigation. Avoid pill-shaped everything, oversized cards, decorative badges, onboarding illustrations, neon borders, and gradients outside the logo.

Keep the Onyx palette. Use warm orange sparingly for the primary action and current selection; reserve other semantic colors for actual status. The standalone geometric X logo is the only multicolor element.

## Main workspace

The first screen has one compact project row:
- a project-folder field;
- Browse;
- Clear;
- Analyze;
- Create copy.

Do not add a large Project heading, instructions, setup steps, or onboarding copy. The folder path is the project identity.

Selecting a folder through Browse starts analysis automatically. Dropping one project folder anywhere on the application also selects it and starts analysis. Pressing Enter in the path field analyzes that path. Analyze remains available to rerun analysis. Clear removes the selected path, findings, file inventory, metrics, and report, and returns the workspace to its empty state.

Create copy stays unavailable until a completed analysis permits migration. The source folder is never modified. Project controls are disabled during background analysis so results cannot be associated with a different folder.

After analysis, show the existing restrained metrics strip. Keep the current overall arrangement and split-view proportions; do not introduce a new dashboard layout.

## Navigation and workspace

Keep the current four-position navigation with these names:

- **Issues** shows the problems and review items found by analysis. Selecting one shows what was found, why it matters, and the next concrete action.
- **Files** shows the project inventory with search, selectable rows, file metadata, path copying, and opening through the associated desktop application.
- **Compatibility** shows automatic conversions supported by the selected profile and API families that still require manual conversion.
- **Report** shows the analysis or migration report, with copy and open actions when available.

Do not use vague labels such as Rules when the page is about compatibility. Do not change the current navigation placement or the balanced split views used by Issues and Files.

## Empty states

Empty states are plain. Show only a quiet status such as No project selected, No issues found, or No report. Do not add action buttons, onboarding instructions, multi-step guidance, logos, or promotional cards to empty states.

## Interaction contract

- Selecting a folder in the file chooser starts analysis without another click.
- One project folder can be dragged onto the application to start analysis.
- Enter in the project path field starts analysis.
- Clear resets the entire selected-project state, including the Report page.
- Analyze can be used to rerun the scan.
- Findings and file rows are selectable.
- Double-clicking a source file opens it when supported by the operating system.
- Search fields filter results as the user types.
- Copy path and copy report actions write their exact contents to the clipboard.
- Technical API names remain available in details.
- A warning says what remains unverified. A finding that prevents a copy says what must be fixed.
- A clean analysis only means that the current profile found no configured stopping issue. It is not proof of build, runtime, or gameplay compatibility.
- Long-running operations show progress and report the actual result.

## Brand

Use the standalone geometric X with a restrained gradient sampled from IntelliJ IDEA syntax colors. Do not use the user's avatar. Keep the original XineMain.png untouched and outside the packaged Studio application.
