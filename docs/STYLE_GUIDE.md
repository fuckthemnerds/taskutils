# Tasker (TaskForge) — IBM Carbon v11 Style Guide

This document defines the visual design system for the **Tasker** Android companion app (`:androidApp`). It aligns Tasker directly with the **IBM Carbon Design System v11 (Gray 100 Dark Theme)** aesthetic established in `rsvp-reader`, adapted for native Jetpack Compose and Android system surfaces.

---

## 1. Design Philosophy

- **Gray 100 Dark-First**: Built on Carbon's `#161616` canvas with high-contrast `#F4F4F4` typography and IBM Blue 60 (`#0F62FE`) interactive accents.
- **No Material You Overrides**: Dynamic wallpaper color extraction (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) is intentionally disabled so the Carbon palette remains consistent across all devices.
- **Zero-Radius Architectural Geometry**: Every surface—cards, buttons, chips, text fields, dialogs, bottom sheets, FAB, badges, and home screen widgets—uses `0.dp` corner radius (`RectangleShape`).
- **Flat Layering Over Drop Shadows**: Elevation shadows (`0.dp`) and Material 3 tonal elevation (`0.dp`) are omitted. Visual hierarchy is communicated strictly through Carbon's stepped surface layers (`Background` -> `Layer01` -> `Layer02` -> `Layer03`) paired with `1.dp` hairline borders (`BorderSubtle` `#393939`) and `3.dp`–`4.dp` semantic/project accent strips.

---

## 2. Color Tokens (Carbon v11 Gray 100)

| Carbon CSS Token | `CarbonTokens` Constant | Hex | M3 `ColorScheme` Mapping | Usage |
|---|---|---|---|---|
| `--cds-background` | `Background` | `#161616` | `background` | Root app canvas, scaffold background, modal content backdrop |
| `--cds-background-hover` | `BackgroundHover` | `#262626` | — | Hover/pressed state on root background |
| `--cds-layer-01` | `Layer01` | `#262626` | `surface`, `surfaceContainerLow` | Primary cards, TopAppBar, NavigationBar, BottomSheet, Kanban columns, Dialogs |
| `--cds-layer-02` | `Layer02` | `#393939` | `surfaceVariant`, `surfaceContainer` | Nested cards inside Layer 01 (e.g., Kanban task cards), progress tracks, snackbar |
| `--cds-layer-03` | `Layer03` | `#525252` | `surfaceContainerHigh` | Tertiary nested containers, secondary button fills |
| `--cds-layer-hover` | `LayerHover` | `#353535` | — | Interactive hover/pressed surface on Layer 01 |
| `--cds-layer-active` | `LayerActive` | `#4C4C4C` | — | Selected/active list items and chips |
| `--cds-field` | `Field` | `#262626` | — | Text input background (`OutlinedTextField`) |
| `--cds-field-hover` | `FieldHover` | `#353535` | — | Text input hover/focused background |
| `--cds-border-subtle` | `BorderSubtle` | `#393939` | `outlineVariant` | Default `1.dp` borders, dividers, card outlines |
| `--cds-border-strong` | `BorderStrong` | `#8D8D8D` | `outline` | Strong borders, modal drag handles, unselected radio/checkbox outlines |
| `--cds-border-inverse` | `BorderInverse` | `#FFFFFF` | — | High-contrast inverse borders |
| `--cds-text-primary` | `TextPrimary` | `#F4F4F4` | `onBackground`, `onSurface` | Primary headings, task titles, body copy |
| `--cds-text-secondary` | `TextSecondary` | `#C6C6C6` | `onSurfaceVariant` | Descriptions, metadata, unselected navigation labels |
| `--cds-text-placeholder` | `TextPlaceholder` | `#6F6F6F` | — | Input placeholders and helper text |
| `--cds-text-on-color` | `TextOnColor` | `#FFFFFF` | `onPrimary`, `onError` | Text/icons placed on `#0F62FE` or `#DA1E28` fills |
| `--cds-interactive` | `Interactive` | `#0F62FE` | `primary` | Primary buttons, FAB, active borders, progress fills |
| `--cds-interactive-hover` | `InteractiveHover` | `#0353E9` | — | Pressed/hover primary interactive state |
| `--cds-interactive-active` | `InteractiveActive` | `#002D9C` | `primaryContainer` | Deep pressed state / selected container tint |
| *(Blue 50)* | `InteractiveOnDark` | `#4589FF` | `onPrimaryContainer` (tint) | High-contrast blue text & icons on `#161616` / `#262626` dark surfaces |
| `--cds-support-error` | `SupportError` | `#DA1E28` | `error` | Overdue indicators, destructive buttons, quarantine accent bar |
| *(Red dark tint)* | `ErrorSurface` / `ErrorText` | `#3B1114` / `#FF8389` | `errorContainer` / `onErrorContainer` | Quarantine banner and overdue due-date badges |
| `--cds-support-success` | `SupportSuccess` | `#24A148` | — | Success status accents, completed badges |
| *(Green dark tint)* | `SuccessSurface` / `SuccessText` | `#0E2E1A` / `#42BE65` | — | Synced / granted status pills |
| `--cds-support-warning` | `SupportWarning` | `#F1C21B` | — | Warning accents, scheduled badges |
| *(Yellow dark tint)* | `WarningSurface` / `WarningText` | `#332908` / `#F1C21B` | — | Scheduled date badges |
| `--cds-support-info` | `SupportInfo` | `#0043CE` | `secondary` | Informational accents |
| *(Blue dark tint)* | `InfoSurface` / `InfoText` | `#0D1F45` / `#78A9FF` | `secondaryContainer` / `onSecondaryContainer` | Informational badges and active chip fills |

