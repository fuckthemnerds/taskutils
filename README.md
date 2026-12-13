# TaskForge

Local-first task management for Obsidian vaults: a shared Kotlin core, a
CLI + MCP server, a native Android companion app, and an Obsidian plugin. The
vault (plain markdown and JSON) is the source of truth; no server or database is
involved.

## Components

| Component | Description |
|---|---|
| [`core/`](core) | Kotlin library: vault config, task models, YAML and inline codecs, query DSL, services, storage abstraction |
| [`cli/`](cli) | `tasks` CLI and stdio JSON-RPC MCP server with 53 tools |
| [`androidApp/`](androidApp) | Android app ("Tasker"): Jetpack Compose, SAF vault access, reminders, widgets, calendar sync |
| [`obsidian-plugin/`](obsidian-plugin) | Standalone Obsidian plugin ("TaskUtil") with list, Kanban, and calendar views |

Supported vault dialects: TaskForge/TaskUtil (`taskutil/Settings/`) and the legacy
preset (`BeautyTasks/`). Task files can be YAML frontmatter notes or
inline markdown checkboxes (bracket fields `[key:: value]` or emoji).

## Documentation

| Document | Contents |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System overview, modules, design principles |
| [docs/CLI.md](docs/CLI.md) | Every `tasks` command, flag, output format, exit code |
| [docs/MCP_SERVER.md](docs/MCP_SERVER.md) | MCP transport, methods, resources, all 53 tools |
| [docs/QUERY_DSL.md](docs/QUERY_DSL.md) | Query grammar, 47 tokens, date/list/property expressions |
| [docs/VAULT_FORMAT.md](docs/VAULT_FORMAT.md) | settings.json, spaces, task file formats, quick capture grammar |
| [docs/CORE.md](docs/CORE.md) | Core library APIs and internals |
| [docs/ANDROID_APP.md](docs/ANDROID_APP.md) | Android app architecture and features |
| [docs/OBSIDIAN_PLUGIN.md](docs/OBSIDIAN_PLUGIN.md) | Plugin install, views, settings, file format |
| [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) | Build, test, toolchain, artifacts |
| [docs/STYLE_GUIDE.md](docs/STYLE_GUIDE.md) | Android UI design system (Gray 100) |
| [CHANGELOG.md](CHANGELOG.md) | Release history |

## Quick start

Builds and tests run inside the pinned Nix environment:

```bash
scripts/nix-gradle.sh :core:test :cli:test :androidApp:testDebugUnitTest
scripts/nix-gradle.sh :cli:installDist :androidApp:assembleDebug
```

To run or install the CLI/MCP server declaratively via Nix (built from source,
no Android SDK needed):

```bash
nix run .# -- --help
nix profile install .#
```

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md#nix-package-declarative-cli-install).

Artifacts:

- Android debug APK: `androidApp/build/outputs/apk/debug/androidApp-debug.apk`
- CLI/MCP launcher: `./tasks` (`cli/build/install/tasks/bin/tasks`)
- Nix package: `./result/bin/tasks` (after `nix build .#tasks`)

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for prerequisites and details.

## CLI examples

The vault is resolved from `--vault`, then `TASKFORGE_VAULT`, then the default
vault path, then the working directory.

```bash
./tasks doctor --json
./tasks spaces --counts
./tasks query 'status:open due:<next7d priority:>=high' --json
./tasks add "Review lecture slides !high @tomorrow #uni [[Uniwersytet]]" --assign-id --set-prop effort=2
./tasks edit <id> --status in_progress --log "Started review"
./tasks done <id>
./tasks mcp
```

Full reference: [docs/CLI.md](docs/CLI.md). Query syntax:
[docs/QUERY_DSL.md](docs/QUERY_DSL.md).

## References / Inspired by

- **Obsidian** – the markdown vault platform this project integrates with.
- **TaskNotes** – YAML frontmatter task-note conventions.
- **Obsidian Tasks** – emoji-based inline task syntax.
- **Dataview** – bracket-field inline metadata (`[key:: value]`).
- **BeautyTasks** – the legacy vault layout and dialect.
- **IBM Carbon Design System** – the Android app's visual design language.
- **Syncthing** – file synchronization used to share the vault between devices.
- **Google Calendar** – the device calendar integration on Android.

## License

GPL-2.0-or-later (see [LICENSE](LICENSE)). The bundled iA Writer Quattro
font is under the SIL Open Font License (see
[docs/licenses/iAWriterQuattro-OFL.txt](docs/licenses/iAWriterQuattro-OFL.txt)).
- **rsvp-reader** – the Carbon-aesthetic reference behind the Android style guide.
