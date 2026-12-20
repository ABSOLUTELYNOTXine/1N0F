# 1N0F Studio design system

## Product principle

Studio exists to shorten the NeoForge 1.21.1 → Forge 1.20.1 porting workflow. The interface must make the next useful action obvious and keep evidence close to the action that produced it. It is not a general-purpose file browser, archive viewer, or dashboard.

## Visual direction

Use the interaction language of current iOS and macOS system applications, adapted to a Windows desktop engineering tool. The canvas remains Onyx: near-black background, several restrained graphite surface levels, thin separators, precise alignment, and consistent corner geometry. Use Segoe UI as the Windows fallback.

The interface is not monochrome. Apply an iOS-like semantic palette only where it communicates real state or file category:

- warm orange for the primary action and review-required states;
- green for successful or clear results;
- yellow for warnings that do not block migration;
- red for blockers and failures;
- pink and mint for distinct file categories or secondary state.

Do not use blue or violet as decorative UI accents. The multicolor IntelliJ IDEA syntax gradient belongs only to the standalone X logo.

## Information architecture

There is one primary workflow and one active source project. Therefore there is no permanent sidebar with destinations that split the same task across separate screens.

The main workspace contains:
1. Source project path and the actions that operate on it.
2. A compact factual summary after analysis: files, Java sources, modules, and matched mappings.
3. A segmented switcher for Analysis, Files, Rules, and Report.

Analysis is the default view and prioritizes blockers and manual review. Files exposes the complete scan inventory. Rules shows only the selected profile's actual mappings and manual gates. Report shows the latest real plan or migration report.

Do not add a JAR mode until archive inspection directly contributes to the source-project migration workflow. A compiled JAR is not a replacement for original source code.

## Layout contract

- Use one consistent content inset and alignment axis. The title, project path, section switcher, tables, and footer align to the same left and right edges.
- The window header is flush to the top and spans the full window. Its logo and title share one baseline.
- The status footer is flush to the bottom and uses the same horizontal inset as the content.
- The source path field takes the flexible width. Choose, Analyze, and Create copy stay grouped on the same baseline at its right.
- Metrics are a single aligned strip with separators, not four floating cards.
- The selected section uses a restrained warm tint. Do not put controls in decorative containers.
- Main tables expand to fill the available work area. Avoid arbitrary split panes and nested cards.
- Use whitespace to separate hierarchy, not explanatory paragraphs. Labels should be short and should not repeat the visible purpose of a control.
- Elements align to a consistent 4-point spacing scale. No floating, oddly centered, or arbitrarily inset elements.

## Interaction

- Scanning and planning happen locally.
- The source project is read-only.
- Creating a migrated copy is enabled only after a scan with no blockers; output is always a new directory.
- Long-running operations run off the UI thread and report their actual result.
- Never show a success state for a build, runtime, or gameplay validation that has not run.
- Use native folder selection for source and output paths. Errors explain the action that failed and leave source files unchanged.

## Brand

Use a standalone geometric X with a restrained gradient sampled from IntelliJ IDEA syntax colors. Do not use the user's avatar. Keep the original XineMain.png untouched and outside the packaged Studio application.
