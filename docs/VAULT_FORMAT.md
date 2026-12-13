# Vault Format

This document describes what lives inside a TaskForge vault: configuration
files, spaces, task file formats, and the quick-capture syntax. The code that
reads and writes it is in `:core` (see [CORE.md](CORE.md)).

## Vault layout

All configuration lives under `taskutil/Settings/`:

| Path | Purpose |
|---|---|
| `taskutil/Settings/settings.json` | Main vault settings |
| `taskutil/Settings/spaces/<slug>.json` | One file per saved space |
| `taskutil/Settings/spaces.json` | Generated spaces index |
| `taskutil/Settings/dialect.json` | Generated dialect contract |
| `taskutil/Settings/agents.md` | Generated agent guide |
| `taskutil/Settings/space-deletions.json` | Space deletion tombstones |
| `taskutil/Settings/parent-cascade.json` | Parent statuses saved during subtask completion |
| `taskutil/Settings/properties.json` | Custom property definitions |

Legacy settings locations are read as fallbacks: `TaskForge/Settings/settings.json`
and `.taskforge/settings.json`.

Default content locations in the TaskForge preset:

| Path | Purpose |
|---|---|
| `taskutil/*.md` | YAML task notes |
| `taskutil/TaskUtil.md` | Default inline task file |
| `taskutil/Archive/` | Archived task notes |
| `taskutil/Projects/` | Project and area notes |
| `taskutil/TaskUtil-Archive.md` | Inline archive file |

The legacy preset uses `BeautyTasks/Items/`, `BeautyTasks/Projects/`, and
`BeautyTasks/Archive/` instead. Both layouts can coexist in one vault; legacy
folders are read even under the TaskForge preset.

## settings.json

`settings.json` is a JSON object with camelCase top-level sections. Unknown keys
are preserved when the file is rewritten. Top-level keys:

```json
{
  "$schema": "./settings.schema.json",
  "schemaVersion": 1,
  "compatVersion": 1,
  "updatedAt": "2026-01-01T00:00:00Z",
  "clientId": null,
  "agentContract": { },
  "exclusions": { },
  "general": { },
  "notifications": { },
  "priorityNames": { },
  "statusNames": { },
  "taskDefaults": { },
  "taskNotes": { }
}
```

Important defaults (exact keys):

- `agentContract.agent_files_generate_enabled = true`
- `exclusions.default_project_folder = "taskutil/Projects"`
- `exclusions.new_tasks_file = "taskutil/TaskUtil.md"`
- `exclusions.meeting_note_format = "[Meetings/]YYYY-MM-DD {{title}}"`
- `general.archived_tasks_file = "taskutil/TaskUtil-Archive.md"`
- `general.inline_task_format = "dataview"` (`"obsidiantasks"`/`"emoji"` selects emoji)
- `general.complete_parent_with_last_subtask = true`
- `general.stamp_task_ids = true`
- `general.tasks_overdue_on_due_date = false`
- `general.first_day_of_week = 0`
- `notifications.daily_note_format = "YYYY-MM-DD"`
- `taskDefaults.default_on_completion = "keep"`
- `taskDefaults.include_created_date_on_new_tasks = true`
- `taskNotes.task_notes_default_folder = "taskutil"`
- `taskNotes.task_notes_archive_folder = "taskutil/Archive"`
- `taskNotes.task_notes_identification_method = "property"`
- `taskNotes.use_task_notes_as_default = true`

Field names used when reading and writing task frontmatter are configurable via
`taskNotes.task_notes_field_*` (`status`, `title`, `priority`, `due`,
`scheduled`, `completedDate`, `dateCreated`, `dateModified`, `projects`,
`contexts`, `parent`, `recurrence`, `recurrence_anchor`, `complete_instances`,
`reminders`).

### Quarantine

A vault can be "quarantined" when configuration is unreadable:

- `settings.json` is empty → quarantined, defaults are used.
- `settings.json` is invalid JSON → quarantined, defaults and built-in spaces.
- `dialect.json` contains `"quarantined": true` or `dialect_version: 0` →
  quarantined even if settings parse.

Reads still work while quarantined (`doctor`, queries), but every mutation
fails with `settings-quarantined` (CLI exit code `78`).

