# 1N0F Studio design system

## Product principle

Studio must guide someone who does not know Minecraft loader terminology. The first screen explains the complete task in three visible steps using everyday language: choose the folder with the mod's files, check it, and create a separate Forge copy. Every finding explains what happened, why it matters, and what to do next.

## Visual direction

Use current iOS/macOS interaction language adapted to a Windows desktop tool. Keep the Onyx palette: near-black canvas, layered graphite surfaces, soft separators, and generous spacing. Corners are visibly rounded throughout, not only on large cards: controls, search fields, buttons, list containers, and workflow steps all use the same rounded geometry. The first screen uses plain-language action labels and does not expect users to know what a source set, blocker, or migration profile is.

Use a restrained iOS-like semantic palette: warm orange for the next action, green for completed/ready, yellow for review, red for actions that cannot proceed, and pink/mint for file categories. Do not use blue or violet as decorative accents. The IntelliJ IDEA syntax gradient belongs only to the standalone X logo.

## First-run experience

The main screen tells the user exactly what to do:
1. Choose the folder containing the mod's source code.
2. Check the project to see what needs attention.
3. Create a separate Forge copy when the check allows it.

Each step is visible, has a short explanation, and is clickable when its action is available. The source folder is read-only. The output chooser explains that a separate copy will be created.

## Navigation

Keep one project workspace with Check, Files, Changes, and Summary.

- Check lists findings in plain language. Selecting one shows what was found, why it matters, and what to do next. Avoid unexplained severity jargon.
- Files offers search, selectable rows, file metadata, path copying, and opening a file through its associated desktop application.
- Changes shows which exact symbol rewrites are available and which API families need a developer's change.
- Summary supports copying the report and opening the generated report after migration.

A compiled JAR is not a substitute for source code and is not a separate migration mode.

## Interaction contract

- Empty states explain the next useful action and provide a working button.
- Every finding and file row is selectable. Double-clicking a source file opens it when supported by the operating system.
- Search fields filter results as the user types.
- Copy path and copy report actions write their exact contents to the clipboard.
- Findings use plain language in lists and details. Technical API names remain available in the details.
- A warning says the copy is still allowed and what remains unverified. A finding that prevents copy says what must be fixed.
- A clean check only means that the current profile found no configured stopping issue. It is not proof of build, runtime, or gameplay compatibility.
- The create-copy action remains unavailable until a check completes with no stopping findings.
- Long-running operations show progress and report the actual result.

## Layout contract

Use a consistent alignment grid and spacing scale. Keep the top brand strip flush to the top and status footer flush to the bottom. The path field flexes; its actions share one baseline. Three rounded workflow cards sit immediately beneath it. Navigation sits above the active work area.

Check and Files use a balanced split view: searchable results on the left, contextual explanation on the right. Tables fill available space. Avoid nested decorative cards, square input borders, unexplained jargon, or floating controls.

## Brand

Use a standalone geometric X with a restrained gradient sampled from IntelliJ IDEA syntax colors. Do not use the user's avatar. Keep the original XineMain.png untouched and outside the packaged Studio application.
