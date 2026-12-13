# `:core` Library

`core` is the shared Kotlin/JVM library used by the CLI/MCP server and the
Android app. It owns the vault model, configuration, parsers, query engine,
services, and storage abstraction. Package root: `dev.taskutil.core`.
Java/JVM target: 17. Dependencies: `kotlinx-serialization-json`,
`kotlinx-coroutines-core`.

## Source map

```text
core/src/main/kotlin/dev/taskutil/core/
├── config/
│   ├── VaultSettings.kt        settings.json model + codec
│   ├── VaultDialect.kt        normalized syntax contract + presets
│   ├── SpaceModels.kt         spaces, filters, evaluator, validator, defaults
│   └── VaultConfigManager.kt  load/save all config, quarantine, generated files
├── model/
│   ├── TaskItem.kt            task entity, status/priority enums, source, hashing
│   ├── TaskMutation.kt        request DTOs, filters, smart views, kanban, agenda
│   ├── RecurrenceRule.kt      RRULE/emoji parsing and next-occurrence math
│   ├── ProjectItem.kt         project/area entity
│   └── TaskUtilError.kt      ErrorCode + TaskUtilException
├── parser/
│   ├── FrontmatterDocument.kt line-preserving YAML frontmatter editing
│   ├── YamlTaskCodec.kt       YAML task-note parse/create/mutate
│   ├── InlineTaskCodec.kt     bracket-field + emoji checkbox parse/render/mutate
│   └── QuickCaptureParser.kt  natural-language quick capture
├── query/
│   ├── QueryAst.kt            And / Or / Not / Predicate
│   ├── QueryParser.kt         lexer + recursive-descent parser
│   └── QueryEvaluator.kt      corpus context + predicate evaluation
├── service/
│   ├── VaultTaskService.kt    high-level facade over everything
│   ├── TaskQueryEngine.kt     filtering, sorting, kanban, summaries, agenda
│   └── VaultNoteService.kt    note blocks, digests, meetings, links
└── storage/
    ├── VaultStorageAdapter.kt storage interface + ignore rules
    └── NioVaultStorageAdapter.kt java.nio implementation
```

## Models

### `TaskItem`

The central entity. Identity is `id` (corpus id) plus optional `stableId`
(written into the vault). Fields include:

- Title, `status`, `priority`
- `dueDate`/`dueTime`, `scheduledDate`/`scheduledTime`, `startDate`/`startTime`
- `createdAt`, `modifiedAt`, `completedAt`, `cancelledAt`
- `project`, `projects`, `contexts`, `parent`, `parentId`, `depth`, `dependsOn`
- `onCompletion`, `durationMinutes`, `tags`, `description`
- `recurrence`, `recurrenceLimit`, `completeInstances`, `skippedInstances`,
  `reminderAt`
- `bodyMarkdown`, `props`, `noteProps`, meeting fields
- `contentHash` and `source`

`source` is a sealed class:

```kotlin
sealed class TaskSource { abstract val relativePath: String
  data class YamlFile(override val relativePath: String) : TaskSource()
  data class InlineLine(override val relativePath: String, val lineNumber: Int,
      val rawLine: String, val formatStyle: InlineFormatStyle = BRACKET,
      val indentSpaces: Int = 0) : TaskSource()
}
```

Computed properties: `isYaml`, `isInline`,
`deeplink = "taskutil:///task/${stableId ?: id}"`,
`happensDate` (earliest of start/scheduled/due), `effectiveProjects`.
`computeContentHash(raw)` returns the first 8 bytes of SHA-256 as 16 hex chars.

### Enums

- `TaskStatus` (10 values): `TODO`, `IN_PROGRESS`, `PLANNED`, `ON_HOLD`,
  `READY`, `BLOCKED`, `DEFERRED`, `SOMEDAY`, `DONE`, `CANCELLED`, each with
  `yamlValue`, `checkboxChar`, `displayName`, and `isTerminal`.
- `TaskPriority` (6 values): `HIGHEST` (rank 5, 🔺), `HIGH` (4, ⏫),
  `MEDIUM` (3, 🔼), `NONE` (2), `LOW` (1, 🔽), `LOWEST` (0, ⏬).
- `OnCompletionAction`: `KEEP`, `ARCHIVE`, `DELETE`.
- `InlineFormatStyle`: `EMOJI`, `BRACKET`.