> **Contrast Rule**: Use `Interactive` (`#0F62FE`) for solid filled buttons, FABs, borders, and progress bars. For **text or small icons** on `#161616` or `#262626` backgrounds, prefer `InteractiveOnDark` (`#4589FF`) so contrast meets WCAG AA.

---

## 3. Typography & Type Scale

- **Primary UI Font**: **iA Writer Quattro** (`ia_writer_quattro_regular.ttf`, `ia_writer_quattro_italic.ttf`, SIL OFL 1.1 in `docs/licenses/iAWriterQuattro-OFL.txt`).
- **Monospace Metadata Font**: `FontFamily.Monospace` with `fontFeatureSettings = "tnum"` (tabular numerals) via `CarbonMonoStyle` for counts, dates, times, slugs, durations, and status badges.
- **Tracked Uppercase Labels**: Section headers, modal eyebrows, and group titles use uppercase text with `letterSpacing = 0.6.sp`–`0.8.sp` and `FontWeight.SemiBold`.

| Role | Font Family | Size | Line Height | Weight | Letter Spacing |
|---|---|---|---|---|---|
| `headlineSmall` | iA Writer Quattro | `20.sp` | `28.sp` | SemiBold (600) | `-0.2.sp` |
| `titleLarge` | iA Writer Quattro | `18.sp` | `24.sp` | SemiBold (600) | `0.sp` |
| `titleMedium` | iA Writer Quattro | `16.sp` | `22.sp` | SemiBold (600) | `0.sp` |
| `titleSmall` | iA Writer Quattro | `14.sp` | `20.sp` | Medium (500) | `0.sp` |
| `bodyLarge` | iA Writer Quattro | `16.sp` | `24.sp` | Normal (400) | `0.sp` |
| `bodyMedium` | iA Writer Quattro | `14.sp` | `20.sp` | Normal (400) | `0.15.sp` |
| `bodySmall` | iA Writer Quattro | `12.sp` | `17.sp` | Normal (400) | `0.2.sp` |
| `labelLarge` | iA Writer Quattro | `14.sp` | `18.sp` | Medium (500) | `0.1.sp` |
| `labelMedium` | iA Writer Quattro | `12.sp` | `16.sp` | Medium (500) | `0.32.sp` |
| `labelSmall` | iA Writer Quattro | `11.sp` | `14.sp` | Medium (500) | `0.4.sp` |
| `CarbonMonoStyle` | Monospace (`tnum`) | `11.sp`–`12.sp` | `15.sp` | Medium (500) | `0.2.sp` |

