# TaskForge for Obsidian (v3 Architecture)

Local-first TaskForge clone for Obsidian vaults (`/home/sisyphus/Storage-Syncthing/obsidian/MyVault` and TaskNotes/TaskForge v3 vaults), featuring:

- **`:core`**: Kotlin library for `TaskForge/Settings/` (`settings.json`, `spaces/*.json`, `dialect.json`, `spaces.json`, `agents.md`, quarantine safety), 10-status & 6-priority task models, dialect-aware **TaskNotes task-file** (`Tasks/*.md`, with legacy `BeautyTasks` read support) and **Dataview inline Markdown** (`[key:: value]` default, with Obsidian Tasks emoji read support) codecs, full **TaskForge Query DSL** (45+ tokens, boolean `AND`/`OR`/`NOT`, typed `prop:`/`note-prop:`), and block-level note/meeting services.
- **`:cli`**: Linux CLI (`./tasks`) and stdio JSON-RPC 2.0 **MCP server** exposing 48+ tools (`query_tasks`, `add_task`, `update_task`, `complete_task`, `bulk_*`, `read_note`, `patch_note_block`, `list_meeting_notes`, `list_spaces`, `set_space`, `doctor`, etc.).
- **`:androidApp`**: Native Android companion app (Kotlin + Jetpack Compose + SAF + AlarmManager + WorkManager + Device Calendar) with Space chips, Quick Filter chips, Query DSL search, Kanban board, Calendar Planner, and TaskForge Settings support.

## Building & Testing (NixOS)

All Gradle builds and tests run inside the pinned Nix environment:

```bash
/home/sisyphus/projects/tasks/scripts/nix-gradle.sh \
  :core:test :cli:test :androidApp:testDebugUnitTest :cli:installDist :androidApp:assembleDebug
```

Artifacts:
- Android Debug APK: `androidApp/build/outputs/apk/debug/androidApp-debug.apk`
- CLI / MCP Launcher: `./tasks` (`cli/build/install/tasks/bin/tasks`)

## CLI & Query DSL Examples

```bash
./tasks doctor --json
./tasks spaces --counts
./tasks query 'status:open due:<next7d priority:>=high' --json
./tasks add "Review lecture slides !high @tomorrow #uni [[Uniwersytet]]" --assign-id --set-prop effort=2
./tasks edit <id> --status in_progress --log "Started review"
./tasks done <id>
./tasks mcp
```
