# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/).

## [Unreleased]

---

## [1.3.0] - 2026-12-15

### Added
- A generous soft-gradient breathing orb on the dashboard, overlay, and usage-limit screens, with calm deep-teal atmospheres and clear focal points.
- Separate limit-reached language and breathing treatment so a restorative pause is not presented as another countdown.
- Scrollable, safe-area-aware intervention layouts for landscape and large text; animations respect the system animator setting.
- Instrumented size and action-reachability assertions for the dashboard breathing orb and intervention screens; captures device screenshots for review.

### Changed
- Reworked onboarding, dashboard, app list, app details, statistics, settings, navigation, charts, and shared components around a consistent compact surface system while preserving the teal palette and four main tabs.
- Dashboard and statistics now distinguish missing usage records from a recorded zero, including weekly and monthly totals.
- Updated notification permission access, onboarding skip behavior, accessibility actions, and empty states.
- Raised targetSdk and compileSdk to Android 16 (API 36); enabled release minification and resource shrinking.

### Fixed
- Kept the v1.2.0 APK signing certificate, verified against the v1.3.0 release APK, so existing v1.2.0 installs can upgrade without reinstalling or clearing local data.
- Persisted cooldown and once-per-day notification gates in Room v8, preventing duplicate interventions after service process recreation.
- Corrected cross-midnight usage windows and serialized usage snapshots to keep newer data from being overwritten by stale syncs.
- Prevented delayed onboarding suggestions from restoring apps after skip or manual selection.
- Kept generated reports, signing keys, and APK build outputs out of Git; the signed APK is distributed as a release asset.

### Verification
- 77 JVM unit tests, lint (0 errors, 71 warnings), and debug/release builds pass; the signed Release APK verifies.
- All eight instrumentation tests compile. The final device test run could not execute because no Android device was connected; the earlier seven-test API 36 run passed before the latest visual fixes.

---

## [1.2.0] - 2026-06-11

> **⚠️ 升级须知 / BREAKING**：本版本更换了签名密钥（旧密钥凭据曾意外进入版本历史，
> 出于安全考虑已轮换）。从 v1.1.x 升级需**先卸载旧版再安装**，本地数据会随卸载清除。

### Security
- Release signing credentials moved out of source control: passwords now read from gitignored `local.properties`, signing key rotated (existing sideloaded installs need a one-time uninstall/reinstall to accept the new signature)
- Removed `QUERY_ALL_PACKAGES` permission, replaced with a scoped `<queries>` launcher-intent filter
- Removed unused `RECEIVE_BOOT_COMPLETED` permission
- Debug logs (which recorded every app the user opens) are now stripped from release builds via `AppLog` wrapper
- Intervention notifications no longer reveal the target app name on the lock screen

### Fixed
- **Time tracking rebuilt on a single source of truth (UsageStats)** — removed the dual-write
  realtime accumulator whose shared (non-per-package) buffer caused cross-app time contamination,
  double counting between syncs, and strict-mode force-closes based on inflated data; the
  three duplicated UsageStats parsers were unified into one tested pure function which also
  fixes duplicate-RESUMED time loss and midnight-crossing undercount
- MIUI background-popup detection failure (reflection broken by ROM updates) no longer
  **silently disables protection** — detection is now tri-state and UNKNOWN never auto-disables
- Intervention records are no longer lost when the popup closes (writes moved off the
  cancelled viewModelScope); strict-mode warnings now record interventions at all
- "Today" statistics now roll over at midnight instead of staying anchored to the day the
  ViewModel was created
- Video-app check timer stops on screen-off — popups no longer light up the screen in your
  pocket; popups no longer dismiss the keyguard
- Reused popup instances refresh their content via onNewIntent — no more "continue using
  [wrong app]" button from a stale background instance
- Strict mode no longer spams: 10s popup re-fire gate, notifications once per day, and the
  notification no longer falsely claims the app "was closed"
- Cooldown check-and-set is atomic — concurrent checks can no longer double-fire popups
- Usage-warning notification IDs can no longer collide with the foreground-service
  notification (negative hashCode bug)
- 90-day data cleanup is actually invoked now (was dead code; database grew unboundedly)
- Performance indices are declared on the entity so fresh installs get them too
  (previously only upgrade migrations created them); DB schema export enabled
- ViewModels hold applicationContext instead of the Activity (leak on every language switch)
- Notifications, permission lists, weekday labels and date formats follow the in-app
  language (were hardcoded Chinese); notification content hidden on lock screen
- Main screen language load blocks at most 200ms instead of 1000ms on cold start