### Recurrence

`RecurrenceRule(frequency, interval, basedOnCompletion, weekdays, basis)`
supports RRULE strings, emoji phrases, and human text:

```kotlin
RecurrenceRule.parse("every week on mon,wed when done")
rule.toRRule()          // FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,WE
rule.toEmojiPhrase()     // every week on mon,wed when done
rule.nextOccurrence(LocalDate.now())
```

### Errors

`ErrorCode` maps to a wire code and a CLI exit code (see
[CLI.md](CLI.md#exit-codes)). `TaskUtilException(code, message, hint, details)`
is thrown for all domain failures. Reads degrade gracefully (corrupt optional
files are skipped), while mutations fail fast; config corruption is surfaced as
`SettingsHealth.Quarantined` and blocks writes only.

## Configuration

`VaultConfigManager(storage)` loads and saves everything under
`taskutil/Settings/` (see [VAULT_FORMAT.md](VAULT_FORMAT.md)):

```kotlin
suspend fun loadState(hasLegacyFolderHint: Boolean? = null): LoadedVaultConfig
suspend fun initializeVaultSettings(preset: String? = null): LoadedVaultConfig
suspend fun saveSettings(settings: VaultSettings)
suspend fun saveSpace(space: SpaceDefinition): SpaceDefinition
suspend fun deleteSpace(idOrSlug: String): Boolean
suspend fun saveParentCascade(cascade: Map<String, String>)
suspend fun saveProperties(properties: List<CustomPropertyDef>)
suspend fun regenerateAgentFiles(settings, dialect, spaces)
```

`LoadedVaultConfig` holds `settings`, `dialect`, `spaces`, `spaceDeletions`,
`parentCascade`, `properties`, and `health`. `SettingsHealth` is either
`Healthy` or `Quarantined(filePath, reason)`.

`VaultDialect.fromSettings(settings, settingsPresentOnDisk)` resolves the
preset (`taskutil` or `legacy`), inline write format, field names, status
write values, archive behavior, and new-task defaults. `dialect.json` is an
output contract and is never read back for behavior (only its quarantine marker
is inspected).

`SpaceModels.kt` also contains the space evaluation engine:

```kotlin
SpaceEvaluator.evaluate(space, tasks, activeQuickFilterIds, today)
SpaceEvaluator.groupTasks(tasks, groupBy, today, ascending)
SpaceValidator.validate(space)
DefaultSpaces.all()   // today, inbox, upcoming, completedToday, cancelled, kanban
```

## Parsers

### `FrontmatterDocument`

Line-preserving YAML frontmatter editor: keeps key order, comments, unknown
fields, and the body verbatim. API: `hasKey`, `allKeys`, `getJsonValue`,
`setJsonValue`, `getScalar`, `getList`, `setScalar`, `setInlineList`,
`removeKey`, `render`, plus `parse`/`empty` factories. Supports inline and block
lists, quoted scalars, and CRLF/LF.

### `YamlTaskCodec`

YAML task-note codec:

```kotlin
isTaskNote(relativePath, doc, dialect): Boolean
parseTask(relativePath, content, dialect): TaskItem?
parseProject(relativePath, content): ProjectItem?
createNewTaskContent(request, now, dialect): Pair<String, String>  // id to content
applyMutation(existingContent, mutation, now, dialect): String
appendDetailsLogEntry(existingBody, entryText, now): String
sanitizeFileName(title); generateId(prefix); unwrapWikilink(raw); formatWikilink(name)
```

Field resolution prefers configured field names, then hardcoded aliases
(`created`, `completed`, `cancelled`, `project`, `description`, ...), which
keeps legacy notes readable. Writes stamp timestamps, status write values,
projects as wikilinks, and completion/cancellation fields.

### `InlineTaskCodec`

Parses markdown checkbox lines (`- [ ]`, `* [x]`, `+ [>]`) in both
bracket-field and emoji formats simultaneously:

```kotlin
parseFile(relativePath, content, dialect): List<TaskItem>
parseLine(relativePath, lineNumber, rawLine, dialect): TaskItem?
formatNewLine(request, today, dialect): String
applyMutation(existingTask, mutation, today, dialect): String
renderTaskLine(prefix, task): String
replaceLineInFile(fileContent, lineNumber, expectedRawLine, newLine, insertExtraLineBefore)
deleteLineInFile(fileContent, lineNumber, expectedRawLine)
```

`parseFile` skips frontmatter and fenced code blocks, derives parent/child
hierarchy from indentation, and attaches note props and meeting fields. Inline
corpus ids look like `inline:<path>:<line>:<hash8>`. Line replacement is guarded
by the expected raw line, so concurrent edits are not silently overwritten.

### `QuickCaptureParser`

```kotlin
QuickCaptureParser.parse(input, today = LocalDate.now()): NewTaskRequest
```

Grammar table: [VAULT_FORMAT.md](VAULT_FORMAT.md#quick-capture-grammar).

## Query engine

```kotlin
QueryParser.parse(input): QueryExpr?
QueryEvaluator.filter(tasks, query, today, dialect): List<TaskItem>
QueryEvaluator.matches(task, expr, ctx): Boolean
QueryEvaluator.validatePredicate(token, rawValue)
TaskCorpusContext(tasks, today, dialect)
```

`TaskCorpusContext` indexes by id, stable id, and lowercased title, with child
and dependent maps. Token semantics: [QUERY_DSL.md](QUERY_DSL.md).

## Services

### `VaultTaskService`

The facade used by the CLI, MCP server, and Android app:

```kotlin
VaultTaskService(storage: VaultStorageAdapter)
val configManager: VaultConfigManager
val noteService: VaultNoteService

refresh(); getSnapshot(forceRefresh); ensureNotQuarantined()
resolveTask(ref); getTaskById(id); listTasks(filter)
queryTasks(query, spaceId, quickFilterIds, sortBy, limit, offset, includeBody)
listProjects(); buildKanban(groupBy, projectFilter, includeCompleted)
getCalendarAgenda(startDate, endDate)
createTask(request); upsertTask(explicitId, request)
updateTask(taskId, mutation); completeTask(taskId); completeTaskDetailed(taskId)
archiveTask(taskId); deleteTask(taskId, confirmTitle, requireConfirm)
moveTask(taskId, targetPath, sectionHeader); convertTask(taskId, dryRun)
outdentTask(taskId)
bulkExecute(ids, query, acknowledgeCount, acknowledgeIds, dryRun,
            requireAcknowledgeTrue, acknowledgeFlag, action)
doctor(); lintTask(lines); normalizeReferences(dryRun)
listSpaces(includeCounts); getSpace(idOrSlug); setSpace(space); deleteSpace(idOrSlug)
validateSpace(space)
listProperties(); setProperty(prop); moveProperty(key, beforeKey, afterKey)
deleteProperty(key)
```

Key behaviors:

- **Snapshot cache** – re-parses only files whose mtime, size, or dialect
  preset changed.
- **Resolution** – exact stable id/id first, then unique prefix; zero matches
  → `not-found`, multiple → `ambiguous-id`.
- **Creation** – applies space defaults; chooses inline vs YAML target; avoids
  filename collisions with ` (2)` suffixes.
- **Updates** – optional `ifHash` optimistic check; inline line replacement;
  reopens cascaded parents when a subtask reopens.
- **Completion** – detects blocked dependencies; recurring tasks advance to the
  next occurrence (recording completed instances); `onCompletion` can archive
  or delete; parent cascade can complete the parent with its last subtask.
- **Archive/delete** – YAML notes move to the archive folder or `.trash/`;
  inline lines are removed and archived under a `## From:` section.
- **Conversion** – inline ↔ YAML; refuses lossy conversions.
- **Bulk operations** – exactly one of ids/query, dry-run, acknowledgement
  guards, per-item outcomes.
- **Doctor** – quarantine, counts, dangling parent/dependency references,
  warnings.
- **Write safety** – rejects hidden paths, settings directories, sync-conflict
  filenames, and excluded paths.

Result DTOs: `VaultSnapshot`, `QueryTasksResult` (`count`, `truncated`,
`next_offset`, `tasks`, `partial`), `CompleteTaskResult`,
`BulkOutcomeItem`, `BulkOperationResult`, `DoctorReport`, `LintIssue`.

### `TaskQueryEngine`

Stateless filtering and presentation helpers:

```kotlin
filterAndSort(tasks, filter, today)
buildKanban(tasks, projects, groupBy, projectFilter, includeCompleted, today)
summarizeProjects(tasks, projects, today)
summarizeTags(tasks, today)
summarizeContexts(tasks, today)
buildCalendarAgenda(tasks, startDate, endDate)
defaultComparator(todayStr)
```

Smart views: `TODAY` (open, due/scheduled today or earlier), `OVERDUE` (open,
due before today), `UPCOMING` (open, next 7 days), `INBOX` (open, no project,
no due, no scheduled), `ALL`.

Kanban groupings: status, project (with `__inbox__`), priority, tag (with
`__untagged__`), due date (`__overdue__`, `__today__`, `__tomorrow__`,
`__next7d__`, `__later__`, `__nodate__`).

The default sort is: open before terminal → overdue first → earliest
due/scheduled → higher priority → title.

### `VaultNoteService`

Note-level operations with block addressing and digest-based optimistic
concurrency:

```kotlin
createNote(title, content, folder, daily, dialect, today): String
readNote(relativePath): ReadNoteResult
patchNoteBlock(relativePath, blockId, op, newRaw, position, offset, secondId,
               expectedDigest, onConflict, baseBlock, dryRun): ReadNoteResult
updateNote(relativePath, content, expectedDigest, dialect, dryRun): ReadNoteResult
patchNoteFrontmatter(relativePath, key, value, remove, expectedDigest, dryRun)
moveNote(fromPath, toPath): Boolean
deleteNote(relativePath, confirmTitle): String   // returns trash path
listMeetingNotes(allTasks, series, fromDate, toDate, includeOpenItems, includeClosed)
```

- Block kinds: `heading`, `task`, `list`, `paragraph`.
- Stable block ids: `blk-<sha256("idx:rawLine").take(10)>`.
- Patch operations: `replace`, `insert`, `delete`, `split`, `merge`, `indent`,
  `outdent`.
- Conflicts: `file-changed-since-read`, `block-changed`, `block-gone`;
  `onConflict = "allow_untouched_block"` allows a rebase.
- Task blocks are protected from destructive patches (`task-block-protected`).
- Notes are limited to 5 MiB.
- `moveNote` rewrites wikilinks vault-wide; `deleteNote` moves to `.trash/`.

## Storage

```kotlin
interface VaultStorageAdapter {
    suspend fun listMarkdownFiles(): List<VaultFileEntry>
    suspend fun listFiles(relativeFolder: String = "", recursive: Boolean = true): List<VaultFileEntry>
    suspend fun readText(relativePath: String): String?
    suspend fun writeText(relativePath: String, content: String)
    suspend fun delete(relativePath: String): Boolean
    suspend fun move(fromRelativePath: String, toRelativePath: String): Boolean
}
```

`VaultFileEntry(relativePath, lastModifiedMillis, sizeBytes)`.

Ignored root directories: the vault editor's configuration folder, `.trash`, `.git`, `.omo`, `.typst`,
`.taskutil`, `Attachments`, `Templates`. Sync-conflict filenames and
`taskutil/Settings`/`TaskUtil/Settings` are also skipped during scanning.

`NioVaultStorageAdapter(vaultRoot: Path)` is the desktop implementation:
UTF-8 reads, atomic writes (temp file + `ATOMIC_MOVE`), and path-escape
protection that rejects anything resolving outside the vault root. Android uses
`SafVaultStorageAdapter` instead.

## Tests

| Test file | Coverage |
|---|---|
| `config/ConfigAndSpacesTest.kt` | Settings decode/round-trip with unknown keys, ARGB colors, vault init, generated files, quarantine, space tombstones |
| `parser/YamlAndInlineCodecTest.kt` | Legacy YAML round-trip with calendar keys and logbook, project/area parsing, emoji + bracket-field mutation, quick capture tokens, new-task defaults, time ranges |
| `query/QueryDslTest.kt` | Boolean logic, date ranges, accent folding, hierarchy, dependencies, typed props, error codes |
| `service/VaultTaskServiceTest.kt` | Scanning YAML/inline tasks and projects, editor-configuration-folder exclusion, recurring YAML and inline completion, kanban boards, calendar agenda, write-target rejection, space grouping |

Run them with `scripts/nix-gradle.sh :core:test`.
