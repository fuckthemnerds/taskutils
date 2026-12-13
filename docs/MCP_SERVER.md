# MCP Server

`tasks mcp` starts a stdio JSON-RPC 2.0 server that exposes the vault to MCP
clients (agents, editors, IDEs). The implementation lives in
`:cli` under `dev.taskforge.cli.mcp` (`McpServer.kt`, `McpToolCatalog.kt`).

- Server name: `taskutil-obsidian`
- Server version: `3.1.2`
- MCP protocol version: `2024-11-05`
- Transport: newline-delimited JSON-RPC over stdin/stdout
- Tool count: **53**

## Client configuration

Any MCP client that supports stdio servers can launch it. Example:

```json
{
  "mcpServers": {
    "taskforge": {
      "command": "/home/sisyphus/Projects/tasks/tasks",
      "args": ["mcp"],
      "env": { "TASKFORGE_VAULT": "/home/sisyphus/Storage-Syncthing/obsidian/MyVault" }
    }
  }
}
```

The vault is resolved with the same rules as the CLI (see
[CLI.md](CLI.md#vault-resolution-order)); set `TASKFORGE_VAULT` or pass
`--vault` before `mcp` if the default path is not the vault you want.

## Transport details

- Reads UTF-8 lines from stdin; each non-empty trimmed line is one JSON-RPC
  message. Blank lines are skipped.
- Writes each response as a single compact JSON line followed by a newline and
  a flush.
- Runs until stdin reaches EOF.
- Notifications (requests without an `id`, or with `id: null`) get no response,
  including `notifications/initialized`.

## Methods

| Method | Params | Result |
|---|---|---|
| `initialize` | none | `protocolVersion`, `capabilities` (`tools`, `resources`), `serverInfo` |
| `ping` | none | `{}` |
| `tools/list` | none | All 53 tool definitions with JSON schemas |
| `tools/call` | `name`, `arguments` | `{ content: [{ type: "text", text: "<result JSON>" }], isError }` |
| `resources/list` | none | The four resources below |
| `resources/read` | `uri` | `{ contents: [{ uri, mimeType, text }] }` |

### Resources

| URI | Name | Content |
|---|---|---|
| `taskforge://dialect` | Vault Dialect Contract | Resolved dialect JSON |
| `taskforge://spaces` | Saved Spaces | Saved space definitions |
| `taskforge://summary/today` | Today's Tasks Summary | Today's task summary |
| `taskforge://projects` | Obsidian Vault Projects | Projects and areas |

All resources have `mimeType: application/json`. Unknown URIs return an
invalid-params error.

## Tool catalog

All tool inputs are JSON objects (`type: "object"`). Parameters marked ✓ are
required. The catalog in `McpToolCatalog.kt` is the authority; the table below
mirrors it.

### Task creation

| Tool | Parameters | Required |
|---|---|---|
| `add_task` | `title`, `quickExpression`, `status`, `priority`, `due`, `scheduled`, `start`, `project`, `projects[]`, `contexts[]`, `tags[]`, `parent`, `depends_on[]`, `on_completion`, `duration`, `recurrence`, `reminder`, `description`, `props{}`, `assign_id`, `id`, `upsert`, `space`, `inlineFile`, `file` | none |
| `bulk_add_tasks` | `items[]` (each an `add_task` argument object) | `items` ✓ |
| `create_task` | Alias of `add_task` with a narrower schema (`title`, `quickExpression`, `due`, `scheduled`, `priority`, `project`, `parent`, `recurrence`, `reminder`, `description`, `inlineFile`) | none |

`upsert: true` requires `id`. Results include a `deeplink` of the form
`taskforge:///task/<stableId or id>`.

### Reading

| Tool | Parameters | Required |
|---|---|---|
| `query_tasks` | `query`, `space`, `quick_filters[]`, `sort` (default `due`), `limit`, `offset` (default 0), `include_body` (default false) | none |
| `get_task` | `id` | `id` ✓ |
| `get_tasks` | `ids[]` | `ids` ✓ |
| `list_tasks` | `view`, `status`, `project`, `tag`, `search`, `includeCompleted` (default true) | none |

`query_tasks` returns `count`, `truncated`, `next_offset`, `tasks`, `partial`.
Query syntax: [QUERY_DSL.md](QUERY_DSL.md).

### Editing

| Tool | Parameters | Required |
|---|---|---|
| `update_task` | `id`, `if_hash`, `title`, `status`, `priority`, `due`, `scheduled`, `start`, `project`, `projects[]`, `contexts[]`, `parent`, `set_parent`, `clear_parent`, `depends_on[]`, `on_completion`, `duration`, `tags[]`, `add_tags[]`, `remove_tags[]`, `recurrence`, `reminder`, `description`, `append_note`, `logEntry`, `set_props{}`, `clear_props[]`, `skip_occurrence`, `assign_id`, `set_id` | `id` ✓ |
| `bulk_update_tasks` | `ids[]`, `query`, `patch{}` (an `update_task` mutation), `dry_run`, `acknowledge_count`, `acknowledge_ids[]` | `patch` ✓ |

Date fields accept `"clear"`. `set_parent` takes precedence over `parent`.
`if_hash` provides optimistic concurrency (`if-hash-mismatch` on conflict).

### Lifecycle

| Tool | Parameters | Required |
|---|---|---|
| `complete_task` | `id` | `id` ✓ |
| `bulk_complete_tasks` | `ids[]`, `query`, `dry_run`, `acknowledge_count`, `acknowledge_ids[]` | none |
| `archive_task` | `id` | `id` ✓ |
| `delete_task` | `id`, `confirm_title` | both ✓ |
| `bulk_delete_tasks` | `ids[]`, `query`, `dry_run`, `acknowledge` (must be true at runtime), `acknowledge_count`, `acknowledge_ids[]` | none |

`complete_task` returns the task plus `was_dependency_blocked`, `archived`,
and `deleted`. Bulk tools require exactly one of `ids` or `query`.

### Moving tasks and notes

| Tool | Parameters | Required |
|---|---|---|
| `move_task` | `id`, `target_path`, `section` | `id`, `target_path` ✓ |
| `bulk_move_tasks` | `ids[]`, `query`, `target_path`, `section`, `dry_run`, `acknowledge_count`, `acknowledge_ids[]` | `target_path` ✓ |
| `move_note` | `path`, `dest` | both ✓ |
| `delete_note` | `path`, `confirm_title` | both ✓ |

`move_note` rewrites vault wikilinks. `delete_note` moves the note to `.trash/`
and unlinks references.

### Notes and meeting notes

| Tool | Parameters | Required |
|---|---|---|
| `create_note` | `title`, `content`, `folder`, `daily` | none |
| `read_note` | `path` | `path` ✓ |
| `update_note` | `path`, `content`, `expected_digest`, `dry_run` | `path`, `content`, `expected_digest` ✓ |
| `patch_note_block` | `path`, `block_id`, `op`, `new_raw`, `position`, `offset`, `second_id`, `expected_digest`, `on_conflict` (default `reject`), `dry_run` | `path`, `block_id`, `op`, `expected_digest` ✓ |
| `patch_note_frontmatter` | `path`, `key`, `value`, `remove`, `expected_digest`, `dry_run` | `path`, `key`, `expected_digest` ✓ |
| `list_meeting_notes` | `series`, `from` (`YYYY-MM-DD`), `to`, `open_items`, `include_closed` | none |

`patch_note_block` operations: `replace`, `insert`, `delete`, `split`, `merge`,
`indent`, `outdent`. Positions: `before`, `after`, `child_of`. Notes use
digest-guarded optimistic concurrency; see
[CORE.md](CORE.md#vaultnoteservice).

### Conversion and hierarchy

| Tool | Parameters | Required |
|---|---|---|
| `convert_task` | `id`, `dry_run` | `id` ✓ |
| `bulk_convert_tasks` | `ids[]`, `query`, `dry_run`, `acknowledge_count`, `acknowledge_ids[]` | none |
| `outdent_task` | `id` | `id` ✓ |
| `bulk_reparent_tasks` | `ids[]`, `query`, `parent`, `dry_run`, `acknowledge_count`, `acknowledge_ids[]` | none |

### Diagnostics and properties

| Tool | Parameters | Required |
|---|---|---|
| `lint_task` | `lines[]` | `lines` ✓ |
| `normalize_references` | `dry_run` | none |
| `doctor` | none | none |
| `list_properties` | none | none |
| `set_property` | `key`, `type` (`text\|number\|boolean\|date\|list`, default `text`), `options[]`, `scope` (`all\|tasknotes\|inline`, default `all`) | `key` ✓ |
| `move_property` | `key`, `before`, `after` | `key` ✓ |
| `delete_property` | `key` | `key` ✓ |
| `get_dialect` | none | none |

### Spaces

| Tool | Parameters | Required |
|---|---|---|
| `list_spaces` | `include_counts` | none |
| `get_space` | `id` (omit to list all) | none |
| `set_space` | `id`, `slug`, `name`, `icon`, `color`, `hidden` | `name` ✓ |
| `move_space` | `id`, `before`, `after` | `id` ✓ |
| `delete_space` | `id` | `id` ✓ |
| `validate_space` | `space{}` | `space` ✓ |
| `set_section` | `space_id`, `section_id`, `kind` (`taskQuery\|eventQuery\|noteQuery`), `group_by` (`none\|status\|happensDate\|cancelledDate`), `kanban_mode` | `space_id`, `section_id` ✓ |
| `move_section` | `space_id`, `section_id`, `before`, `after` | `space_id`, `section_id` ✓ |
| `delete_section` | `space_id`, `section_id` | both ✓ |
| `set_space_defaults` | `space_id`, `default_tags[]`, `default_projects[]`, `default_contexts[]` | `space_id` ✓ |
| `set_quick_filter` | `space_id`, `filter_id`, `name`, `conditions[]` | `space_id`, `filter_id`, `name` ✓ |
| `move_quick_filter` | `space_id`, `filter_id`, `before`, `after` | `space_id`, `filter_id` ✓ |
| `delete_quick_filter` | `space_id`, `filter_id` | both ✓ |

### Configuration and convenience

| Tool | Parameters | Required |
|---|---|---|
| `init_vault_settings` | `preset` (`auto\|taskforge\|beautytasks`) | none |
| `list_projects` | none | none |
| `get_calendar_agenda` | `startDate`, `endDate` (`YYYY-MM-DD`; default today .. today+6) | none |
| `get_kanban` | `groupBy` (`status\|project\|priority\|tag\|due`), `project` | none |

Full tool-name list: `add_task`, `bulk_add_tasks`, `query_tasks`, `get_task`,
`get_tasks`, `update_task`, `bulk_update_tasks`, `complete_task`,
`bulk_complete_tasks`, `archive_task`, `delete_task`, `bulk_delete_tasks`,
`move_task`, `bulk_move_tasks`, `move_note`, `delete_note`, `create_note`,
`read_note`, `list_meeting_notes`, `patch_note_block`, `update_note`,
`patch_note_frontmatter`, `convert_task`, `bulk_convert_tasks`, `outdent_task`,
`bulk_reparent_tasks`, `lint_task`, `normalize_references`, `doctor`,
`list_spaces`, `get_dialect`, `list_properties`, `set_property`,
`move_property`, `delete_property`, `get_space`, `set_space`, `move_space`,
`delete_space`, `validate_space`, `set_section`, `move_section`,
`delete_section`, `set_space_defaults`, `set_quick_filter`,
`move_quick_filter`, `delete_quick_filter`, `init_vault_settings`,
`list_tasks`, `create_task`, `list_projects`, `get_calendar_agenda`,
`get_kanban`.

## Errors

JSON-RPC-level errors:

| Code | When |
|---|---|
| `-32700` | Unparseable JSON line |
| `-32600` | Missing `method` with a non-null `id` |
| `-32602` | Invalid params (missing tool name, unknown method or resource URI) |
| `-32603` | Unexpected exception during dispatch |
| `-32000` | `TaskForgeException` escaping dispatch (e.g. vault/config errors while reading a resource) |

Tool-level failures are reported inside a successful JSON-RPC response as:

```json
{
  "content": [{ "type": "text", "text": "{\"code\":\"if-hash-mismatch\",\"message\":\"...\",\"hint\":\"...\"}" }],
  "isError": true
}
```

Unknown tool names return `isError: true` with `usage-error`.

## Implementation notes

- `McpServer(service)` wraps a single `VaultTaskService` built on
  `NioVaultStorageAdapter(vaultPath)`.
- Every tool call is dispatched with `runBlocking` around the suspend core APIs.
- `create_task` shares the `add_task` handler; `list_tasks` uses
  `VaultTaskService.listTasks(TaskFilter(...))`.
- The help text in the CLI says "48+ tools"; the catalog currently defines 53.
