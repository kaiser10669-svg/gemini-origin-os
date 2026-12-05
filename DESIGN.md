# Gemini by kaiser — Design System (`v3.9+` Ceramic Obsidian)

Built under `pbakaus/impeccable` Operate-mode & native Android craft standards.

## Visual World
**OriginOS Ceramic Obsidian & Studio Slate** — a calm, hardware-grade system instrument inspired by Leica / Dieter Rams / OriginOS 5 Dark Mode / Linear. Zero "AI slop": no black-and-gold neon rims, no glossy specular card overlays, no nested bordered icon boxes inside cards, no eyebrow kickers above titles, no text drop shadows over noisy backgrounds.

## Color Tokens (`EliteUiComponents`)
- **Canvas (`COL_BG`):** `#0A0B0E` (warm-neutral deep obsidian, subtle radial studio light `#131620` at top)
- **Surface L1 (`COL_SURFACE`):** `#13151B` with single hairline `0x16FFFFFF` (`0.75dp`)
- **Surface L2 / Interactive Well (`COL_WELL`):** `#1B1E26` with hairline `0x1CFFFFFF`
- **Modal Surface (`COL_SOLID_SURFACE_TOP`):** `#14171F` with hairline `0x1EFFFFFF`
- **Primary Ink (`COL_INK`):** `#F4F6FA` (ceramic white, zero harsh `#FFFFFF` glare)
- **Secondary Ink (`COL_SECONDARY`):** `#98A1B3` (steel cool-gray, WCAG AA > 6.5:1)
- **Tertiary / Metadata (`COL_TERTIARY`):** `#697285`
- **Inset Hairline Divider (`COL_DIVIDER`):** `0x14FFFFFF`
- **Primary Accent (`COL_ACCENT` / legacy alias `COL_GOLD`):** `#5B95FF` (calm OriginOS / Gemini Cobalt Blue, 10% accent rule — used ONLY for active switches, selected indicators, and key telemetry highlights)
- **Primary High-Contrast CTA Surface:** `#F4F6FA` ceramic white with `#0A0B0E` obsidian ink
- **Semantic Status Only:** Emerald `#32D583` (active/charging), Amber `#F5A524` (paused/warm), Crimson `#F05252` (off/error/hot)

## Typography (`AppTypography`)
- **Primary UI Face:** `Manrope` (Regular 400, Medium 500, SemiBold 600, Bold 700) — full Cyrillic + Latin, bundled offline in `app/res/font/`.
- **Telemetry & Data Face:** `JetBrains Mono` (Medium 500, SemiBold 600) — strictly for numeric readings (W, V, A, mAh, °C, ms, %, versions) with `tnum`.
- **Roles:** Display Title `23sp` Bold (`-0.025em`) · Modal Title `18sp` SemiBold · Card Title `15sp` SemiBold · Row Title `14.5sp` Medium · Body `12.5sp` Regular · Section Caption `11.5sp` SemiBold.

## Anti-Slop Laws
1. **No nested cards / no box-inside-box:** List icons sit cleanly on the card surface without bordered squares around them.
2. **No eyebrows/kickers above headings:** Headings stand on their own weight.
3. **No gradients or top-sheen highlights on cards:** Elevation comes strictly from tonal surface contrast + crisp 1px hairlines.
4. **Ambient video wallpaper is opt-in (OFF by default):** When enabled by user, rendered with native Android 12+ GPU `RenderEffect` blur (`28f`) + heavy matte scrim so text legibility never degrades.
5. **Minimum 48dp touch targets** and inset `52dp` row dividers aligned cleanly with row text.