---

## 4. Spacing Scale (Carbon 2x Grid)

All layout padding, gaps, and element dimensions derive from Carbon's spacing tokens (`CarbonTokens.Spacing01` .. `Spacing09`):

| Token | Value | Typical Usage |
|---|---|---|
| `Spacing01` | `2.dp` | Hairline gaps, drag handle height, badge vertical padding |
| `Spacing02` | `4.dp` | Tight inline gaps (icon-to-label, compact rows) |
| `Spacing03` | `8.dp` | Chip spacing, card list gaps, internal metadata rows |
| `Spacing04` | `12.dp` | Card internal padding, compact form spacing |
| `Spacing05` | `16.dp` | Screen horizontal padding, dialog/sheet padding, section gaps |
| `Spacing06` | `24.dp` | Modal header/footer horizontal padding, empty state spacing |
| `Spacing07` | `32.dp` | Empty state outer padding |
| `Spacing08` | `40.dp` | Compact button / chip touch heights |
| `Spacing09` | `48.dp` | Standard Carbon toolbar / control deck height |

---

## 5. Shape, Borders & Layering

- **Corner Radius**: `0.dp` (`RectangleShape`) globally via `CarbonShapes`.
- **Borders**: `1.dp` solid `BorderSubtle` (`#393939`) on all cards, chips, inputs, columns, and dialogs. Active/selected elements switch their border to `Interactive` (`#0F62FE`) or `BorderStrong` (`#8D8D8D`).
- **Accent Bars**:
  - Task cards: `3.dp` left accent strip (`SupportError` if overdue, `Interactive` if selected, or the project's parsed hex color).
  - Project cards: `3.dp` left accent strip using the project's color.
  - Kanban columns: `3.dp` top accent strip when `column.colorHex` is present.
  - Quarantine & bulk selection banners: `4.dp` left accent strip (`SupportError` / `Interactive`).
- **Elevation**: `0.dp` everywhere (`CardDefaults.cardElevation(0.dp)`, `FloatingActionButtonDefaults.elevation(0.dp)`, `NavigationBar(tonalElevation = 0.dp)`).

---

## 6. Motion

Carbon favors **productive motion**—snappy, purposeful transitions with zero bounce:
- **Fast (`70ms`)**: `cubic-bezier(0, 0, 0.38, 0.9)` for micro-interactions (toggles, chip selection, state tints).
- **Moderate (`150ms`)**: `cubic-bezier(0.2, 0, 0.38, 0.9)` for drawer/sheet transitions and collapsible sections.

---

## 7. Component Specifications

- **UI Shell (`TopAppBar` & `CarbonBottomNavBar`)**: `Layer01` (`#262626`) surface separated from `#161616` content by a `1.dp` `BorderSubtle` divider. `CarbonBottomNavBar` replaces Material 3's pill-shaped `NavigationBarItem` with `0.dp` rectangular tabs (`Layer02` `#393939` active fill, `2.dp` top `Interactive` `#0F62FE` accent bar, `1.dp` vertical dividers).
- **Floating Action Button**: `RectangleShape`, `Interactive` (`#0F62FE`) fill, `TextOnColor` (`#FFFFFF`) icon, `0.dp` elevation.
- **Buttons**:
  - Primary: `Interactive` (`#0F62FE`) fill, `TextOnColor` (`#FFFFFF`), `RectangleShape`.
  - Danger: `SupportError` (`#DA1E28`) fill, `TextOnColor` (`#FFFFFF`), `RectangleShape`.
  - Outlined / Secondary: Transparent or `Layer01` fill, `1.dp` `BorderStrong` (`#8D8D8D`) or `BorderSubtle` (`#393939`) border, `TextPrimary`, `RectangleShape`.
- **Inputs (`OutlinedTextField`)**: `Field` (`#262626`) container, `BorderSubtle` (`#393939`) unfocused border, `Interactive` (`#0F62FE`) focused border, `SupportError` (`#DA1E28`) error border, `RectangleShape`.
- **Filter Chips & Metadata Badges**: `RectangleShape`, `Layer01` unselected (`1.dp` `BorderSubtle`), `InfoSurface` (`#0D1F45`) or `LayerActive` (`#4C4C4C`) selected (`1.dp` `Interactive` border). Project color swatches are crisp `8.dp`–`10.dp` squares (`RectangleShape`), not circles.
- **Filter & Quick Property Pills (`CarbonTogglePill`, `CarbonQuickPropertyPill`, `CarbonDropdownPill`, `CarbonProjectDropdownPill`)**: Uniform `36.dp`-tall inline selector triggers (`RectangleShape`, `0.dp` corners, zero invisible vertical touch-target offset) that open a `CarbonBottomPickerSheet` sliding up from the bottom of the screen (or directly above the soft keyboard) instead of mid-screen popup menus. In Quick Add and Task Editor, `CarbonQuickPropertyPill` renders `+ <Default>` (e.g., `+ To Do`, `+ Priority`, `+ Project`, `+ Due`, `+ Add property`) when at default and renders only the chosen value when modified.
- **Expand-on-Click Boxed Sections (`CarbonBoxSection`)**: `Background` (`#161616`) inset boxes inside `Layer01` (`#262626`) sheets or screens with `1.dp` `BorderSubtle` borders, uppercase eyebrow header, summary count/state badge, and click-to-expand disclosure chevron so secondary groups stay compact until needed.
- **Omnibar / Quick Capture Composer**: Unified `Quick Add | Search & Recent` `CarbonQuietTabBar`, bordered composer box with expand-on-click `+ Add description` and live parsed NLP badges, usage-sorted live token suggestions band, compact `+ To Do` / `+ Add property` dropdown pills, and expandable Recent / Matching Tasks box.
- **Kanban Columns & Cards**: Columns sit on `Layer01` (`#262626`, `1.dp` `BorderSubtle`). Task cards inside columns step up to `Layer02` (`#393939`, `1.dp` `Layer03` `#525252` border) so card boundaries remain crisp without shadows.
- **Bottom Sheets & Dialogs**: `Layer01` (`#262626`), `RectangleShape`, `CarbonModalDragHandle()` (`32.dp x 2.dp` bar in `BorderStrong`).
- **Home Screen Widget & Launcher Icon**:
  - Widget background: `#FF161616` with `1dp` `#FF393939` stroke and `0dp` corner radius.
  - Widget typography: `#FFF4F4F4` primary, `#FFC6C6C6` secondary, `#FF0F62FE` add action, `1dp` `#FF393939` list dividers.
  - Launcher icon: `#161616` background with `#0F62FE` foreground checkmark.

---

## 8. Do's & Don'ts

- **Do** use `CarbonTokens` and helpers in `CarbonComponents.kt` for all new UI elements.
- **Do** use `CarbonMonoStyle` for numeric counts, dates, times, and technical metadata.
- **Do** separate adjacent dark surfaces with `1.dp` `BorderSubtle` (`#393939`) borders or `CarbonDivider()`.
- **Don't** use `RoundedCornerShape` or `CircleShape` for UI containers, chips, badges, or swatches.
- **Don't** re-enable `dynamicDarkColorScheme` / `dynamicLightColorScheme`.
- **Don't** add elevation shadows (`> 0.dp`) or purple/pastel Material default colors.
