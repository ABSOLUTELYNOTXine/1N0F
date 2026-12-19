# 1N0F Studio design system

## Direction

Studio follows the restraint and interaction language of modern iOS and macOS system applications, adapted to a near-black Onyx canvas. It is a desktop engineering tool, not a game launcher or neon terminal.

## Surfaces

| Token | Hex | Use |
|---|---|---|
| Canvas | #0C0C0D | Main application background |
| Sidebar | #101011 | Navigation surface |
| Surface | #18181A | Cards and content panels |
| Surface elevated | #222224 | Inputs, selected navigation, secondary controls |
| Border | #303033 | Subtle separators |
| Primary text | #F4F4F5 | Main content |
| Secondary text | #A7A7AB | Descriptions and metadata |
| Tertiary text | #77777C | Supporting labels |

## Accent policy

The interface itself is monochrome. It does not use blue, cyan, violet, or decorative gradients for navigation, cards, or primary actions.

The standalone X mark uses a restrained gradient sampled from familiar IntelliJ IDEA syntax colors: muted orange, yellow, green, and blue. This gradient belongs to the mark only. It is not a UI accent.

Semantic colors are limited to status communication: muted green for successful local operations, amber for manual review, and muted red for blockers or errors.

## Layout and interaction

- Three primary destinations: Project, Rules, and Activity.
- Project is the default workspace. Folder selection, scanning, findings, and migration actions stay together.
- Rules shows only mappings and manual gates actually loaded from the active profile.
- Activity shows the latest real scan, plan, or migration report. It does not simulate validation stages.
- Prefer generous spacing, compact labels, readable typography, rounded controls, and thin separators.
- Use Segoe UI as the Windows system font fallback. Avoid display fonts and decorative uppercase text except for small metadata labels.
- The source project is always read-only. Migration output is always a new directory.
- Do not display the supplied XineMain.png as a profile picture or brand mark. Preserve the original file unchanged and do not package it into Studio.
- No mascot, dragon, bridge, avatar, neon glow, fake progress, decorative KPI, or unsupported success claim.
