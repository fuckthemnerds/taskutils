# Changelog

All notable changes to TaskUtil are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com), and versions follow
[Semantic Versioning](https://semver.org). The single release version lives
in `androidApp/build.gradle.kts` (`versionName`/`versionCode`), the editor
plugin `manifest.json`, and `nix/release.json`; bump it with
`node scripts/bump-version.mjs <semver> <versionCode>`.

## [Unreleased]

### Changed

- **One name everywhere: TaskUtil.** The package is now
  `dev.taskutil`, the vault environment variable is `TASKUTIL_VAULT`,
  deep links use `taskutil://`, vault folders are `taskutil/` (current)
  and `Legacy/` (legacy preset), the editor plugin lives in
  `plugin/` with id `taskutil`, and the Android preferences store is
  `taskutil_prefs`. Documentation no longer names other projects outside
  the README References section.

### Compatibility

- Pre-rename names are still accepted silently in code (not documented):
  the `TASKFORGE_VAULT` environment variable, `taskforge`/`beautytasks`
  preset names, legacy inline-format values, `source:tasknotes` queries,
  the `BeautyTasks/` folder, pre-rename `settings.json` keys, and the
  previous `TaskForge/Settings/settings.json` path.
- Android preferences move to the new `taskutil_prefs` store, so
  existing installs start from defaults.

## [1.0.0] - 2026-12-13

First public release. TaskUtil is local-first task management for Obsidian
vaults: a shared Kotlin core (`:core`), a `tasks` CLI with a stdio MCP
server (53 tools), a native Android companion app, and a standalone Obsidian
plugin. The vault (plain markdown and JSON) is the source of truth.

### Added

- **Android app**: Jetpack Compose UI on the IBM Carbon (Gray 100) design
  system — custom components, iA Writer Quattro + Blex Mono Nerd fonts,
  always-dark theme. Includes omnibar quick capture with live, usage-ordered
  token suggestions, task lists/Kanban/projects/calendar, an in-place task
  status picker with optimistic updates, in-app back-navigation history,
  home-screen widget, Google Calendar sync, and notifications with a
  permission prompt and test reminders.
- **Natural reminder tokens in quick capture**: `^today`, `^tomorrow`,
  `^next-week`, `^+3d`, `^18:30`, and ISO forms resolve against the task's
  due/scheduled dates.
- **CLI + MCP server**: vault doctor, spaces, query DSL, add/edit/complete/
  archive/remove/convert flows, and the full MCP tool catalog over stdio.
- **Obsidian plugin** (`obsidian-plugin/`): standalone plugin with list,
  Kanban, and calendar views; no build step.
- **Nix packaging**: `nix build .#tasks` / `nix run .#` builds the CLI from
  source into a fully offline package (fixed-output vendored Gradle deps),
  no Android SDK required. Releases ship a prebuilt tarball that the
  default package fetches from the GitHub Release (`tasks-bin`) once its
  hash is recorded in `nix/release.json`.
- **Local release tooling**: `scripts/bump-version.mjs` and
  `scripts/build-release.mjs` produce the Linux tarball, a signed Android
  APK (keystore via env vars), and `SHA256SUMS.txt` under `release-out/`.

### Changed

- **Breaking**: default vault layout renamed from `TaskForge/Tasks` to
  `taskutil` (`taskutil/Settings/`, `taskutil/Projects/`,
  `taskutil/TaskUtil.md`). Legacy `TaskForge/Settings/settings.json`
  settings are still read as a fallback.
- **Breaking**: CLI and MCP server identity renamed from TaskForge to
  TaskUtil (server name `taskutil-obsidian`).
- Vault work on Android runs off the main thread behind a persistent,
  signature-checked snapshot cache; meeting-note links are cached during
  vault scans instead of re-read per file.

### Fixed

- Task reminders are reliable: exact alarms where permitted, asynchronous
  delivery handling in the receiver, cancellation when a task is
  completed/archived/deleted, correct trigger resolution across
  reminder/due/scheduled dates, and a settings screen that reflects the
  actual permission state.
