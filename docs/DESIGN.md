# Onyx visual system

Studio uses a near-black Onyx base rather than a gray Darcula surface.

| Token | Hex | Use |
|---|---|---|
| Onyx | #000000 | Main application canvas |
| Sidebar | #050508 | Persistent navigation |
| Panel | #0B0C11 | Main content surfaces |
| Elevated | #13141C | Inputs and raised controls |
| Border | #2B2E3A | Strong but restrained separators |
| Primary text | #F6F8FC | Headings and important values |
| Secondary text | #A1AABC | Supporting labels |
| Cyan | #35D8F2 | Active navigation and primary accent |
| Blue | #5B91FF | Secondary accent |
| Purple | #AD77FF | Structural analysis |
| Green | #71E29D | Verified local operation |
| Amber | #FFBE59 | Warnings and manual review |
| Red | #FF5E77 | Blocking errors |

## Rules

- Preserve a true black canvas. Do not lift the entire interface into charcoal.
- Give panels and borders enough contrast to make hierarchy visible without adding decorative noise.
- Reserve saturated colors for meaningful states and code semantics.
- Navigation stays fixed on the left. The selected location is always visible.
- Every page has a title, a one-line explanation, and a stable content area.
- Use the supplied XineMain.png as a circular, center-cropped avatar. Increase saturation and contrast moderately at render time; do not alter the source file.
- The 1N0F mark is a geometric bridge/connection symbol. It must remain legible at small icon sizes and avoid ambiguous silhouettes.
- No novelty mascots, jokes, meme language, fake progress indicators, or ornamental neon.
