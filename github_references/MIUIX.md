# Miuix Reference & Upstream Changelog (`compose-miuix-ui/miuix`)

> **Purpose:** This document tracks the vendored [`github_references/miuix/`](miuix/) reference tree and summarizes upstream changes, new components, and potential breaking API changes from [`compose-miuix-ui/miuix`](https://github.com/compose-miuix-ui/miuix).

---

## 1. Current Synced Upstream Snapshot

| Property | Upstream `main` Reference | App Active Dependency (`app/build.gradle.kts`) |
| :--- | :--- | :--- |
| **Upstream Commit** | [`5ff41ba`](https://github.com/compose-miuix-ui/miuix/commit/5ff41ba90d963e48c3db1f3b28eb8dbebc9391f9) (2026-11-20) | — |
| **Latest Upstream Tag** | `v0.9.5-beta01` | **`0.9.4`** (Stable Maven Central) |
| **Library Version (`BuildConfig`)** | `0.9.5` | `0.9.4` |
| **Kotlin Version** | `2.4.21` | `2.4.20` |
| **Compose Multiplatform** | `1.12.2` | `1.12.0` (transitive) |
| **Android Gradle Plugin (AGP)** | `9.5.1` | `8.7.2` (Stable baseline) |
| **AndroidX Activity Compose** | `1.13.0` | `1.13.0` (required for `NavigationEventDispatcherOwner`) |
| **AndroidX NavigationEvent** | `1.2.0` | `1.1.2` |
| **Compile / Target / Min SDK** | `37` / `37` / `24` | `36` / `36` / `24` |

---

## 2. Quick Reference Map in `github_references/miuix/`

- **Core UI Components (`miuix-ui`):** [`miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/`](miuix/miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/)
  - `basic/`: `Scaffold`, `TopAppBar`, `SmallTopAppBar`, `NavigationBar`, `FloatingNavigationBar`, `NavigationRail`, `Card`, `Button`, `TextButton`, `IconButton`, `Icon`, `Text`, `TextField`, `SearchBar`, `TabRow`, `TabRowWithContour`, `Switch`, `Checkbox`, `RadioButton`, `Slider`, `VerticalSlider`, `NumberPicker`, `LinearProgressIndicator`, `CircularProgressIndicator`, `InfiniteProgressIndicator`, `PullToRefresh`, `Badge`, `BadgedBox`, `FloatingActionButton`, `FloatingToolbar`, `BreadcrumbBar`, `ColorPicker`, `ColorPalette`, `Tooltip`, `ScrollBar`, `SmallTitle`, `BasicComponent`, `HorizontalDivider`, `VerticalDivider`, `SnackbarHost`, `Surface`, `ListPopup`, `Dropdown`.
  - `overlay/`: `OverlayDialog`, `OverlayBottomSheet`, `OverlayListPopup`, `OverlayCascadingListPopup`.
  - `window/`: `WindowDialog`, `WindowBottomSheet`, `WindowListPopup`.
  - `theme/`: `MiuixTheme`, `ThemeController`, `ColorSchemeMode`, `Colors`, `TextStyles`.
  - `utils/`: `overScrollVertical`, `scrollEndHaptic`, `PressFeedbackType`, `MiuixPopupUtils`.
- **Blur & Glass Effects (`miuix-blur`):** [`miuix-blur/src/commonMain/kotlin/top/yukonga/miuix/kmp/blur/`](miuix/miuix-blur/src/commonMain/kotlin/top/yukonga/miuix/kmp/blur/)
  - `textureBlur`: Live refractive backdrop blur for frosted glass headers, footers, and floating pills (`RuntimeShader` on API 33+ with translucent fallback).
- **Preferences & Menus (`miuix-preference`):** [`miuix-preference/src/commonMain/kotlin/top/yukonga/miuix/kmp/`](miuix/miuix-preference/src/commonMain/kotlin/top/yukonga/miuix/kmp/)
  - `preference/`: `SwitchPreference`, `CheckboxPreference`, `RadioButtonPreference`, `SliderPreference`, `ArrowPreference`, `OverlayDropdownPreference`, `OverlaySpinnerPreference`, `WindowDropdownPreference`, `WindowSpinnerPreference`.
  - `menu/`: `OverlayDropdownMenu`, `OverlayIconDropdownMenu`, `WindowDropdownMenu`.
- **Squircle Shapes (`miuix-squircle`):** [`miuix-squircle/src/commonMain/kotlin/top/yukonga/miuix/kmp/squircle/`](miuix/miuix-squircle/src/commonMain/kotlin/top/yukonga/miuix/kmp/squircle/)
- **All Icons Index:** [`miuix/ICONS_INDEX.md`](miuix/ICONS_INDEX.md)
- **Official Example Usage:** [`miuix/example/shared/src/commonMain/kotlin/`](miuix/example/shared/src/commonMain/kotlin/)
- **Miuix Agent Rules & Conventions:** [`miuix/AGENTS.md`](miuix/AGENTS.md)

---

## 3. Upstream Sync & Changelog History

<!-- CHANGELOG_HISTORY_START -->
### 2026-11-20 — Initial Baseline Sync (`5ff41ba`, Tag `v0.9.5-beta01`)

- Vendored trimmed `compose-miuix-ui/miuix` source tree into `github_references/miuix/`.
- App configured with stable Maven Central release **`0.9.4`** (`miuix-ui`, `miuix-preference`, `miuix-icons`, `miuix-squircle`).
- Generated `github_references/miuix/ICONS_INDEX.md` indexing all basic, extended, and glass icons.
