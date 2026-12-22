# Design System — Spatial Titanium & Optical Obsidian (`v4.0.0`)

## 1. Visual Direction & Inspiration
Flagship industrial precision software inspired by **Apple visionOS optical glass**, **Apple Card titanium specular sheen**, **Porsche Taycan / Lucid Air digital cockpit**, and **Leica horological instruments**.
Never fall back to flat dead grey, generic gold neon frames, rainbow RGB gradients, or heavy blurred background soup.

## 2. Atmosphere, Canvas & Anti-Banding (`CinematicVideoBgView.java`)
- **Live Optical Backdrop (ON by default):** Crisp sapphire-crystal aurora loop (`THEME_ASTROLABE`) or Singularity (`THEME_SILK`), zero muddying blur over the scene; `THEME_STUDIO_MATTE` preserved as an explicit battery-saving mode via header toggle & Lab.
- **Multi-Layer Cinema Scrim:** Radial outer edge vignette + bottom floor fade (`#EC080A0F` beneath floating dock) + top bar contrast veil, leaving an open atmospheric center.
- **64×64 Procedural Optical Micro-Grain:** Cached monochrome `BitmapShader` (~2.8% opacity) composited across dark surfaces and optical glass cards to eliminate OLED gradient banding.
- **Foreground Power Discipline:** Media decoder and gyroscope listeners strictly pause/unregister in `onPause()` / `onStop()`.

## 3. Optical Obsidian Glass & Gyro Rim Light (`EliteUiComponents.java`)
- **Smoked Obsidian Glass Tint:** Semi-translucent dark layers (`#AD0D111A` -> `#A3090C13`, opacity `0.58–0.68`, adjustable via Light / Balanced / Contrast presets) so live depth breathes through while foreground text keeps >10:1 legibility.
- **Android 13+ AGSL (`RuntimeShader`):** Soft Fresnel perimeter edge luminescence & tilt-driven refraction glint in isolated `AgslGlassHelper`, with multi-layer `Canvas` gradient fallback on API 30–32.
- **Gyro Specular Rim Light (`TiltLightController`):** Foreground `TYPE_ROTATION_VECTOR` / `TYPE_GRAVITY` listener (plus subtle slow sinusoidal ambient drift when stationary) rotates a crisp `0.95dp` platinum-sapphire edge glint along every glass perimeter.

## 4. Typography (`AppTypography.java`)
Bundled offline `.ttf` families in `app/res/font/`:
- **Manrope** (`400 / 500 / 600 / 700`): Full Cyrillic + Latin display headlines, card titles, body, buttons.
- **JetBrains Mono** (`500 / 600`, `fontFeatureSettings = "tnum"`): Power Watts, Voltage/Current, trigger counts, hardware diagnostics.
- Strict equal-height single-line buttons (`OpticalCtaButton`) & full `font_scale 1.3x` legibility.

## 5. Key Focal Instruments
1. **Cockpit Hero Reactor (`TactileTriggerDialView`):** 60 calibrated bezel ticks, slow rotating sapphire-ice orbital photon arc, 4s harmonic volumetric aura; smooth **450ms pause transition** collapsing the arc into brushed matte titanium with warm amber status accent.
2. **Hero CTA Pair (`OpticalCtaButton`):** Single-line optical glass capsules with inline vector glyph & localized pinpoint aura (ceramic white primary sweep + smoked glass secondary).
3. **Floating Optical Glass Dock (`SegmentedDockView`):** Translucent bottom capsule with top gyro specular chamfer and **Liquid Pill Indicator** gliding with `OvershootInterpolator(1.25f)` + synchronized icon hop.
4. **Charging Monitor Power Arc (`PrecisionPowerArcView`):** Porsche Taycan telemetry gauge with wattage-tiered sweep gradient (ice blue `<15W`, sapphire `15–45W`, cyan surge `45W+`), orbiting flow particles scaled to wattage, and smooth `ValueAnimator` numeric interpolation.
5. **Haptic Choreography (`HapticEngine.java`):** `VibrationEffect.Composition` ticks (`PRIMITIVE_TICK`) on dock/slider navigation, crisp clicks (`PRIMITIVE_CLICK`) on controls, rising/falling dual-primitive ignition (`PRIMITIVE_QUICK_RISE` + `PRIMITIVE_CLICK`) on Master Switch / Reactor trigger.
6. **Staggered Micro-Motion:** Block reveal choreography (`14dp -> 0`, `35ms` stagger) on launch & tab transitions, spring press feedback (`0.96f -> Overshoot`).
7. **Compact Sectioned Layout (`v4.0.0`):** Tight 2-column optical obsidian tile grids (`createCompactGrid2Col`), inline collapsible subpanels (Back Tap live pulse calibrator, Bottom Pill IME auto-hide & tuning, 3D surface style, Vivo keys), and embedded `ChargingCurveView` session power/thermal trace.
