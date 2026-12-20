# 1N0F Studio design system

## Product principle

Studio exists to make the NeoForge 1.21.1 → Forge 1.20.1 migration workflow understandable without requiring users to know loader internals. Every visible item must answer one of three questions: what was found, why it matters, and what can be done next.

## Visual direction

Use the interaction language of current iOS and macOS system applications, adapted to a Windows desktop engineering tool. The canvas remains Onyx: near-black background, several restrained graphite surface levels, thin separators, precise alignment, and consistent corner geometry. Use Segoe UI as the Windows fallback.

Use a restrained iOS-like semantic palette: warm orange for primary actions and review-required states, green for clear/success states, yellow for warnings, red for operations that cannot proceed, and pink/mint for distinct file categories. Do not use blue or violet as decorative accents. The multicolor IntelliJ IDEA syntax gradient belongs only to the standalone X logo.

## Information architecture

One active source project and one primary workflow. The main workspace contains the source path and actions, factual scan metrics, and segmented views for Analysis, Files, Rules, and Report.

- Analysis lists actionable findings. Selecting one opens a plain-language explanation with its impact, exact file, and next step. Avoid unexplained severity jargon.
- Files offers search, selectable rows, file metadata, path copying, and opening files through the operating system's associated application.
- Rules makes mappings and manual gates selectable, showing what each rule changes and why it is safe or requires manual work.
- Report supports copying the report and opening the generated report file after a migration.

A compiled JAR is not a substitute for source code and is not a separate migration mode.

## Interaction contract

- Every row that represents an item is selectable. Double-clicking a source-file row opens that file when the operating system supports it.
- Search fields filter the corresponding table as the user types.
- Copy path and copy report actions write the exact content to the system clipboard and update the status line.
- The source project is read-only. Opening a source file does not modify it.
- A finding that prevents copy must say what cannot be created and why. It must provide a concrete next step based on the finding code and the actual symbol/file.
- Warnings must clearly say whether the project copy can still be created and what remains unverified.
- A clean analysis means only that the current profile found no configured stopping issue. It is not build, runtime, or gameplay parity.
- The create-copy action remains disabled until analysis completes and no stopping findings exist.
- All long-running operations run off the UI thread and report their actual result.
- The report view can copy its current contents. After migration, it can open the generated report file.

## Layout contract

Use one consistent content inset and alignment axis. Keep the top brand strip flush to the window edge and the status footer flush to the bottom. The source field uses flexible width; its actions share one baseline. Segmented navigation sits above the active work area.

Analysis and Files use a balanced split view: searchable results on the left, contextual inspector on the right. The inspector explains the currently selected item. Rules use a similarly purposeful split layout. Tables expand to available space. Avoid nested decorative cards, arbitrary split panes, repeated explanatory subtitles, and floating elements.

## Brand

Use a standalone geometric X with a restrained gradient sampled from IntelliJ IDEA syntax colors. Do not use the user's avatar. Keep the original XineMain.png untouched and outside the packaged Studio application.
