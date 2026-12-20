# 1N0F Studio design

## Product principle

Studio is a desktop tool for one job: take a Minecraft source project and create a separate Forge-target copy using the selected migration profile. The first use should not require learning migration terminology or navigating a dashboard.

The visible workflow is:

1. Drop a project folder or choose it with Browse.
2. Press Port project.
3. Read the result and open the generated copy or report.

There is no separate Analyze step and no separate Create copy step. Port project runs the existing scanner, planner, and strict migration service as one operation.

## Visual direction

Use the Onyx palette: near-black canvas, graphite surfaces, quiet separators, and clear typography. Keep the macOS-first FlatLaf dark theme and the host operating system's native window frame.

Only buttons may have rounded corners. All other UI surfaces are square: panels, split panes, table viewports, scroll panes, text fields, search fields, progress bars, and the logo backplate. Do not simulate rounded cards with square children inside them. Avoid pill-shaped non-button controls, large metrics, decorative badges, onboarding copy, chat-like explanations, and dashboard ornament.

Use warm orange for the main Port project action and current selection. Use red and amber only for actual blockers and review items. Keep the geometric X as the only multicolour brand element.

## Main workspace

The project row contains only:
- the project path field, which accepts a dropped folder;
- Browse;
- Clear;
- Port project.

Do not show Analyze, Create copy, metric cards, compatibility catalogues, or a navigation bar. Choosing a folder does not start work. It only selects the source. Pressing Port project, or Enter in the path field, runs the full operation.

The output is created in a new sibling folder named `<project>-forge-copy`. If that folder already exists, append `-2`, `-3`, and so on. Never overwrite an existing destination. Never modify the source folder.

## Results

The same workspace displays the result of the last port attempt.

When strict migration finds blockers, show that no output was created and list the blocking and review items. Selecting an item explains:
- what was found;
- why it matters;
- the next concrete action.

Allow opening the affected source file and copying its path.

When a copy is created, show its exact output path and provide Open output, Open report, and Copy report actions. Display all review items returned by the migration profile. Do not claim that the target project was built, launched, or tested in Minecraft.

A successful migration operation means only that the transformed copy and its report were created. It is not proof of build, runtime, or gameplay compatibility.

## Interaction contract

- A single project folder can be dropped anywhere on the application.
- Browse selects a folder without starting migration.
- Enter in the project path field starts the same operation as Port project.
- Clear resets the selected path and all displayed results.
- Project controls are disabled while migration runs.
- Findings are selectable; double-clicking one opens its source file when supported.
- Copy path and Copy report write their exact contents to the clipboard.
- Empty state is one quiet line: No project selected.
- Progress and status text must report the actual operation and result.

## Brand

Use the standalone geometric X with a restrained gradient sampled from IntelliJ IDEA syntax colours. Keep the user's original XineMain.png untouched and outside the packaged Studio application.
