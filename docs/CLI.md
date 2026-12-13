# `tasks` CLI Reference

The `tasks` CLI is the command-line front end of the `:cli` module. It reads and
writes a TaskForge/TaskUtil vault directly (through `:core`) and can also start
the MCP server used by agents and editors.

- Launcher: `./tasks` at the repository root (see [DEVELOPMENT.md](DEVELOPMENT.md#cli-launcher))
- Nix package: `nix run .#` / `nix profile install .#` (see [DEVELOPMENT.md](DEVELOPMENT.md#nix-package-declarative-cli-install))
- Installed binary: `cli/build/install/tasks/bin/tasks`
- Main class: `dev.taskforge.cli.MainKt`
- MCP mode: `tasks mcp` (see [MCP_SERVER.md](MCP_SERVER.md))

## Invocation

```text
tasks [--vault <path> | -v <path>] [--json] <command> [command args...]
```

Global options are recognized anywhere in the argument list. They are stripped
before the command is dispatched. If no command remains, `tasks help` runs.

| Global option | Meaning |
|---|---|
| `--vault <path>`, `-v <path>` | Vault root to operate on |
| `--json` | Emit machine-readable JSON instead of human text |

### Vault resolution order

1. `--vault` / `-v` argument
2. `TASKFORGE_VAULT` environment variable
3. `/home/sisyphus/Storage-Syncthing/obsidian/MyVault`, if it exists
4. Current working directory

### Flag parsing rules

- Only long flags (`--name`) are recognized, plus global `-v`.
- `--flag value` consumes the next token as the value.
- A bare `--flag` (end of arguments or followed by another `--...`) gets the
  string value `"true"`.
- Repeated flags accumulate; single-value lookups keep the last occurrence.
- Tokens that do not start with `--` are positionals.

## Commands

| Command (aliases) | Syntax | Behavior |
|---|---|---|
| `help` (`--help`, `-h`) | `tasks help` | Print usage. Default when no command is given. |
| `mcp` | `tasks mcp` | Start the stdio JSON-RPC MCP server. |
| `doctor` | `tasks doctor [--json]` | Vault health report. Exits `78` when settings are quarantined. |
| `dialect` | `tasks dialect [--json]` | Print the resolved dialect preset and syntax contract. |
| `spaces` | `tasks spaces [--counts]` | List saved spaces; `--counts` adds task counts. |
| `settings` | `tasks settings [init [--preset <p>] \| doctor]` | `init` writes `taskutil/Settings/`; no subcommand runs `doctor`. Preset: `auto`, `taskforge`, `beautytasks`. |
| `query` | `tasks query ['<expr>'] [options]` | Query-DSL search, optionally scoped to a space. |
| `projects` | `tasks projects [--json]` | List projects and areas. |
| `list` (`ls`) | `tasks list [options]` | List tasks with simple filters or a smart view. |
| `get` | `tasks get <id>` | Fetch one task by id, stable id, or unique prefix. |
| `add` | `tasks add <title-or-quick-expr> [options]` | Create or upsert a task. |
| `complete` (`done`) | `tasks complete <id>` | Complete a task, advancing recurrence and running `onCompletion`. |
| `update` (`edit`) | `tasks update <id> [options]` or `tasks update --query <expr> [options]` | Mutate one task, or bulk-mutate query matches. |
| `archive` | `tasks archive <id>` | Move a task to the archive target. |
| `rm` (`delete`) | `tasks rm <id> [--confirm-title <title>]` | Delete a task. |
| `convert` | `tasks convert <id> [--dry-run]` | Convert inline task line ↔ YAML task file. |
| `lint` | `tasks lint "<inline task line>"` | Validate a candidate inline task line. |
| `kanban` | `tasks kanban [--by <group>] [--project <p>]` | Print Kanban columns. |
| `calendar` | `tasks calendar [--month YYYY-MM] [--date YYYY-MM-DD]` | Print the calendar agenda. |

Unknown commands produce a `usage-error` and exit code `64`.

### `query`

```text
tasks query ['<expr>'] [--space <id>] [--quick-filter <ids>] [--sort <by>]
            [--limit N] [--offset N] [--include-body]
```

| Option | Default | Meaning |
|---|---|---|
| `--space` | none | Evaluate the space's sections and quick filters |
| `--quick-filter` | none | Comma-separated quick filter ids |
| `--sort` | `due` | Sort mode |
| `--limit` | none | Maximum number of results |
| `--offset` | `0` | Pagination offset |
| `--include-body` | false | Include task body markdown in results |

The query expression syntax is documented in [QUERY_DSL.md](QUERY_DSL.md).

### `list`

```text
tasks list [--space <id>] [--view <view>] [--status <s>] [--project <p>]
           [--tag <t>] [--search <q>] [--open-only] [--limit N] [--offset N]
           [--include-body]
```

| Option | Default | Meaning |
|---|---|---|
| `--space` | none | Delegate to the query engine for that space |
| `--view` | `ALL` | Smart view: `today`, `overdue`, `upcoming`, `inbox`, `all` (case-insensitive) |
| `--status` | none | Status filter |
| `--project` | none | Project filter |
| `--tag` | none | Tag filter |
| `--search` | none | Free-text search over title, description, project, tags |
| `--open-only` | false | Exclude completed and cancelled tasks |
| `--offset` | `0` | Pagination offset |

### `add`

```text
tasks add <title-or-quick-expr> [--due <date>] [--scheduled <date>] [--start <date>]
          [--project <name>] [--parent <task>] [--priority <p>] [--recurrence <rrule>]
          [--reminder <datetime>] [--description <text>] [--prop k=v] [--set-prop k=v]
          [--assign-id] [--id <stable_id>] [--upsert] [--space <id>]
          [--inline <relative.md>] [--file <relative.md>]
```

- The positional expression is parsed by `QuickCaptureParser`; explicit flags
  override parsed values. See [VAULT_FORMAT.md](VAULT_FORMAT.md#quick-capture-grammar).
- `--prop` and `--set-prop` values are typed: `true`/`false` become booleans,
  integer and decimal literals become numbers, everything else is a string.
- `--upsert` requires `--id`; without it a new task is created.
- `--inline` and `--file` are aliases for the inline file target.

### `update` / `edit`

```text
tasks edit <id> [--title <t>] [--status <s>] [--priority <p>]
                [--due <date|clear>] [--scheduled <date|clear>] [--start <date|clear>]
                [--project <name|clear>] [--parent <task|clear>] [--clear-parent]
                [--recurrence <rrule|clear>] [--reminder <datetime|clear>]
                [--description <text>] [--append-note <text>] [--log <text>]
                [--add-tag <tag>] [--remove-tag <tag>] [--set-prop k=v]
                [--clear-prop <key>] [--skip-occurrence <date>]
                [--assign-id] [--set-id <id>] [--if-hash <hash>]

tasks edit --query <expr> [mutation flags] [--acknowledge-count N]
           [--acknowledge-id <id[,id]>] [--dry-run]
```

- Passing `clear` as a date, project, parent, recurrence, or reminder value
  clears that field.
- `--log` appends a log entry; `--append-note` appends note text.
- `--if-hash` enables optimistic concurrency: the update fails with
  `if-hash-mismatch` if the task changed since it was read.
- The `--query` form is a bulk operation. `--acknowledge-count` must match the
  number of matched tasks exactly. `--dry-run` previews outcomes.

## Examples

```bash
./tasks doctor --json
./tasks spaces --counts
./tasks query 'status:open due:<next7d priority:>=high' --json
./tasks query 'status:!done due:<next7d' --space inbox --limit 10 --sort due
./tasks list --view today --open-only
./tasks add "Review lecture slides !high @tomorrow #uni [[Uniwersytet]]" --assign-id --set-prop effort=2
./tasks add "Prepare MCP demo" --due 2026-12-18 --project Uniwersytet --priority high --assign-id
./tasks edit <id> --status in_progress --log "Started review"
./tasks edit <id> --due clear --if-hash <content_hash>
./tasks edit --query 'project:Work status:todo' --priority high --dry-run --acknowledge-count 3
./tasks done <id>
./tasks archive <id>
./tasks rm <id> --confirm-title "Buy milk"
./tasks convert <id> --dry-run
./tasks lint "- [ ] Buy milk"
./tasks kanban --by project --project Uniwersytet
./tasks calendar --month 2026-12
./tasks settings init --preset beautytasks
./tasks mcp
```

## Output

### Human-readable

Task lists render as:

```text
[ ] Task title ⏫ [[Project]] 📅 2026-12-18  [yaml: t-abc123]
```

`get` prints labelled fields (`ID`, `Stable ID`, `Hash`, `Deeplink`, `Title`,
`Status`, `Priority`, `Projects`, `Contexts`, `Due`, `Scheduled`, `Start`,
`Recurrence`, `Source`, and `Props` when present).

### JSON (`--json`)

Successful output uses an `ok` envelope:

```json
{ "ok": true, "task": { "...": "..." } }
```

Errors are written to stdout in JSON mode:

```json
{ "ok": false, "code": "usage-error", "message": "...", "hint": "..." }
```

In human mode errors go to stderr as `Error [<code>]: <message>` with an
optional `Hint:` line.

## Exit codes

| Code | Error codes |
|---|---|
| `0` | Success |
| `2` | `ambiguous-id` |
| `64` | `usage-error`, `acknowledge-required`, `confirm-title-mismatch`, `task-block-protected` |
| `65` | `invalid-query`, `invalid-value`, `lossy-conversion` |
| `66` | `not-found` |
| `74` | `io-error` |
| `75` | `if-hash-mismatch`, `file-changed-since-read`, `block-changed`, `block-gone` |
| `78` | `settings-quarantined`, `vault-not-found` |