### Added
- Unit test suite grown from 36 to **76 tests**, with core logic (usage parsing, warning
  thresholds, cooldown gate, day rollover, permission decisions) extracted into pure,
  injectable units tested against the real production code
- Instrumented tests for fresh-install DB indices and popup onNewIntent refresh
- Room schema history export (`app/schemas/`)

---

## [1.1.1] - 2026-01-23

### Added
- Custom reminder text setting - users can add personal motivational messages
- Per-app cooldown settings - individual apps can have custom cooldown periods
- **About page** - new settings page with version info, developer contact, links, and legal information

### Changed
- Removed OverlayService, unified overlay launch to use OverlayActivity directly
- Optimized overlay rendering to eliminate splash screen flash

### Fixed
- Improved stability and code quality (database downgrade protection, memory management)
- **Bug fix #1**: Service toggle now properly stops all overlay popups when disabled
- **Bug fix #3**: Cooldown maps are now cleared when service is disabled (clean state on re-enable)
- **Bug fix #4**: Realtime tracking buffer is flushed before sync to prevent data loss
- **Bug fix #5**: Fixed Handler memory leak in AppMonitorService
- **Bug fix #6**: Fixed infinite loop coroutine leak (proper isActive check)
- **Bug fix #7**: Added try-catch for app launch to prevent crashes
- **Bug fix #8**: Removed runBlocking ANR risk in UsageWarningActivity (use cached language)

### Known Issues
- The `slowdown-v1.1.1.apk` distributed under this version name was built with `versionName "1.1.0"` / `versionCode 2` — the About page in that build displays 1.1.0

---

## [1.0.0] - 2026-01-18

### Added
- **Core Features**
  - Deep breath intervention popup with countdown timer
  - Flexible restriction modes: soft reminder vs strict blocking
  - Daily usage time limits with 80%/100% warning thresholds
  - Redirect to alternative apps (e.g., reading apps)
  - Short video mode for TikTok/Douyin type apps (30-second active check)

- **Usage Tracking**
  - Real-time usage time tracking via UsageStatsManager
  - Dynamic sync intervals (5min default, 1min when approaching limits)
  - Daily/weekly/monthly statistics dashboard

- **User Experience**
  - Breathing animation circle UI
  - Material 3 design with bilingual support (English/Chinese)
  - Onboarding flow for permission setup
  - Success rate tracking

- **Compatibility**
  - MIUI foreground service to prevent AccessibilityService freeze
  - Samsung One UI compatibility
  - Full-screen video detection (rootInActiveWindow null handling)

### Technical Details
- Database version: 4 (with migrations from v1)
- Minimum SDK: Android 6.0 (API 23)
- Target SDK: Android 14 (API 34)

---

## Development History

### 2026-01-23
- `fix: comprehensive bug fixes for service toggle, memory leaks, and ANR risks`
- `feat: add About page with developer info and legal links`

### 2026-01-20
- `fix: improve stability and code quality`
- `refactor: remove OverlayService and unify overlay launch strategy`
- `perf: optimize overlay rendering and eliminate splash screen flash`
- `feat: add custom reminder text setting`
- `feat: add per-app cooldown setting`

### 2026-01-19
- `docs: add monitoring optimization design document`

### 2026-01-18
- `docs: add screenshots to README`
- `build: add release signing config`
- `chore: update launcher icons and minor UI tweaks`
- `chore: add MIT LICENSE`
- `feat: One UI compatibility + success rate + onboarding optimization`

### 2026-01-17
- `ui: Remove stats card from AppListScreen`
- `docs: Comprehensive README update`
- `Phase 3: UI/UX Pro Max Refinement - i18n, Dashboard Breathing Circle, AppList Hierarchy`
- `fix: rootInActiveWindow null handling + short video mode database migration`
- `feat: add UsageStats permission handling`
- `feat: add Statistics screen with bottom navigation`
- `feat: add usage warning dialogs for time limit alerts`
- `feat: add usage time tracking with realtime monitoring`
- `fix: replace SimpleDateFormat with LocalDate for thread safety`

---

## Feature Roadmap

### Planned
- [ ] Time period restrictions (e.g., 22:00-06:00 only)
- [ ] Weekly total usage limits
- [ ] Text matching challenge mode
- [ ] Image viewing task mode
- [ ] Achievement system
- [ ] Data export/backup
- [ ] Cloud sync (optional)
- [ ] Machine learning for optimal intervention timing

### Under Consideration
- [ ] UsageStatsManager fallback when rootInActiveWindow is null
- [ ] Battery-aware mode (reduce checks when low battery)
- [ ] Geofencing support (location-based restrictions)
