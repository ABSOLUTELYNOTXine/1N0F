# 1N0F Studio design system

## Product principle

Studio is a focused desktop workbench for inspecting and migrating a project. It is not a setup wizard, dashboard, game client, or chat-style assistant. The interface should feel like a considered engineering application: quiet, precise, readable, and predictable.

The main workspace should make the project folder and the available actions obvious. Findings and rules must explain their actual meaning without hiding the technical details needed to act on them.

## Visual direction

Use the Onyx palette: near-black canvas, layered graphite surfaces, restrained separators, and clear typography. Use warm orange sparingly for the primary action and current selection; reserve semantic colors for actual status. Keep the geometric X logo as the only multicolor element.

Use a consistent desktop spacing grid and modest corner radii. Controls and content panels should be rounded, but not inflated into pills. Avoid oversized cards, nested cards, decorative badges, numbered step tiles, giant empty-state illustrations, gradients outside the logo, neon borders, and game-client styling.

Do not imitate an AI dashboard or chatbot. No marketing slogans, fake conversational copy, or decorative onboarding.

## Main workspace

The first screen has one compact project header:
- a Project heading;
- a project-folder field;
- Browse, Analyze, and Create copy actions on one baseline.

Do not display source and target Minecraft version strings in the main application chrome. Version compatibility belongs to the migration profile and technical report, not the primary workspace header.

Analyze is available only when the selected folder exists. Create copy stays unavailable until a completed analysis permits migration. The source folder is never modified.

After analysis, show a restrained metrics strip. Do not add a three-step workflow strip or make decorative panels clickable.

## Navigation and workspace

Keep one workspace with Analysis, Files, Rules, and Report.

- **Analysis** shows findings in a searchable table. Selecting a finding displays what was found, why it matters, and the next concrete action.
- **Files** shows the project inventory with search, selectable rows, file metadata, path copying, and opening through the associated desktop application.
- **Rules** shows exact symbol mappings and manual gates with their technical identifiers and explanations.
- **Report** shows the generated report, with copy and open actions when available.

Analysis and Files use a balanced split view: results on the left, contextual details on the right. Tables should use the available space without decorative framing.

## Empty states

Empty states are plain and contextual. Use a short heading, one sentence explaining the state, and at most one relevant action. Do not use large promotional cards, a standalone logo illustration, status badges, or multi-step instructions.

## Interaction contract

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