## Spaces

A space is a JSON document stored at `taskutil/Settings/spaces/<slug>.json`:

```json
{
  "id": "space-work",
  "slug": "work",
  "schemaVersion": 2,
  "name": "Work",
  "displayOrder": 0,
  "hidden": false,
  "icon": "list",
  "color": 4292131657,
  "modifiedAt": 1730000000000,
  "defaultTags": [],
  "defaultProjects": [],
  "defaultContexts": [],
  "quickFilterGroups": [],
  "sections": [
    {
      "id": "primary",
      "kind": "taskQuery",
      "query": { "filterGroups": [], "filterGroupsMatchMode": "all" },
      "sortCriteria": [],
      "groupBy": "none",
      "kanbanMode": false
    }
  ]
}
```

- `color` is a signed 64-bit ARGB value.
- `sections[].kind` is `taskQuery`, `eventQuery`, or `noteQuery`.
- Filters use `filterGroups[]` containing `conditions[]` with
  `type`, `operator`, `value`, optional `days` and `propertyName`, and
  `matchMode` (`all`/`any`).
- Spaces are ordered by `displayOrder`, then name.
- When no space files exist, six built-in spaces are used: Today, Inbox,
  Upcoming, Completed Today, Cancelled, Kanban.

`space-deletions.json` is a tombstone list:

```json
[{ "id": "space-old", "slug": "old", "deletedAt": 1730000000000 }]
```

A space is considered deleted when a tombstone is newer than the space's
`modifiedAt`.

## Generated files

These are regenerated after settings or space changes (unless
`agentContract.agent_files_generate_enabled` is false):

- **`dialect.json`** – the resolved syntax contract: archive settings,
  completion rules, evaluation flags, exclusions, hidden statuses, inline field
  names and status symbols, new-task defaults, YAML field names and status
  write values, plus `dialect_version` and `generated_at`.
- **`spaces.json`** – an index of all spaces with display names, order, icon,
  color, add-recipe defaults, and sections.
- **`agents.md`** – a short human/agent guide listing the dialect preset, task
  folders, inline file, spaces, and the preferred MCP tools.

## Task notes (YAML frontmatter)

YAML task notes are markdown files with frontmatter:

```markdown
---
status: open
title: "Prepare demo"
priority: high
due: 2026-12-18
scheduled: 2026-12-15T09:00
projects: ["[[Uniwersytet]]"]
contexts: ["office"]
tags: ["work"]
parent: "[[Big project]]"
blockedBy: []
recurrence: "FREQ=WEEKLY;BYDAY=MO,WE"
reminders: ["2026-12-17T18:00"]
id: t-abc123
dateCreated: 2026-12-01T10:00:00
dateModified: 2026-12-10T12:30:00
---

Task body.
```

A note is treated as a task when:

- `taskNotes` is enabled, and
- it is not a project/area (`type: project` or `type: area`), and
- identification matches (`property` method: the configured property value
  matches, or the note is in the task folder and has the status field; `tag`
  method: the configured tag is present), or it lives in `BeautyTasks/Items/`
  with `type: task`.

Known frontmatter fields are mapped to `TaskItem`; every other frontmatter key
is exposed as a typed custom property (`props`) and as `noteProps`. Dates are
`YYYY-MM-DD` or `YYYY-MM-DDTHH:MM`. Multiple projects are supported.

Project notes live in the projects folder with `type: project` or `type: area`,
an `id` (`p-...`), `status`, optional `color` (`#rrggbb`), and a heading body.

## Inline tasks

Inline tasks are markdown checkbox lines in any vault file:

```markdown
- [ ] Buy milk [due:: 2026-12-14] [priority:: high] #errand
- [ ] Review PR ⏫ 📅 2026-12-14 🆔 t-42
```

Both formats are always parsed; the dialect only controls the write format.

### Bracket-field syntax

Built-in keys (case-insensitive): `due`, `scheduled`, `start`, `completion`,
`completed`, `cancelled`, `canceled`, `created`, `priority`, `repeat`,
`recurrence`, `oncompletion`, `id`, `dependson`, `duration`, `project`,
`recurrencelimit`, `dueattime`, `scheduledtime`, `starttime`,
`taskforgepending`, `reminder`. Any other `[key:: value]` becomes a custom
property, typed as boolean, number, list, or string. `(key:: value)` brackets
are accepted too.

