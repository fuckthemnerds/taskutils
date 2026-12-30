# Plugin (TaskUtil)

`plugin/` contains a standalone editor plugin written in
plain CommonJS. It manages tasks and projects directly through the
vault API.

- Plugin id: `taskutil`
- Name: `TaskUtil`
- Version: `1.0.0`
- Minimum editor version (see `manifest.json`): `1.6.0`
- Files: `main.js` (~2,580 lines), `manifest.json`, `styles.css`, `install.sh`

> The plugin does not call the `tasks` CLI, the MCP server, or the Kotlin
> `:core` library. It is an independent vault-file implementation. "Sync" with
> the Android/CLI side happens only at the vault level (for example through
> external file sync), not through IPC.

## Install

```bash
./install.sh <VAULT_DIR>
```

`VAULT_DIR` is required: the vault directory to install into.
The script:

1. Copies `manifest.json`, `main.js`, and `styles.css` to
   `$VAULT_DIR/.obsidian/plugins/taskutil/`.
2. Registers `taskutil` in `$VAULT_DIR/.obsidian/community-plugins.json`
   (creating the file if needed).

Then enable **TaskUtil** in the editor's community plugins settings.

## Features

### Views

| View type id | Class | Purpose |
|---|---|---|
| `taskutil-view` | `TaskUtilView` | Main workspace tab |
| `taskutil-sidebar-view` | `TaskUtilSidebarView` | Sidebar launcher |

The main view has a toolbar with search, sorting, and three view modes:

- **List** – grouped task rows with search and sorting.
  Smart views: `inbox`, `today` (split into Overdue/Today), `upcoming`,
  `all`, `completed`, plus project and tag views.
- **Kanban** – columns: To Do (`open`, `ready`, `someday`), In Progress
  (`in-progress`), Planned (`planned`), On Hold / Blocked (`on-hold`,
  `blocked`, `deferred`), Done (`done`, `cancelled`). Drag and drop changes the
  task status.
- **Calendar** – Monday-first month grid with per-day task chips and a `+`
  action to create a task due that day.

Ribbon icon: `check-square` ("Open TaskUtil"). Status bar shows
`TaskUtil (<open count>)`.

### Commands

| Command id | Name |
|---|---|
| `open-taskutil` | Open TaskUtil |
| `open-taskutil-tab` | Open TaskUtil in Main Tab |
| `open-inbox` | Open Inbox |
| `open-today` | Open Today |
| `open-upcoming` | Open Upcoming |
| `open-all` | Open All Tasks |
| `open-completed` | Open Completed |
| `new-task` | New Task |
| `quick-add-task` | Quick Add Task |
| `new-project` | New Project |
| `search-tasks` | Search Tasks |
| `convert-note-to-task` | Turn Current Note into a Task |
| `count-tasks` | Count Tasks |

### Settings

Stored in the plugin's `data.json`:

| Key | Default | Meaning |
|---|---|---|
| `tasksFolder` | `taskutil` | Where new task notes are created |
| `archiveFolder` | `taskutil/Archive` | Archive folder |
| `projectsFolder` | `taskutil/Projects` | Projects folder |
| `includeLegacy` | `false` | Also read/update `Legacy/Items` and `Legacy/Projects` |
| `showCompleted` | `false` | Show completed tasks in lists |
| `enableReminders` | `true` | In-editor reminder notifications |

### Task editor

`TaskEditorModal` creates and edits tasks with chips for status, priority,
project, due, scheduled, reminder, repeat, tags/contexts, and parent. It
supports subtasks (list, complete, unlink, add) and recurrence presets
(`FREQ=DAILY`, weekdays, weekly, monthly, yearly, or a custom RRULE). The note
body is loaded and written back for non-legacy notes. `Ctrl/Cmd+Enter`
saves.

`NewProjectModal` creates a project note with a name and color (default
`#4589ff`).

### Reminders

A 30-second interval checks open tasks with a reminder timestamp. When
`enableReminders` is on and a reminder is within the last minute of its trigger
time, the plugin shows a 10-second Notice and a browser notification (if
permission is granted). Triggers are deduplicated per task and reminder value.

## File format

Tasks are markdown notes with frontmatter such as:

```yaml
id: t-...
title: "Task title"
status: open
priority: high
due: 2026-12-18
reminders: ["2026-12-17T18:00"]
recurrence: "FREQ=WEEKLY"
parent: "[[Parent task]]"
projects: ["[[Project]]"]
tags: []
contexts: []
dateCreated: 2026-12-01T10:00:00
dateModified: 2026-12-10T12:30:00
```

Statuses: `open`, `in-progress`, `planned`, `on-hold`, `ready`, `blocked`,
`deferred`, `someday`, `done`, `cancelled` (with aliases such as `todo`,
`doing`, `completed`). Priorities: `highest`, `high`, `medium`, `low`,
`lowest`, `none` (also `p1`–`p5`).

Project notes use `type: project`, an `id` (`p-...`), `status`, optional
`color`, and a `# Name` body.

When `includeLegacy` is enabled, writes to `Legacy/` files use the
legacy dialect (`todo`/`in_progress`, `completed`/`cancelled` timestamps,
singular `project`, `description` frontmatter, `modified` timestamp).

## Quick add grammar

The quick-add input (placeholder:
`Submit lab !high @tomorrow ^tomorrowT09:00 #uni [[Uniwersytet]]`) supports:

| Token | Meaning |
|---|---|
| `!high`, `!medium`, `!low`, `!highest`, `!lowest`, `!p1`–`!p5` | Priority |
| `@today`, `@tomorrow`, `@+3d`, `@+2w`, `@2026-12-18`, `@today 10:00` | Due date/time |
| `^HH:MM`, `^tomorrowT09:00`, date token | Reminder |
| `#tag` | Tag |
| `[[Project]]` | Project |

## Styling

`styles.css` defines the plugin's design system using editor CSS variables:
shell/sidebar layout, task rows, pills, priority checkbox colors, Kanban columns
and cards, calendar grid, editor modal chips/trays, subtasks, and tag pills.

## Development notes

- No build step or `package.json`: `main.js` is the source and the shipped
  artifact. Internal helpers are exported at the end of the file for tests.
- Vault changes (`create`, `modify`, `delete`, `rename`, metadata changes)
  trigger a debounced (250 ms) refresh.
- The plugin ignores its own settings, archive, and projects folders when
  scanning for tasks.
