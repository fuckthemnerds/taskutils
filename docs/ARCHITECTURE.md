# Architecture

TaskForge is a local-first task manager that treats an Obsidian vault as the
source of truth. Multiple front ends read and write the same markdown files;
nothing depends on a server or database.

## System overview

```text
                    ┌─────────────────────────────┐
                    │        Obsidian vault        │
                    │  markdown, YAML frontmatter, │
                    │  taskutil/Settings/*.json    │
                    └──────────────┬──────────────┘
                                   │
                 ┌─────────────────┼──────────────────┐
                 │                 │                  │
        ┌────────▼───────┐ ┌───────▼────────┐ ┌───────▼────────────┐
        │  :core library  │ │ Obsidian plugin │ │  Android app       │
        │  Kotlin/JVM     │ │  TaskUtil (JS)  │ │  Tasker (Compose)  │
        └───┬────────┬────┘ └─────────────────┘ └────────────────────┘
            │        │
   ┌────────▼───┐ ┌──▼──────────────┐
   │  tasks CLI │ │  MCP server      │
   │            │ │  (stdio JSON-RPC)│
   └────────────┘ └──────────────────┘
```

- **`:core`** owns the vault model, configuration, parsers, query engine,
  services, and the storage abstraction. Every other Kotlin front end is a thin
  shell over it.
- **`:cli`** provides the `tasks` command and the stdio MCP server.
- **`:androidApp`** is the native companion app, using SAF storage instead of
  java.nio.
- **`obsidian-plugin/`** is an independent JavaScript plugin that edits the
  same vault files directly. It shares the file formats but not the code.

## Naming

The project uses several names, which can be confusing:

| Name | Where it appears |
|---|---|
| **TaskForge** | Kotlin package `dev.taskforge`, docs, vault settings legacy path |
| **TaskUtil** | Obsidian plugin, MCP server identity `taskutil-obsidian`, `taskutil/Settings/` |
| **Tasker** | Android app display name and UI style guide |
| **tasks** | Gradle root project and CLI binary name |

They all refer to the same product family. Vault directories are `taskutil/`
for current settings and `BeautyTasks/` for the legacy format.

## Data flow

1. **Scan** – `VaultTaskService` lists markdown files through a
   `VaultStorageAdapter`, skipping settings folders, hidden directories, sync
   conflicts, and configured exclusions.
2. **Parse** – each changed file is parsed as a project, a YAML task note,
   or inline checkbox tasks. Results are cached by path, mtime, size, and
   dialect preset.
3. **Resolve** – tasks are indexed by id, stable id, and title; parent and
   dependency links are resolved; meeting links are attached.
4. **Query / mutate** – the query engine filters and sorts; mutations go
   through codecs that make surgical, line-preserving edits.
5. **Write** – changes are written atomically (desktop) or through SAF
   (Android), then the snapshot is refreshed.

## Design principles

- **The vault is the database.** Files stay readable and editable in Obsidian.
  No sidecar index is required.
- **Dialect, not hardcoded format.** `VaultDialect` normalizes settings into a
  syntax contract. TaskForge and legacy layouts are both supported.
- **Preserve user content.** Frontmatter editing keeps unknown keys, comments,
  and ordering; inline edits replace only the targeted line.
- **Optimistic concurrency.** Task updates accept `ifHash`; note edits use
  content digests and block ids. Conflicts are explicit errors, never silent
  overwrites.
- **Quarantine, don't crash.** Broken configuration degrades to defaults for
  reads and blocks writes with a clear error.
- **One core, many shells.** CLI, MCP, and Android all call the same services.

## Modules

| Module | Doc | Responsibility |
|---|---|---|
| `:core` | [CORE.md](CORE.md) | Models, config, parsers, query, services, storage |
| `:cli` | [CLI.md](CLI.md), [MCP_SERVER.md](MCP_SERVER.md) | `tasks` command, MCP server |
| `:androidApp` | [ANDROID_APP.md](ANDROID_APP.md) | Android companion app |
| `obsidian-plugin` | [OBSIDIAN_PLUGIN.md](OBSIDIAN_PLUGIN.md) | Independent Obsidian plugin |

Supporting documents: [VAULT_FORMAT.md](VAULT_FORMAT.md),
[QUERY_DSL.md](QUERY_DSL.md), [DEVELOPMENT.md](DEVELOPMENT.md),
[STYLE_GUIDE.md](STYLE_GUIDE.md).

## Storage abstraction

`VaultStorageAdapter` is the seam between the core and its environments:

- `NioVaultStorageAdapter` – desktop/Linux, `java.nio.file`, atomic writes,
  path-escape protection.
- `SafVaultStorageAdapter` – Android Storage Access Framework, user-picked
  vault directory.

Both expose the same suspend API:
`listMarkdownFiles`, `listFiles`, `readText`, `writeText`, `delete`, `move`.

## Error model

`TaskForgeException` carries an `ErrorCode` with a wire code and CLI exit code.
The CLI, MCP server, and Android app each translate it into their own surface:
stderr/JSON envelopes, `isError` tool results, or UI messages.

## Documentation set

| File | Audience |
|---|---|
| [CLI.md](CLI.md) | CLI users |
| [MCP_SERVER.md](MCP_SERVER.md) | Agent and MCP client users |
| [QUERY_DSL.md](QUERY_DSL.md) | Anyone writing queries |
| [VAULT_FORMAT.md](VAULT_FORMAT.md) | Anyone reading or editing vault files |
| [CORE.md](CORE.md) | Kotlin contributors |
| [ANDROID_APP.md](ANDROID_APP.md) | Android contributors |
| [OBSIDIAN_PLUGIN.md](OBSIDIAN_PLUGIN.md) | Plugin users and contributors |
| [DEVELOPMENT.md](DEVELOPMENT.md) | Builders and testers |
| [STYLE_GUIDE.md](STYLE_GUIDE.md) | Android UI contributors |