### Emoji syntax

| Token | Meaning |
|---|---|
| `📅 YYYY-MM-DD` | Due date |
| `⏳ YYYY-MM-DD` | Scheduled date |
| `🛫 YYYY-MM-DD` | Start date |
| `➕ YYYY-MM-DD` | Created date |
| `✅ YYYY-MM-DD` | Completed date |
| `❌ YYYY-MM-DD` | Cancelled date |
| `⏰ YYYY-MM-DD[ T]HH:MM` | Reminder |
| `🆔 id` | Stable task id |
| `⛔ a,b` | Depends on |
| `⏲️ Nm` | Duration in minutes |
| `🔢 X` | Recurrence limit |
| `🏁 delete\|archive\|keep` | On completion |
| `🔁 every …` | Recurrence |
| `🔺 ⏫ 🔼 🔽 ⏬` | Priorities highest/high/medium/low/lowest |

Tags (`#tag`), contexts (`@context`), projects (`+[[Project]]`, `+project`, or
the first plain wikilink), and indentation-based subtasks are parsed from the
line text.

## Statuses and priorities

Ten statuses: `todo`, `in_progress`, `planned`, `on_hold`, `ready`, `blocked`,
`deferred`, `someday`, `done`, `cancelled`. Checkbox characters:
`' '`, `/`, `>`, `!`, `*`, `#`, `~`, `?`, `x`, `-`. Aliases such as `open`,
`doing`, `completed`, and `canceled` are accepted.

Six priorities: `highest`, `high`, `medium`, `none`, `low`, `lowest` (aliases
`urgent`, `p0`–`p4`, `normal`). Emoji: 🔺 ⏫ 🔼 (none) 🔽 ⏬.

## Quick capture grammar

Used by `tasks add "<text>"`, the MCP `add_task` tool, and the Android quick
capture. The parser is `QuickCaptureParser`.

| Syntax | Result |
|---|---|
| `+[[Project]]`, `[[Project]]`, `+project` | Projects |
| `#tag` | Tag |
| `@context` | Context (any `@word` that is not a date token) |
| `!high`, `!medium`, `!low`, `!highest`, `!lowest`, `!urgent` | Priority |
| `@today`, `@tomorrow`, `@next-mon`, `@next-week`, `@+3d`, `@2026-12-18`, optional `THH:MM` | Due date/time |
| `~today`, `~tomorrow`, `~next-mon`, `~+2d`, `~2026-12-18`, optional `THH:MM` | Scheduled date/time |
| `start:<date token>`, `🛫 <date token>` | Start date/time |
| `^<date token>`, `^HH:MM` | Reminder (`09:00` default time; time-only uses due, then scheduled, then today) |
| `every N days/weeks/months/years [on mon,wed] [when done]`, `daily`, `weekly`, `monthly`, `yearly`, `every weekday` | Recurrence |
| `2-4pm`, `14:00-15:30` | Start time plus duration |
| `noon`, `midnight`, `at 14:00`, `3pm` | Standalone time |
| `for 2h 30m`, `90m`, `2h` | Duration |

Date tokens: `today`, `tomorrow`, `next-mon`/`nextmon`, `next-week`/`nextweek`,
`+Nd`, `+Nw`, or an ISO date. The cleaned title falls back to the raw input if
everything was consumed.

## Dialect presets

| Aspect | `taskforge` | `beautytasks` |
|---|---|---|
| Task folder | `taskutil` | `BeautyTasks/Items` |
| Projects folder | `taskutil/Projects` | `BeautyTasks/Projects` |
| Archive | `taskutil/Archive` | `BeautyTasks/Archive` |
| Identification | property `status` | property `type: task` |
| Parent encoding | projects link | parent field |
| Status values | `open`, `in-progress`, `on-hold`, ... | `todo`, `in_progress`, `on_hold`, ... |
| Timestamp fields | `dateCreated`, `completedDate`, `cancelledDate` | `created`, `completed`, `cancelled` |

`tasks settings init --preset auto|taskforge|beautytasks` selects one
explicitly. With `auto`, an existing legacy layout is detected.
