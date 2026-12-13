# Query DSL

The TaskForge query language filters tasks in the CLI (`tasks query`), in the
MCP server (`query_tasks`), and in the Android app search. The implementation
lives in `core/src/main/kotlin/dev/taskforge/core/query/`
(`QueryParser.kt`, `QueryEvaluator.kt`, `QueryAst.kt`).

## Grammar

```text
expr    := or
or      := and ( "OR" and )*
and     := unary ( "AND"? unary )*        # adjacency is implicit AND
unary   := "NOT" unary | "(" expr ")" | term
term    := token ":" value
```

- `AND`, `OR`, `NOT` are case-insensitive.
- Adjacent terms are implicitly ANDed: `status:open due:today` equals
  `status:open AND due:today`.
- `OR` binds looser than `AND`.
- Values may be double-quoted with `\"` and `\\` escapes and may contain
  balanced parentheses.
- A bare word without `:` is rejected with `invalid-query`.

Examples:

```text
status:open due:<next7d priority:>=high
(status:open OR status:in_progress) NOT project:~archived
project:~lodz tag:work prop:effort>=3
```

## Recognized tokens

There are 47 tokens in `QueryParser.KNOWN_TOKENS`:

| Group | Tokens |
|---|---|
| Status and priority | `status`, `priority` |
| Dates | `due`, `overdue`, `scheduled`, `pending`, `start`, `created`, `completed`, `modified`, `cancelled`, `happens` |
| Times | `duetime`, `scheduledtime`, `starttime` |
| Metadata | `tag`, `context`, `project`, `text`, `desc`, `file`, `path` |
| Recurrence | `recurring`, `recurs`, `recurrence-interval`, `recurrence-basis`, `recurrence-weekday`, `recurrence-based-on-completion` |
| Hierarchy | `subtask`, `has-subtasks`, `parent-complete`, `parent-open`, `all-subtasks-complete`, `any-subtask-open` |
| Dependencies | `blocking`, `has-dependents`, `blocked`, `has-deps` |
| Other | `daily-note`, `oncompletion`, `source`, `prop`, `note-prop`, `id`, `stable_id`, `action-item`, `meeting` |

`note-*` tokens other than `note-prop` and all `event-*` tokens are rejected
with `usage-error`; unknown tokens are rejected with `invalid-query`.

## Token semantics

| Token | Meaning |
|---|---|
| `status` | `open` (non-terminal), `closed` (terminal), or a status alias. `!` negates. |
| `priority` | Exact alias, or `>=`, `<=`, `>`, `<` compared by sort rank. |
| `due` | Date expression on the due date. |
| `overdue` | Boolean. True when open and due before today (or on today when the dialect sets `overdue_on_due_date`). |
| `scheduled`, `start` | Date expression; also accepts `pending`. |
| `pending` | Boolean: scheduled or start date is today or earlier. |
| `created`, `modified`, `cancelled`, `happens` | Date expression; `happens` is the earliest of start, scheduled, due. |
| `completed` | Date expression matching the completion timestamp or any completed recurrence instance. |
| `duetime`, `scheduledtime`, `starttime` | Time comparison, e.g. `>09:00`. |
| `tag`, `context` | List matching (below). |
| `project` | List matching over all effective projects. |
| `text` | Title match: `=exact`, `^prefix`, `$suffix`, otherwise contains. `!` negates. |
| `desc` | Contains match on the description. |
| `file` | Basename without `.md` (a `/` in the value is rejected; use `path`). |
| `path` | Vault-relative path. |
| `recurring` | Boolean: task has a recurrence rule. |
| `recurs` | `daily`, `weekly`, `monthly`, or `yearly`. |
| `recurrence-interval` | Positive integer equal to the rule interval. |
| `recurrence-basis` | `due`, `scheduled`, or `start`. |
| `recurrence-weekday` | Boolean: rule has explicit weekdays. |
| `recurrence-based-on-completion` | Boolean. |
| `subtask` | Boolean: task has a parent. |
| `has-subtasks` | Boolean: task has children. |
| `parent-complete`, `parent-open` | Boolean over the parent's terminal state. |
| `all-subtasks-complete`, `any-subtask-open` | Boolean over children. |
| `blocking` | Boolean: at least one dependent is open. |
| `has-dependents` | Boolean: some task depends on this one. |
| `blocked` | Boolean: status is blocked or a dependency is open. |
| `has-deps` | Boolean: `dependsOn` is non-empty. |
| `daily-note` | `true`, `false`, `today`, or `!today`; matches `YYYY-MM-DD` note names. |
| `oncompletion` | `keep`, `delete`, or `archive`. |
| `source` | `inline`, `tasknotes`, or `yaml` (`tasknotes` and `yaml` both mean YAML file). |
| `prop`, `note-prop` | Typed property expression over task props / note frontmatter props. |
| `id`, `stable_id` | Exact or prefix match. `!` negates. |
| `action-item` | Boolean: task is linked to a meeting. |
| `meeting` | List matching over event, series, filename, and path. |

Boolean tokens accept only `true` or `false`; anything else is
`invalid-query`.

## Date expressions

Used by date tokens (`due:`, `scheduled:`, `created:`, ...):

| Expression | Meaning |
|---|---|
| `none`, `any` | No date / has a date |
| `today`, `tomorrow` | Exact day |
| `before-today`, `after-today` | Relative day |
| `pending` | Today or earlier (scheduled/start only) |
| `next7d`, `prev7d` | Relative to today (`<nextNd`, `<prevNd`) |
| `±Nd` | Exact offset from today, e.g. `+3d` |
| `A..B` | Inclusive range, each bound may use `±Nd` |
| `<=YYYY-MM-DD`, `>=YYYY-MM-DD`, `<YYYY-MM-DD`, `>YYYY-MM-DD` | Comparison |
| `YYYY-MM-DD` | Exact date |

`!` negates any date expression.

## List matching

Used by `tag:`, `context:`, `project:`, `meeting:`:

- `none` / `any`
- `~substring` (case- and accent-folded contains)
- `=exact`
- Otherwise exact match or hierarchical prefix (`work` matches `work/reports`)

Comparisons fold accents (`ł→l`, `ø→o`, `đ→d`, `ß→ss`, and removed combining
marks), so `project:~lodz` matches `Łódź Launch`. `!` negates.

## String patterns

Used by `text:`, `desc:`, `file:`, `path:`:

| Pattern | Meaning |
|---|---|
| `=exact` | Exact equality |
| `^prefix` | Starts with |
| `$suffix` | Ends with |
| `~contains` or plain text | Contains |
| `!...` | Negation |

## Property expressions

Used by `prop:` and `note-prop:`:

```text
prop:effort>=3
prop:platforms=any(android,ios)
prop:"due date"=2026-12-20
prop:flag=true
```

Operators: `=`, `!=`, `~`, `>`, `<`, `>=`, `<=`. Quoted keys are supported. A
bare key tests existence. Values may be `any(...)`, `all(...)`, or `none(...)`
lists; arrays match when any element matches. Numbers compare numerically,
other values lexicographically. `prop:x<next7d` and `prop:x>prev7d` are treated
as date expressions.

## Evaluation context

Queries are evaluated against a `TaskCorpusContext` built from the full task
list. It indexes tasks by id, stable id, and lowercased title, and builds child
and dependent maps, which enables hierarchy and dependency tokens
(`has-subtasks`, `blocking`, `blocked`, ...).
