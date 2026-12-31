const obsidian = require("obsidian");
const {
  Plugin,
  ItemView,
  FuzzySuggestModal,
  Menu,
  Modal,
  Notice,
  PluginSettingTab,
  Setting,
  TFile,
  normalizePath,
  setIcon,
} = obsidian;

const VIEW_TYPE_TASKUTIL = "taskutil-view";
const VIEW_TYPE_SIDEBAR = "taskutil-sidebar-view";

const DEFAULT_SETTINGS = {
  tasksFolder: "taskutil",
  archiveFolder: "taskutil/Archive",
  projectsFolder: "taskutil/Projects",
  includeLegacy: false,
  showCompleted: false,
  enableReminders: true,
};

const STATUS_OPTIONS = [
  { id: "open", label: "To Do" },
  { id: "in-progress", label: "In Progress" },
  { id: "planned", label: "Planned" },
  { id: "on-hold", label: "On Hold" },
  { id: "ready", label: "Ready" },
  { id: "blocked", label: "Blocked" },
  { id: "deferred", label: "Deferred" },
  { id: "someday", label: "Someday" },
  { id: "done", label: "Done" },
  { id: "cancelled", label: "Cancelled" },
];

const PRIORITY_OPTIONS = [
  { id: "highest", label: "Highest", rank: 5 },
  { id: "high", label: "High", rank: 4 },
  { id: "medium", label: "Medium", rank: 3 },
  { id: "low", label: "Low", rank: 2 },
  { id: "lowest", label: "Lowest", rank: 1 },
  { id: "none", label: "None", rank: 0 },
];

const KANBAN_COLUMNS = [
  { id: "open", label: "To Do", statuses: ["open", "ready", "someday"] },
  { id: "in-progress", label: "In Progress", statuses: ["in-progress"] },
  { id: "planned", label: "Planned", statuses: ["planned"] },
  { id: "on-hold", label: "On Hold / Blocked", statuses: ["on-hold", "blocked", "deferred"] },
  { id: "done", label: "Done", statuses: ["done", "cancelled"] },
];

function pad2(n) {
  return String(n).padStart(2, "0");
}

function formatLocalDate(d) {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

function formatLocalDateTime(d) {
  return `${formatLocalDate(d)}T${pad2(d.getHours())}:${pad2(d.getMinutes())}:00`;
}

function addDays(date, days) {
  const copy = new Date(date.getFullYear(), date.getMonth(), date.getDate());
  copy.setDate(copy.getDate() + days);
  return copy;
}

function normalizeStatus(raw) {
  if (!raw) return "open";
  const s = String(raw).trim().toLowerCase().replace(/_/g, "-");
  if (s === "todo" || s === "open") return "open";
  if (s === "doing" || s === "in-progress" || s === "inprogress") return "in-progress";
  if (s === "on-hold" || s === "onhold") return "on-hold";
  if (s === "planned") return "planned";
  if (s === "ready") return "ready";
  if (s === "blocked") return "blocked";
  if (s === "deferred") return "deferred";
  if (s === "someday") return "someday";
  if (s === "done" || s === "completed" || s === "complete") return "done";
  if (s === "cancelled" || s === "canceled") return "cancelled";
  return "open";
}

function isClosedStatus(status) {
  return status === "done" || status === "cancelled";
}

function normalizePriority(raw) {
  if (!raw) return "none";
  const p = String(raw).trim().toLowerCase();
  if (p === "highest" || p === "p1" || p === "1") return "highest";
  if (p === "high" || p === "p2" || p === "2") return "high";
  if (p === "medium" || p === "normal" || p === "p3" || p === "3") return "medium";
  if (p === "low" || p === "p4" || p === "4") return "low";
  if (p === "lowest" || p === "p5" || p === "5") return "lowest";
  return "none";
}

function priorityRank(priority) {
  const found = PRIORITY_OPTIONS.find((p) => p.id === priority);
  return found ? found.rank : 0;
}

function stripWikilink(val) {
  if (!val) return "";
  const s = String(val).trim();
  const m = s.match(/^\[\[([^\]|]+)(?:\|[^\]]*)?\]\]$/);
  return m ? m[1].trim() : s;
}

function extractDatePart(val) {
  if (!val) return "";
  const s = String(val).trim();
  const m = s.match(/^(\d{4}-\d{2}-\d{2})/);
  return m ? m[1] : "";
}

function extractTimePart(val) {
  if (!val) return "";
  const s = String(val).trim();
  const m = s.match(/^\d{4}-\d{2}-\d{2}[T ](\d{2}:\d{2})/);
  return m ? m[1] : "";
}

function extractReminderValue(fm) {
  if (!fm) return "";
  if (Array.isArray(fm.reminders) && fm.reminders.length > 0) {
    const first = fm.reminders[0];
    if (typeof first === "string") return first.trim();
    if (first && typeof first === "object") {
      return String(first.at || first.date || first.time || first.spec || "").trim();
    }
  }
  if (typeof fm.reminders === "string" && fm.reminders.trim()) {
    return fm.reminders.trim();
  }
  if (typeof fm.reminder === "string" && fm.reminder.trim()) {
    return fm.reminder.trim();
  }
  return "";
}

function generateTaskId() {
  const rand = Math.random().toString(36).slice(2, 10);
  const ts = Date.now().toString(36).slice(-4);
  return `t-${ts}${rand}`;
}

function sanitizeFileName(name) {
  return String(name || "Untitled task")
    .replace(/[\\/:*?"<>|#^\[\]]+/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 120) || "Untitled task";
}

function resolveDateToken(token, now = new Date()) {
  const t = token.trim().toLowerCase();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  if (t === "today") return formatLocalDate(today);
  if (t === "tomorrow" || t === "tmr") return formatLocalDate(addDays(today, 1));
  const plusMatch = t.match(/^\+(\d+)([dw])$/);
  if (plusMatch) {
    const n = parseInt(plusMatch[1], 10);
    const mult = plusMatch[2] === "w" ? 7 : 1;
    return formatLocalDate(addDays(today, n * mult));
  }
  const isoMatch = t.match(/^(\d{4}-\d{2}-\d{2})(?:[t ](\d{2}:\d{2}))?$/);
  if (isoMatch) {
    return isoMatch[2] ? `${isoMatch[1]}T${isoMatch[2]}` : isoMatch[1];
  }
  const relWithTime = t.match(/^(today|tomorrow|tmr|\+\d+[dw])[t ](\d{2}:\d{2})$/);
  if (relWithTime) {
    const base = resolveDateToken(relWithTime[1], now);
    return `${base}T${relWithTime[2]}`;
  }
  return "";
}

function parseQuickInput(raw, now = new Date()) {
  let text = String(raw || "").trim();
  let priority = "none";
  let due = "";
  let reminder = "";
  const tags = [];
  const projects = [];

  // Extract [[Project]] wikilinks
  text = text.replace(/\[\[([^\]|]+)(?:\|[^\]]*)?\]\]/g, (_, proj) => {
    const clean = proj.trim();
    if (clean && !projects.includes(clean)) projects.push(clean);
    return " ";
  });

  const tokens = text.split(/\s+/).filter(Boolean);
  const titleParts = [];

  for (const tok of tokens) {
    if (/^!(highest|high|medium|low|lowest|p[1-5])$/i.test(tok)) {
      priority = normalizePriority(tok.slice(1));
      continue;
    }
    if (tok.startsWith("@") && tok.length > 1) {
      const resolved = resolveDateToken(tok.slice(1), now);
      if (resolved) {
        due = resolved;
        continue;
      }
    }
    if (tok.startsWith("^") && tok.length > 1) {
      const spec = tok.slice(1);
      if (/^\d{2}:\d{2}$/.test(spec)) {
        const anchorDate = extractDatePart(due) || formatLocalDate(now);
        reminder = `${anchorDate}T${spec}`;
        continue;
      }
      const resolved = resolveDateToken(spec, now);
      if (resolved) {
        reminder = resolved.includes("T") ? resolved : `${resolved}T09:00`;
        continue;
      }
    }
    if (tok.startsWith("#") && tok.length > 1) {
      const cleanTag = tok.slice(1).replace(/,+$/, "");
      if (cleanTag && !tags.includes(cleanTag)) tags.push(cleanTag);
      continue;
    }
    titleParts.push(tok);
  }

  return {
    title: titleParts.join(" ").trim(),
    priority,
    due,
    reminder,
    tags,
    projects,
  };
}

function parseReminderMillis(reminderStr) {
  if (!reminderStr) return null;
  const s = String(reminderStr).trim();
  let match = s.match(/^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2}))?/);
  if (match) {
    const dt = new Date(
      Number(match[1]),
      Number(match[2]) - 1,
      Number(match[3]),
      Number(match[4]),
      Number(match[5]),
      Number(match[6] || "0")
    );
    return Number.isNaN(dt.getTime()) ? null : dt.getTime();
  }
  match = s.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  if (match) {
    const dt = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]), 9, 0, 0);
    return Number.isNaN(dt.getTime()) ? null : dt.getTime();
  }
  return null;
}

function computeNextRecurrenceDate(recurrenceStr, currentDateStr, now = new Date()) {
  const raw = String(recurrenceStr || "").replace(/^rrule:/i, "").trim();
  if (!raw) return "";
  let freq = "";
  let interval = 1;
  let weekdays = [];
  let basedOnCompletion = false;

  if (/freq=/i.test(raw)) {
    for (const part of raw.split(";")) {
      const [k, v] = part.split("=", 2);
      if (!k || !v) continue;
      const key = k.trim().toUpperCase();
      const val = v.trim().toUpperCase();
      if (key === "FREQ") freq = val;
      else if (key === "INTERVAL") interval = Math.max(1, parseInt(val, 10) || 1);
      else if (key === "BYDAY") {
        const dayMap = { MO: 1, TU: 2, WE: 3, TH: 4, FR: 5, SA: 6, SU: 0 };
        weekdays = val.split(",").map((d) => dayMap[d.trim().slice(0, 2)]).filter((n) => n !== undefined);
      }
    }
  } else {
    const norm = raw.toLowerCase();
    basedOnCompletion = norm.endsWith("when done");
    const stripped = norm.replace(/\s*when done$/, "").trim();
    if (stripped === "daily") freq = "DAILY";
    else if (stripped === "weekly") freq = "WEEKLY";
    else if (stripped === "monthly") freq = "MONTHLY";
    else if (stripped === "yearly" || stripped === "annually") freq = "YEARLY";
    else if (stripped === "every weekday") {
      freq = "WEEKLY";
      weekdays = [1, 2, 3, 4, 5];
    } else {
      const m = stripped.match(/^every\s+(?:(\d+)\s+)?(day|days|daily|week|weeks|weekly|month|months|monthly|year|years|yearly)/i);
      if (m) {
        interval = Math.max(1, parseInt(m[1] || "1", 10) || 1);
        const u = m[2].toLowerCase();
        if (u.startsWith("day") || u === "daily") freq = "DAILY";
        else if (u.startsWith("week") || u === "weekly") freq = "WEEKLY";
        else if (u.startsWith("month") || u === "monthly") freq = "MONTHLY";
        else if (u.startsWith("year") || u === "yearly") freq = "YEARLY";
      }
    }
  }
  if (!freq) return "";

  const base = (!basedOnCompletion && /^\d{4}-\d{2}-\d{2}$/.test(String(currentDateStr || "")))
    ? new Date(`${currentDateStr}T00:00:00`)
    : new Date(now.getFullYear(), now.getMonth(), now.getDate());

  if (freq === "WEEKLY" && weekdays.length > 0) {
    const curDay = base.getDay();
    const sorted = [...weekdays].sort((a, b) => ((a + 6) % 7) - ((b + 6) % 7));
    const curIdx = (curDay + 6) % 7;
    const nextSameWeek = sorted.find((d) => ((d + 6) % 7) > curIdx);
    if (nextSameWeek !== undefined) {
      return formatLocalDate(addDays(base, ((nextSameWeek + 6) % 7) - curIdx));
    }
    const firstIdx = (sorted[0] + 6) % 7;
    const delta = (interval - 1) * 7 + (7 - curIdx + firstIdx);
    return formatLocalDate(addDays(base, delta));
  }

  const next = new Date(base.getFullYear(), base.getMonth(), base.getDate());
  if (freq === "DAILY") next.setDate(next.getDate() + interval);
  else if (freq === "WEEKLY") next.setDate(next.getDate() + interval * 7);
  else if (freq === "MONTHLY") next.setMonth(next.getMonth() + interval);
  else if (freq === "YEARLY") next.setFullYear(next.getFullYear() + interval);
  return formatLocalDate(next);
}

function extractMarkdownBody(rawContent) {
  const s = String(rawContent || "");
  const m = s.match(/^---\r?\n[\s\S]*?\r?\n---(?:\r?\n|$)([\s\S]*)$/);
  return (m ? m[1] : s).trim();
}

function replaceMarkdownBody(rawContent, newBody) {
  const s = String(rawContent || "");
  const clean = String(newBody || "").trim();
  const m = s.match(/^(---\r?\n[\s\S]*?\r?\n---(?:\r?\n|$))[\s\S]*$/);
  if (!m) {
    return clean ? `${clean}\n` : "";
  }
  const fmBlock = m[1].endsWith("\n") ? m[1] : `${m[1]}\n`;
  return clean ? `${fmBlock}\n${clean}\n` : fmBlock;
}

class TaskStore {
  constructor(app, plugin) {
    this.app = app;
    this.plugin = plugin;
    this.tasks = [];
    this.projects = [];
    this.projectColorMap = new Map();
    this.projectIconMap = new Map();
  }

  get settings() {
    return this.plugin.settings;
  }

  isTaskFile(file, fm) {
    if (!fm || typeof fm !== "object") return false;
    const p = file.path;
    const tasksDir = normalizePath(this.settings.tasksFolder || "taskutil");
    const archiveDir = normalizePath(this.settings.archiveFolder || "taskutil/Archive");
    const projDir = normalizePath(this.settings.projectsFolder || "taskutil/Projects");
    const settingsDir = normalizePath(`${tasksDir}/Settings`);

    if (p.startsWith(`${settingsDir}/`) || p === settingsDir) return false;
    if (p.startsWith(`${archiveDir}/`)) return false;
    if (p.startsWith(`${projDir}/`) || p === projDir) return false;
    if (p.startsWith("Legacy/Archive/") || p.startsWith("BeautyTasks/Archive/")) return false;

    const typeVal = String(fm.type || "").toLowerCase();
    if (typeVal === "project" || typeVal === "area") return false;

    if (p.startsWith(`${tasksDir}/`)) {
      return fm.status !== undefined || typeVal === "task";
    }
    if (this.settings.includeLegacy && (p.startsWith("Legacy/Items/") || p.startsWith("BeautyTasks/Items/"))) {
      return typeVal === "task" || fm.status !== undefined;
    }
    return false;
  }

  isProjectFile(file, fm) {
    const p = file.path;
    const projDir = normalizePath(this.settings.projectsFolder || "taskutil/Projects");
    const inProjDir = p.startsWith(`${projDir}/`) ||
      (this.settings.includeLegacy && (p.startsWith("Legacy/Projects/") || p.startsWith("BeautyTasks/Projects/")));
    if (!inProjDir) return false;
    const typeVal = String(fm?.type || "").toLowerCase();
    return !typeVal || typeVal === "project" || typeVal === "area";
  }

  reload() {
    const files = this.app.vault.getMarkdownFiles();
    const tasks = [];
    const projects = [];
    const colorMap = new Map();
    const iconMap = new Map();

    for (const file of files) {
      const cache = this.app.metadataCache.getFileCache(file);
      const fm = cache?.frontmatter;

      if (this.isProjectFile(file, fm)) {
        const name = String(fm?.title || file.basename).trim();
        const color = fm?.color ? String(fm.color).trim() : "";
        const icon = fm?.icon ? String(fm.icon).trim() : "";
        const type = String(fm?.type || "project").toLowerCase();
        projects.push({
          file,
          path: file.path,
          id: fm?.id ? String(fm.id) : file.basename,
          name,
          color,
          icon,
          type,
          status: String(fm?.status || "active").toLowerCase(),
        });
        if (color) colorMap.set(name.toLowerCase(), color);
        if (icon) iconMap.set(name.toLowerCase(), icon);
        continue;
      }

      if (this.isTaskFile(file, fm)) {
        const isLegacy = file.path.startsWith("Legacy/") || file.path.startsWith("BeautyTasks/");
        const rawProjects = Array.isArray(fm.projects)
          ? fm.projects
          : fm.project
            ? [fm.project]
            : [];
        const projNames = rawProjects.map(stripWikilink).filter(Boolean);
        const rawTags = Array.isArray(fm.tags)
          ? fm.tags
          : typeof fm.tags === "string"
            ? fm.tags.split(",").map((s) => s.trim())
            : [];
        const tags = rawTags.map((t) => String(t).replace(/^#/, "").trim()).filter(Boolean);
        const rawContexts = Array.isArray(fm.contexts)
          ? fm.contexts
          : typeof fm.contexts === "string"
            ? fm.contexts.split(",").map((s) => s.trim())
            : [];
        const contexts = rawContexts.map((c) => String(c).replace(/^@/, "").trim()).filter(Boolean);

        const status = normalizeStatus(fm.status);
        const priority = normalizePriority(fm.priority);
        const due = fm.due ? String(fm.due).trim() : "";
        const scheduled = fm.scheduled ? String(fm.scheduled).trim() : "";
        const reminder = extractReminderValue(fm);
        const recurrence = fm.recurrence ? String(fm.recurrence).trim() : "";
        const parent = stripWikilink(fm.parent || "");
        const onCompletion = fm.onCompletion ? String(fm.onCompletion).trim() : "keep";

        tasks.push({
          file,
          path: file.path,
          isLegacy,
          id: fm.id ? String(fm.id) : file.basename,
          title: String(fm.title || file.basename).trim(),
          status,
          priority,
          due,
          dueDate: extractDatePart(due),
          dueTime: extractTimePart(due),
          scheduled,
          scheduledDate: extractDatePart(scheduled),
          reminder,
          recurrence,
          parent,
          onCompletion,
          projects: projNames,
          tags,
          contexts,
          description: fm.description ? String(fm.description) : "",
          created: String(fm.dateCreated || fm.created || ""),
          modified: String(fm.dateModified || fm.modified || ""),
          completedAt: String(fm.completedDate || fm.completed || ""),
          cancelledAt: String(fm.cancelledDate || fm.cancelled || ""),
          mtime: file.stat?.mtime || 0,
        });
      }
    }

    projects.sort((a, b) => a.name.localeCompare(b.name));
    this.tasks = tasks;
    this.projects = projects;
    this.projectColorMap = colorMap;
    this.projectIconMap = iconMap;
  }

  getProjectColor(name) {
    if (!name) return "";
    return this.projectColorMap.get(name.toLowerCase()) || "";
  }

  getProjectIcon(name) {
    if (!name) return "";
    return this.projectIconMap.get(name.toLowerCase()) || "";
  }

  getSubtasks(task) {
    if (!task) return [];
    const targets = new Set(
      [task.title, task.file?.basename].filter(Boolean).map((s) => String(s).trim().toLowerCase())
    );
    return this.tasks.filter(
      (t) => t.path !== task.path && t.parent && targets.has(t.parent.trim().toLowerCase())
    );
  }

  findParentTask(task) {
    if (!task?.parent) return null;
    const target = task.parent.trim().toLowerCase();
    if (!target) return null;
    return (
      this.tasks.find(
        (t) =>
          t.path !== task.path &&
          ((t.title && t.title.trim().toLowerCase() === target) ||
            (t.file?.basename && t.file.basename.trim().toLowerCase() === target))
      ) || null
    );
  }

  getAllTags() {
    const map = new Map();
    for (const t of this.tasks) {
      for (const tg of t.tags) {
        map.set(tg, (map.get(tg) || 0) + 1);
      }
    }
    return Array.from(map.entries()).sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]));
  }

  getAllContexts() {
    const map = new Map();
    for (const t of this.tasks) {
      for (const ctx of t.contexts || []) {
        map.set(ctx, (map.get(ctx) || 0) + 1);
      }
    }
    return Array.from(map.entries()).sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]));
  }

  getSpaceCounts() {
    const todayStr = formatLocalDate(new Date());
    const openTasks = this.tasks.filter((t) => !isClosedStatus(t.status));
    const counts = {
      inbox: openTasks.filter((t) => t.projects.length === 0).length,
      today: openTasks.filter((t) => {
        const d = t.dueDate || t.scheduledDate;
        return d && d <= todayStr;
      }).length,
      upcoming: openTasks.filter((t) => Boolean(t.dueDate || t.scheduledDate)).length,
      all: openTasks.length,
      completed: this.tasks.filter((t) => isClosedStatus(t.status)).length,
      projects: new Map(),
      tags: new Map(),
    };

    for (const t of openTasks) {
      for (const p of t.projects) {
        counts.projects.set(p, (counts.projects.get(p) || 0) + 1);
      }
      for (const tg of t.tags) {
        counts.tags.set(tg, (counts.tags.get(tg) || 0) + 1);
      }
    }
    return counts;
  }

  async ensureFolder(folderPath) {
    const clean = normalizePath(folderPath);
    if (!clean) return;
    const parts = clean.split("/");
    let current = "";
    for (const part of parts) {
      current = current ? `${current}/${part}` : part;
      if (!this.app.vault.getAbstractFileByPath(current)) {
        await this.app.vault.createFolder(current);
      }
    }
  }

  async createTask(data) {
    const folder = normalizePath(this.settings.tasksFolder || "taskutil");
    await this.ensureFolder(folder);

    const baseName = sanitizeFileName(data.title);
    let targetPath = normalizePath(`${folder}/${baseName}.md`);
    let counter = 2;
    while (this.app.vault.getAbstractFileByPath(targetPath)) {
      targetPath = normalizePath(`${folder}/${baseName} ${counter}.md`);
      counter++;
    }

    const now = formatLocalDateTime(new Date());
    const id = generateTaskId();
    const st = normalizeStatus(data.status || "open");
    const lines = [
      "---",
      `id: ${id}`,
      `title: ${JSON.stringify(data.title || baseName)}`,
      `status: ${st}`,
    ];
    if (data.priority && data.priority !== "none") {
      lines.push(`priority: ${normalizePriority(data.priority)}`);
    }
    if (data.due) lines.push(`due: ${data.due}`);
    if (data.scheduled) lines.push(`scheduled: ${data.scheduled}`);
    if (data.reminder) {
      lines.push("reminders:");
      lines.push(`  - ${JSON.stringify(data.reminder)}`);
    }
    if (data.recurrence) lines.push(`recurrence: ${JSON.stringify(data.recurrence)}`);
    if (data.parent) {
      lines.push(`parent: ${JSON.stringify(`[[${stripWikilink(data.parent)}]]`)}`);
    }
    if (data.onCompletion && data.onCompletion !== "keep") {
      lines.push(`onCompletion: ${data.onCompletion}`);
    }
    if (data.projects && data.projects.length > 0) {
      lines.push("projects:");
      for (const p of data.projects) {
        lines.push(`  - ${JSON.stringify(`[[${stripWikilink(p)}]]`)}`);
      }
    }
    if (data.tags && data.tags.length > 0) {
      lines.push("tags:");
      for (const t of data.tags) {
        lines.push(`  - ${JSON.stringify(t.replace(/^#/, ""))}`);
      }
    }
    if (data.contexts && data.contexts.length > 0) {
      lines.push("contexts:");
      for (const c of data.contexts) {
        lines.push(`  - ${JSON.stringify(c.replace(/^@/, ""))}`);
      }
    }
    lines.push(`dateCreated: ${now}`);
    lines.push(`dateModified: ${now}`);
    if (st === "done") lines.push(`completedDate: ${now}`);
    else if (st === "cancelled") lines.push(`cancelledDate: ${now}`);
    lines.push("---");
    lines.push("");
    if (data.notes && data.notes.trim()) {
      lines.push(data.notes.trim());
      lines.push("");
    }

    const created = await this.app.vault.create(targetPath, lines.join("\n"));
    this.reload();
    return created;
  }

  async updateTask(task, updates) {
    const now = formatLocalDateTime(new Date());
    await this.app.fileManager.processFrontMatter(task.file, (fm) => {
      if (updates.title !== undefined) fm.title = updates.title;
      if (updates.status !== undefined) {
        const nextStatus = normalizeStatus(updates.status);
        if (task.isLegacy) {
          fm.status = nextStatus === "open" ? "todo" : nextStatus === "in-progress" ? "in_progress" : nextStatus;
        } else {
          fm.status = nextStatus;
        }
        if (nextStatus === "done") {
          if (task.isLegacy) fm.completed = now;
          else fm.completedDate = now;
          delete fm.cancelledDate;
          delete fm.cancelled;
        } else if (nextStatus === "cancelled") {
          if (task.isLegacy) fm.cancelled = now;
          else fm.cancelledDate = now;
        } else {
          delete fm.completedDate;
          delete fm.completed;
          delete fm.cancelledDate;
          delete fm.cancelled;
        }
      }
      if (updates.priority !== undefined) {
        if (!updates.priority || updates.priority === "none") delete fm.priority;
        else fm.priority = normalizePriority(updates.priority);
      }
      if (updates.due !== undefined) {
        if (updates.due) fm.due = updates.due;
        else delete fm.due;
      }
      if (updates.scheduled !== undefined) {
        if (updates.scheduled) fm.scheduled = updates.scheduled;
        else delete fm.scheduled;
      }
      if (updates.completeInstances !== undefined) {
        fm.complete_instances = updates.completeInstances;
      }
      if (updates.reminder !== undefined) {
        if (updates.reminder) fm.reminders = [updates.reminder];
        else {
          delete fm.reminders;
          delete fm.reminder;
        }
      }
      if (updates.recurrence !== undefined) {
        if (updates.recurrence) fm.recurrence = updates.recurrence;
        else delete fm.recurrence;
      }
      if (updates.projects !== undefined) {
        const clean = updates.projects.map(stripWikilink).filter(Boolean);
        if (task.isLegacy) {
          if (clean.length > 0) fm.project = `[[${clean[0]}]]`;
          else delete fm.project;
        } else {
          if (clean.length > 0) fm.projects = clean.map((p) => `[[${p}]]`);
          else delete fm.projects;
        }
      }
      if (updates.tags !== undefined) {
        const cleanTags = updates.tags.map((t) => t.replace(/^#/, "").trim()).filter(Boolean);
        if (cleanTags.length > 0) fm.tags = cleanTags;
        else delete fm.tags;
      }
      if (updates.contexts !== undefined) {
        const cleanCtx = updates.contexts.map((c) => c.replace(/^@/, "").trim()).filter(Boolean);
        if (cleanCtx.length > 0) fm.contexts = cleanCtx;
        else delete fm.contexts;
      }
      if (updates.parent !== undefined) {
        const cleanParent = stripWikilink(updates.parent);
        if (cleanParent) fm.parent = `[[${cleanParent}]]`;
        else delete fm.parent;
      }
      if (updates.onCompletion !== undefined) {
        if (!updates.onCompletion || updates.onCompletion === "keep") delete fm.onCompletion;
        else fm.onCompletion = updates.onCompletion;
      }
      if (task.isLegacy) {
        if (updates.description !== undefined) {
          if (updates.description) fm.description = updates.description;
          else delete fm.description;
        }
        fm.modified = now;
      } else {
        if (updates.notes !== undefined) {
          delete fm.description;
        }
        fm.dateModified = now;
      }
    });
    if (!task.isLegacy && updates.notes !== undefined) {
      await this.app.vault.process(task.file, (raw) => replaceMarkdownBody(raw, updates.notes));
    }
    this.reload();
  }

  async toggleComplete(task) {
    const isCompleting = !isClosedStatus(task.status);
    if (isCompleting && task.recurrence) {
      const nextDueDate = computeNextRecurrenceDate(task.recurrence, task.dueDate || task.scheduledDate);
      if (nextDueDate) {
        const nextDue = task.dueTime ? `${nextDueDate}T${task.dueTime}` : nextDueDate;
        const todayStr = formatLocalDate(new Date());
        const cache = this.app.metadataCache.getFileCache(task.file);
        const existingInstances = Array.isArray(cache?.frontmatter?.complete_instances)
          ? [...cache.frontmatter.complete_instances]
          : [];
        if (!existingInstances.includes(todayStr)) existingInstances.push(todayStr);
        await this.updateTask(task, {
          status: "open",
          due: nextDue,
          completeInstances: existingInstances,
        });
        return;
      }
    }
    const nextStatus = isCompleting ? "done" : "open";
    await this.updateTask(task, { status: nextStatus });
    if (isCompleting) {
      if (task.onCompletion === "archive") {
        await this.archiveTask(task);
      } else if (task.onCompletion === "delete") {
        await this.deleteTask(task);
      }
    }
  }

  async archiveTask(task) {
    const targetFolder = task.isLegacy
      ? "Legacy/Archive"
      : normalizePath(this.settings.archiveFolder || "taskutil/Archive");
    await this.ensureFolder(targetFolder);
    let destPath = normalizePath(`${targetFolder}/${task.file.name}`);
    if (this.app.vault.getAbstractFileByPath(destPath)) {
      destPath = normalizePath(`${targetFolder}/${task.file.basename}-${Date.now()}.md`);
    }
    await this.app.fileManager.renameFile(task.file, destPath);
    this.reload();
  }

  async deleteTask(task) {
    await this.app.vault.trash(task.file, true);
    this.reload();
  }

  async createProject(name, color, icon) {
    const folder = normalizePath(this.settings.projectsFolder || "taskutil/Projects");
    await this.ensureFolder(folder);
    const cleanName = sanitizeFileName(name);
    const targetPath = normalizePath(`${folder}/${cleanName}.md`);
    if (this.app.vault.getAbstractFileByPath(targetPath)) {
      throw new Error(`Project "${cleanName}" already exists.`);
    }
    const today = formatLocalDate(new Date());
    const id = `p-${Date.now().toString(36).slice(-4)}${Math.random().toString(36).slice(2, 6)}`;
    const lines = [
      "---",
      "type: project",
      `id: ${id}`,
      "status: active",
      `created: ${today}`,
    ];
    if (color) lines.push(`color: ${JSON.stringify(color)}`);
    if (icon) lines.push(`icon: ${JSON.stringify(icon)}`);
    lines.push("---", "", `# ${name.trim()}`, "");
    await this.app.vault.create(targetPath, lines.join("\n"));
    this.reload();
  }

  async updateProjectSettings(name, { color, icon }) {
    const target = String(name || "").trim();
    if (!target) throw new Error("Project name is required.");
    const cleanColor = color ? String(color).trim() : "";
    const cleanIcon = icon ? String(icon).trim() : "";
    const existing = this.projects.find((p) => p.name.toLowerCase() === target.toLowerCase());
    if (!existing) {
      await this.createProject(target, cleanColor, cleanIcon);
      return;
    }
    await this.app.fileManager.processFrontMatter(existing.file, (fm) => {
      if (cleanColor) fm.color = cleanColor;
      else delete fm.color;
      if (cleanIcon) fm.icon = cleanIcon;
      else delete fm.icon;
    });
    this.reload();
  }
}

const RECURRENCE_PRESETS = [
  { rrule: "", label: "None" },
  { rrule: "FREQ=DAILY", label: "Daily" },
  { rrule: "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", label: "Weekdays" },
  { rrule: "FREQ=WEEKLY", label: "Weekly" },
  { rrule: "FREQ=MONTHLY", label: "Monthly" },
  { rrule: "FREQ=YEARLY", label: "Yearly" },
];

class TaskEditorModal extends Modal {
  constructor(app, store, task, initialDefaults, onSaved) {
    super(app);
    this.store = store;
    this.task = task;
    this.initialDefaults = initialDefaults || {};
    this.onSaved = onSaved;
  }

  autoResizeTextarea(el) {
    if (!el) return;
    el.style.height = "auto";
    el.style.height = `${Math.min(Math.max(el.scrollHeight, 28), 180)}px`;
  }

  addChip(bar, opts) {
    const btn = bar.createEl("button", {
      cls: `taskutil-opt-chip ${opts.isSet ? "is-set" : ""} ${opts.isOpen ? "is-open" : ""}`,
      attr: { type: "button", title: opts.tooltip || opts.label },
    });
    const ic = btn.createSpan({ cls: "taskutil-chip-ic" });
    setIcon(ic, opts.icon);
    if (opts.dotColor) {
      ic.style.color = opts.dotColor;
    }
    btn.createSpan({ text: opts.label, cls: "taskutil-chip-lbl" });
    if (opts.onClear) {
      const x = btn.createSpan({ text: "×", cls: "taskutil-chip-clear", attr: { title: "Clear" } });
      x.addEventListener("click", (e) => {
        e.stopPropagation();
        opts.onClear();
      });
    }
    btn.addEventListener("click", (e) => opts.onClick(e, btn));
    return btn;
  }

  onOpen() {
    const { contentEl, modalEl } = this;
    contentEl.empty();
    modalEl.addClass("taskutil-editor-shell");
    contentEl.addClass("taskutil-editor-modal");

    const isEdit = Boolean(this.task);
    const initialSubtasks = isEdit ? this.store.getSubtasks(this.task) : [];

    const state = {
      title: this.task?.title || this.initialDefaults.title || "",
      status: this.task?.status || this.initialDefaults.status || "open",
      priority: this.task?.priority || this.initialDefaults.priority || "none",
      dueDate: this.task?.dueDate || extractDatePart(this.initialDefaults.due) || "",
      dueTime: this.task?.dueTime || extractTimePart(this.initialDefaults.due) || "",
      scheduledDate: this.task?.scheduledDate || "",
      scheduledTime: extractTimePart(this.task?.scheduled || "") || "",
      reminderDate: extractDatePart(this.task?.reminder || this.initialDefaults.reminder) || "",
      reminderTime: extractTimePart(this.task?.reminder || this.initialDefaults.reminder) || "",
      project: this.task?.projects?.[0] || this.initialDefaults.project || "",
      extraProjects: (this.task?.projects || []).slice(1),
      tags: [...(this.task?.tags || this.initialDefaults.tags || [])],
      contexts: [...(this.task?.contexts || this.initialDefaults.contexts || [])],
      recurrence: this.task?.recurrence || "",
      parent: this.task?.parent || this.initialDefaults.parent || "",
      onCompletion: this.task?.onCompletion || "keep",
      notes: this.task?.description || "",
      notesDirty: false,
      activeTray: null,
      subtasksOpen: initialSubtasks.length > 0,
      pendingSubtasks: [],
    };

    // Top bar: parent crumb / file path on left, icon actions on right
    const topBar = contentEl.createDiv({ cls: "taskutil-editor-topbar" });
    const metaLeft = topBar.createDiv({ cls: "taskutil-editor-meta-left" });
    const topActions = topBar.createDiv({ cls: "taskutil-editor-top-actions" });

    const renderTopMeta = () => {
      metaLeft.empty();
      if (state.parent) {
        const crumb = metaLeft.createDiv({
          cls: "taskutil-parent-crumb",
          attr: { title: `Open parent: ${state.parent}` },
        });
        const pic = crumb.createSpan({ cls: "taskutil-btn-icon" });
        setIcon(pic, "corner-down-right");
        crumb.createSpan({ text: state.parent });
        crumb.addEventListener("click", () => {
          const parentTask = this.store.tasks.find(
            (t) =>
              t.title.toLowerCase() === state.parent.toLowerCase() ||
              t.file.basename.toLowerCase() === state.parent.toLowerCase()
          );
          if (parentTask) {
            this.close();
            new TaskEditorModal(this.app, this.store, parentTask, null, this.onSaved).open();
          }
        });
      } else if (isEdit) {
        metaLeft.createSpan({ text: this.task.path, cls: "taskutil-editor-path" });
      } else {
        metaLeft.createSpan({ text: "New Task", cls: "taskutil-editor-path" });
      }
    };
    renderTopMeta();

    if (isEdit) {
      const openBtn = topActions.createEl("button", {
        cls: "taskutil-icon-btn",
        attr: { type: "button", title: "Open Note" },
      });
      setIcon(openBtn, "file-text");
      openBtn.addEventListener("click", () => {
        this.close();
        this.app.workspace.getLeaf(false).openFile(this.task.file);
      });

      const archBtn = topActions.createEl("button", {
        cls: "taskutil-icon-btn",
        attr: { type: "button", title: "Archive Task" },
      });
      setIcon(archBtn, "archive");
      archBtn.addEventListener("click", async () => {
        await this.store.archiveTask(this.task);
        new Notice(`Archived "${this.task.title}"`);
        this.close();
        if (this.onSaved) this.onSaved();
      });

      const delBtn = topActions.createEl("button", {
        cls: "taskutil-icon-btn is-danger",
        attr: { type: "button", title: "Delete Task" },
      });
      setIcon(delBtn, "trash-2");
      delBtn.addEventListener("click", async () => {
        await this.store.deleteTask(this.task);
        new Notice(`Deleted "${this.task.title}"`);
        this.close();
        if (this.onSaved) this.onSaved();
      });
    }

    // Borderless Title & auto-growing Description
    const titleInput = contentEl.createEl("input", {
      type: "text",
      placeholder: "Task title...",
      cls: "taskutil-editor-title",
      value: state.title,
    });
    titleInput.addEventListener("input", (e) => {
      state.title = e.target.value;
    });
    setTimeout(() => titleInput.focus(), 20);

    const descEl = contentEl.createEl("textarea", {
      placeholder: "Description or notes...",
      cls: "taskutil-editor-desc",
    });
    descEl.value = state.notes;
    setTimeout(() => this.autoResizeTextarea(descEl), 0);
    descEl.addEventListener("input", (e) => {
      state.notes = e.target.value;
      state.notesDirty = true;
      this.autoResizeTextarea(descEl);
    });

    if (isEdit && !this.task.isLegacy) {
      this.app.vault.cachedRead(this.task.file).then((raw) => {
        if (state.notesDirty) return;
        const body = extractMarkdownBody(raw);
        if (body) {
          state.notes = body;
          descEl.value = body;
          this.autoResizeTextarea(descEl);
        }
      });
    }

    // Interactive regions (Chips, Option Tray, Subtasks)
    const chipsBar = contentEl.createDiv({ cls: "taskutil-chips-bar" });
    const trayContainer = contentEl.createDiv();
    const subtasksContainer = contentEl.createDiv();

    const saveTask = async () => {
      const title = state.title.trim();
      if (!title) {
        new Notice("Task title is required.");
        titleInput.focus();
        return;
      }
      const due = state.dueDate
        ? state.dueTime
          ? `${state.dueDate}T${state.dueTime}`
          : state.dueDate
        : "";
      const reminder =
        state.reminderDate || state.reminderTime
          ? `${state.reminderDate || state.dueDate || formatLocalDate(new Date())}T${state.reminderTime || "09:00"}`
          : "";
      const scheduled = state.scheduledDate
        ? state.scheduledTime
          ? `${state.scheduledDate}T${state.scheduledTime}`
          : state.scheduledDate
        : "";
      const projects = Array.from(new Set([state.project, ...(state.extraProjects || [])].filter(Boolean)));

      if (isEdit) {
        const updates = {
          title,
          status: state.status,
          priority: state.priority,
          due,
          scheduled,
          reminder,
          recurrence: state.recurrence.trim(),
          projects,
          tags: state.tags,
          contexts: state.contexts,
          parent: state.parent,
          onCompletion: state.onCompletion,
          description: state.notes,
        };
        if (state.notesDirty) {
          updates.notes = state.notes;
        }
        await this.store.updateTask(this.task, updates);
        new Notice(`Updated "${title}"`);
      } else {
        await this.store.createTask({
          title,
          status: state.status,
          priority: state.priority,
          due,
          scheduled: state.scheduledDate,
          reminder,
          recurrence: state.recurrence.trim(),
          projects,
          tags: state.tags,
          contexts: state.contexts,
          parent: state.parent,
          onCompletion: state.onCompletion,
          notes: state.notes,
        });
        for (const subTitle of state.pendingSubtasks) {
          await this.store.createTask({
            title: subTitle,
            projects,
            parent: title,
          });
        }
        new Notice(`Created "${title}"`);
      }
      this.close();
      if (this.onSaved) this.onSaved();
    };

    const renderTray = () => {
      trayContainer.empty();
      if (!state.activeTray) return;
      const tray = trayContainer.createDiv({ cls: "taskutil-option-tray" });

      if (state.activeTray === "due") {
        const presets = tray.createDiv({ cls: "taskutil-tray-row" });
        presets.createSpan({ text: "Quick", cls: "taskutil-tray-label" });
        const todayStr = formatLocalDate(new Date());
        const tmrStr = formatLocalDate(addDays(new Date(), 1));
        const nextWkStr = formatLocalDate(addDays(new Date(), 7));
        for (const p of [
          { label: "Today", date: todayStr },
          { label: "Tomorrow", date: tmrStr },
          { label: "+7 days", date: nextWkStr },
        ]) {
          const b = presets.createEl("button", { text: p.label, cls: "taskutil-preset-btn", attr: { type: "button" } });
          b.addEventListener("click", () => {
            state.dueDate = p.date;
            renderInteractive();
          });
        }
        const clr = presets.createEl("button", { text: "Clear", cls: "taskutil-preset-btn", attr: { type: "button" } });
        clr.addEventListener("click", () => {
          state.dueDate = "";
          state.dueTime = "";
          state.activeTray = null;
          renderInteractive();
        });

        const inputs = tray.createDiv({ cls: "taskutil-tray-row" });
        inputs.createSpan({ text: "Due", cls: "taskutil-tray-label" });
        const dIn = inputs.createEl("input", { type: "date", cls: "taskutil-tray-input", value: state.dueDate });
        dIn.addEventListener("change", (e) => {
          state.dueDate = e.target.value;
          renderChips();
        });
        const tIn = inputs.createEl("input", { type: "time", cls: "taskutil-tray-input", value: state.dueTime });
        tIn.addEventListener("change", (e) => {
          state.dueTime = e.target.value;
          renderChips();
        });
      } else if (state.activeTray === "scheduled") {
        const presets = tray.createDiv({ cls: "taskutil-tray-row" });
        presets.createSpan({ text: "Quick", cls: "taskutil-tray-label" });
        const todayStr = formatLocalDate(new Date());
        const tmrStr = formatLocalDate(addDays(new Date(), 1));
        const nextWkStr = formatLocalDate(addDays(new Date(), 7));
        for (const p of [
          { label: "Today", date: todayStr },
          { label: "Tomorrow", date: tmrStr },
          { label: "+7 days", date: nextWkStr },
        ]) {
          const b = presets.createEl("button", { text: p.label, cls: "taskutil-preset-btn", attr: { type: "button" } });
          b.addEventListener("click", () => {
            state.scheduledDate = p.date;
            renderInteractive();
          });
        }
        const clr = presets.createEl("button", { text: "Clear", cls: "taskutil-preset-btn", attr: { type: "button" } });
        clr.addEventListener("click", () => {
          state.scheduledDate = "";
          state.activeTray = null;
          renderInteractive();
        });

        const inputs = tray.createDiv({ cls: "taskutil-tray-row" });
        inputs.createSpan({ text: "Scheduled", cls: "taskutil-tray-label" });
        const sIn = inputs.createEl("input", { type: "date", cls: "taskutil-tray-input", value: state.scheduledDate });
        sIn.addEventListener("change", (e) => {
          state.scheduledDate = e.target.value;
          renderChips();
        });
      } else if (state.activeTray === "reminder") {
        const presets = tray.createDiv({ cls: "taskutil-tray-row" });
        presets.createSpan({ text: "Quick", cls: "taskutil-tray-label" });
        const now = new Date();
        const in1h = new Date(now.getTime() + 60 * 60 * 1000);
        const remPresets = [
          { label: "In 1h", date: formatLocalDate(in1h), time: `${pad2(in1h.getHours())}:${pad2(in1h.getMinutes())}` },
          { label: "Today 18:00", date: formatLocalDate(now), time: "18:00" },
          { label: "Tomorrow 09:00", date: formatLocalDate(addDays(now, 1)), time: "09:00" },
        ];
        if (state.dueDate) {
          remPresets.push({ label: "At Due 09:00", date: state.dueDate, time: state.dueTime || "09:00" });
        }
        for (const p of remPresets) {
          const b = presets.createEl("button", { text: p.label, cls: "taskutil-preset-btn", attr: { type: "button" } });
          b.addEventListener("click", () => {
            state.reminderDate = p.date;
            state.reminderTime = p.time;
            renderInteractive();
          });
        }
        const clr = presets.createEl("button", { text: "Clear", cls: "taskutil-preset-btn", attr: { type: "button" } });
        clr.addEventListener("click", () => {
          state.reminderDate = "";
          state.reminderTime = "";
          state.activeTray = null;
          renderInteractive();
        });

        const inputs = tray.createDiv({ cls: "taskutil-tray-row" });
        inputs.createSpan({ text: "Reminder", cls: "taskutil-tray-label" });
        const rdIn = inputs.createEl("input", { type: "date", cls: "taskutil-tray-input", value: state.reminderDate });
        rdIn.addEventListener("change", (e) => {
          state.reminderDate = e.target.value;
          renderChips();
        });
        const rtIn = inputs.createEl("input", { type: "time", cls: "taskutil-tray-input", value: state.reminderTime });
        rtIn.addEventListener("change", (e) => {
          state.reminderTime = e.target.value;
          renderChips();
        });
      } else if (state.activeTray === "recurrence") {
        const row = tray.createDiv({ cls: "taskutil-tray-row" });
        row.createSpan({ text: "RRULE", cls: "taskutil-tray-label" });
        const rIn = row.createEl("input", {
          type: "text",
          cls: "taskutil-tray-input",
          placeholder: "e.g. FREQ=WEEKLY;INTERVAL=2",
          value: state.recurrence,
        });
        rIn.style.flex = "1";
        rIn.addEventListener("input", (e) => {
          state.recurrence = e.target.value;
          renderChips();
        });
      } else if (state.activeTray === "tags") {
        // Active tags & contexts
        if (state.tags.length > 0 || state.contexts.length > 0) {
          const activeRow = tray.createDiv({ cls: "taskutil-tray-chips" });
          for (const tg of state.tags) {
            const pill = activeRow.createSpan({ cls: "taskutil-tag-edit-pill" });
            pill.createSpan({ text: `#${tg}` });
            const rm = pill.createEl("button", { text: "×", attr: { type: "button" } });
            rm.addEventListener("click", () => {
              state.tags = state.tags.filter((x) => x !== tg);
              renderInteractive();
            });
          }
          for (const cx of state.contexts) {
            const pill = activeRow.createSpan({ cls: "taskutil-tag-edit-pill" });
            pill.createSpan({ text: `@${cx}` });
            const rm = pill.createEl("button", { text: "×", attr: { type: "button" } });
            rm.addEventListener("click", () => {
              state.contexts = state.contexts.filter((x) => x !== cx);
              renderInteractive();
            });
          }
        }

        const addRow = tray.createDiv({ cls: "taskutil-tray-row" });
        addRow.createSpan({ text: "Add", cls: "taskutil-tray-label" });
        const tagIn = addRow.createEl("input", {
          type: "text",
          cls: "taskutil-tray-input",
          placeholder: "#tag or @context (Enter)",
        });
        tagIn.style.flex = "1";
        const commitTagInput = () => {
          const val = tagIn.value.trim();
          if (!val) return;
          for (const part of val.split(/[,\s]+/).filter(Boolean)) {
            if (part.startsWith("@")) {
              const c = part.slice(1).trim();
              if (c && !state.contexts.includes(c)) state.contexts.push(c);
            } else {
              const t = part.replace(/^#/, "").trim();
              if (t && !state.tags.includes(t)) state.tags.push(t);
            }
          }
          tagIn.value = "";
          renderInteractive();
        };
        tagIn.addEventListener("keydown", (e) => {
          if (e.key === "Enter") {
            e.preventDefault();
            commitTagInput();
          }
        });
        const addTagBtn = addRow.createEl("button", { text: "Add", cls: "taskutil-preset-btn", attr: { type: "button" } });
        addTagBtn.addEventListener("click", commitTagInput);

        const existingTags = this.store
          .getAllTags()
          .filter(([name]) => !state.tags.includes(name))
          .slice(0, 8);
        const existingCtxs = this.store
          .getAllContexts()
          .filter(([name]) => !state.contexts.includes(name))
          .slice(0, 6);
        if (existingTags.length > 0 || existingCtxs.length > 0) {
          const sugRow = tray.createDiv({ cls: "taskutil-tray-chips" });
          for (const [name] of existingTags) {
            const b = sugRow.createEl("button", {
              text: `+ #${name}`,
              cls: "taskutil-suggest-pill",
              attr: { type: "button" },
            });
            b.addEventListener("click", () => {
              state.tags.push(name);
              renderInteractive();
            });
          }
          for (const [name] of existingCtxs) {
            const b = sugRow.createEl("button", {
              text: `+ @${name}`,
              cls: "taskutil-suggest-pill",
              attr: { type: "button" },
            });
            b.addEventListener("click", () => {
              state.contexts.push(name);
              renderInteractive();
            });
          }
        }
      }
    };

    const renderChips = () => {
      chipsBar.empty();
      const statusObj = STATUS_OPTIONS.find((s) => s.id === state.status) || STATUS_OPTIONS[0];
      this.addChip(chipsBar, {
        icon: isClosedStatus(state.status) ? "check-circle-2" : "circle",
        label: statusObj.label,
        isSet: state.status !== "open",
        tooltip: "Status",
        onClick: (e) => {
          const menu = new Menu();
          for (const opt of STATUS_OPTIONS) {
            menu.addItem((item) =>
              item
                .setTitle(opt.label)
                .setChecked(state.status === opt.id)
                .onClick(() => {
                  state.status = opt.id;
                  renderChips();
                })
            );
          }
          menu.showAtMouseEvent(e);
        },
      });

      const prioObj = PRIORITY_OPTIONS.find((p) => p.id === state.priority) || PRIORITY_OPTIONS[5];
      this.addChip(chipsBar, {
        icon: "flag",
        label: state.priority === "none" ? "Priority" : prioObj.label,
        isSet: state.priority !== "none",
        tooltip: "Priority",
        onClear: state.priority !== "none" ? () => {
          state.priority = "none";
          renderChips();
        } : null,
        onClick: (e) => {
          const menu = new Menu();
          for (const opt of PRIORITY_OPTIONS) {
            menu.addItem((item) =>
              item
                .setTitle(opt.label)
                .setChecked(state.priority === opt.id)
                .onClick(() => {
                  state.priority = opt.id;
                  renderChips();
                })
            );
          }
          menu.showAtMouseEvent(e);
        },
      });

      this.addChip(chipsBar, {
        icon: "folder",
        label: state.project || "Project",
        isSet: Boolean(state.project),
        dotColor: state.project ? this.store.getProjectColor(state.project) : "",
        tooltip: "Project",
        onClear: state.project ? () => {
          state.project = "";
          renderChips();
        } : null,
        onClick: (e) => {
          const menu = new Menu();
          menu.addItem((item) =>
            item
              .setTitle("Inbox (No Project)")
              .setChecked(!state.project)
              .onClick(() => {
                state.project = "";
                renderChips();
              })
          );
          menu.addSeparator();
          for (const p of this.store.projects) {
            menu.addItem((item) =>
              item
                .setTitle(p.name)
                .setChecked(state.project === p.name)
                .onClick(() => {
                  state.project = p.name;
                  renderChips();
                })
            );
          }
          menu.addSeparator();
          menu.addItem((item) =>
            item.setTitle("+ New Project...").onClick(() => {
              new NewProjectModal(this.app, this.store, (createdName) => {
                if (createdName) state.project = createdName;
                renderChips();
              }).open();
            })
          );
          menu.showAtMouseEvent(e);
        },
      });

      const dueLabel = state.dueDate
        ? state.dueTime
          ? `${state.dueDate} ${state.dueTime}`
          : state.dueDate
        : "Due";
      this.addChip(chipsBar, {
        icon: "calendar",
        label: dueLabel,
        isSet: Boolean(state.dueDate),
        isOpen: state.activeTray === "due",
        tooltip: "Due date & time",
        onClear: state.dueDate ? () => {
          state.dueDate = "";
          state.dueTime = "";
          if (state.activeTray === "due") state.activeTray = null;
          renderInteractive();
        } : null,
        onClick: () => {
          state.activeTray = state.activeTray === "due" ? null : "due";
          renderInteractive();
        },
      });

      this.addChip(chipsBar, {
        icon: "calendar-clock",
        label: state.scheduledDate || "Scheduled",
        isSet: Boolean(state.scheduledDate),
        isOpen: state.activeTray === "scheduled",
        tooltip: "Scheduled date",
        onClear: state.scheduledDate ? () => {
          state.scheduledDate = "";
          if (state.activeTray === "scheduled") state.activeTray = null;
          renderInteractive();
        } : null,
        onClick: () => {
          state.activeTray = state.activeTray === "scheduled" ? null : "scheduled";
          renderInteractive();
        },
      });

      const remLabel =
        state.reminderDate || state.reminderTime
          ? `${state.reminderDate || "Today"} ${state.reminderTime || "09:00"}`
          : "Reminder";
      this.addChip(chipsBar, {
        icon: "bell",
        label: remLabel,
        isSet: Boolean(state.reminderDate || state.reminderTime),
        isOpen: state.activeTray === "reminder",
        tooltip: "Reminder",
        onClear: state.reminderDate || state.reminderTime ? () => {
          state.reminderDate = "";
          state.reminderTime = "";
          if (state.activeTray === "reminder") state.activeTray = null;
          renderInteractive();
        } : null,
        onClick: () => {
          state.activeTray = state.activeTray === "reminder" ? null : "reminder";
          renderInteractive();
        },
      });

      const presetMatch = RECURRENCE_PRESETS.find(
        (r) => r.rrule && r.rrule.toLowerCase() === state.recurrence.trim().toLowerCase()
      );
      const repeatLabel = state.recurrence
        ? presetMatch
          ? presetMatch.label
          : state.recurrence
        : "Repeat";
      this.addChip(chipsBar, {
        icon: "repeat",
        label: repeatLabel,
        isSet: Boolean(state.recurrence),
        isOpen: state.activeTray === "recurrence",
        tooltip: "Recurrence",
        onClear: state.recurrence ? () => {
          state.recurrence = "";
          if (state.activeTray === "recurrence") state.activeTray = null;
          renderInteractive();
        } : null,
        onClick: (e) => {
          const menu = new Menu();
          for (const preset of RECURRENCE_PRESETS) {
            menu.addItem((item) =>
              item
                .setTitle(preset.label)
                .setChecked(state.recurrence.trim().toLowerCase() === preset.rrule.toLowerCase())
                .onClick(() => {
                  state.recurrence = preset.rrule;
                  if (state.activeTray === "recurrence") state.activeTray = null;
                  renderInteractive();
                })
            );
          }
          menu.addSeparator();
          menu.addItem((item) =>
            item.setTitle("Custom RRULE...").onClick(() => {
              state.activeTray = "recurrence";
              renderInteractive();
            })
          );
          menu.showAtMouseEvent(e);
        },
      });

      const orgCount = state.tags.length + state.contexts.length;
      const orgLabel =
        orgCount > 0
          ? [...state.tags.map((t) => `#${t}`), ...state.contexts.map((c) => `@${c}`)].join(" ")
          : "Tags & @";
      this.addChip(chipsBar, {
        icon: "tag",
        label: orgLabel,
        isSet: orgCount > 0,
        isOpen: state.activeTray === "tags",
        tooltip: "Tags & @Contexts",
        onClick: () => {
          state.activeTray = state.activeTray === "tags" ? null : "tags";
          renderInteractive();
        },
      });

      this.addChip(chipsBar, {
        icon: "git-branch",
        label: state.parent || "Parent",
        isSet: Boolean(state.parent),
        tooltip: "Parent task",
        onClear: state.parent ? () => {
          state.parent = "";
          renderTopMeta();
          renderChips();
        } : null,
        onClick: (e) => {
          const menu = new Menu();
          menu.addItem((item) =>
            item
              .setTitle("No Parent")
              .setChecked(!state.parent)
              .onClick(() => {
                state.parent = "";
                renderTopMeta();
                renderChips();
              })
          );
          menu.addSeparator();
          const candidates = this.store.tasks
            .filter(
              (t) =>
                !isClosedStatus(t.status) &&
                (!this.task || t.path !== this.task.path)
            )
            .slice(0, 25);
          for (const cand of candidates) {
            menu.addItem((item) =>
              item
                .setTitle(cand.title)
                .setChecked(state.parent.toLowerCase() === cand.title.toLowerCase())
                .onClick(() => {
                  state.parent = cand.title;
                  renderTopMeta();
                  renderChips();
                })
            );
          }
          menu.showAtMouseEvent(e);
        },
      });
    };

    const renderSubtasks = () => {
      subtasksContainer.empty();
      const sec = subtasksContainer.createDiv({ cls: "taskutil-subtasks-sec" });
      const liveSubtasks = isEdit ? this.store.getSubtasks(this.task) : [];
      const totalCount = isEdit ? liveSubtasks.length : state.pendingSubtasks.length;
      const doneCount = isEdit ? liveSubtasks.filter((t) => isClosedStatus(t.status)).length : 0;

      const head = sec.createDiv({ cls: "taskutil-sec-head" });
      const toggleBtn = head.createEl("button", {
        cls: "taskutil-sec-toggle",
        attr: { type: "button" },
      });
      const caret = toggleBtn.createSpan({ cls: "taskutil-btn-icon" });
      setIcon(caret, state.subtasksOpen ? "chevron-down" : "chevron-right");
      toggleBtn.createSpan({ text: "Subtasks" });
      if (totalCount > 0) {
        toggleBtn.createSpan({
          text: isEdit ? `${doneCount}/${totalCount}` : `${totalCount}`,
          cls: "taskutil-sec-count",
        });
      }
      toggleBtn.addEventListener("click", () => {
        state.subtasksOpen = !state.subtasksOpen;
        renderSubtasks();
      });

      if (!state.subtasksOpen) return;

      const list = sec.createDiv({ cls: "taskutil-st-list" });
      if (isEdit) {
        for (const sub of liveSubtasks) {
          const closed = isClosedStatus(sub.status);
          const row = list.createDiv({ cls: `taskutil-st-row ${closed ? "is-done" : ""}` });
          const chk = row.createEl("button", {
            cls: `taskutil-check prio-${sub.priority} ${closed ? "is-checked" : ""}`,
            attr: { type: "button" },
          });
          if (closed) setIcon(chk, "check");
          chk.addEventListener("click", async () => {
            await this.store.toggleComplete(sub);
            renderSubtasks();
            if (this.onSaved) this.onSaved();
          });

          const titleEl = row.createSpan({ text: sub.title, cls: "taskutil-st-title" });
          titleEl.addEventListener("click", () => {
            this.close();
            new TaskEditorModal(this.app, this.store, sub, null, this.onSaved).open();
          });

          const unlinkBtn = row.createEl("button", {
            cls: "taskutil-icon-btn",
            attr: { type: "button", title: "Remove from parent" },
          });
          setIcon(unlinkBtn, "x");
          unlinkBtn.addEventListener("click", async () => {
            await this.store.updateTask(sub, { parent: "" });
            renderSubtasks();
            if (this.onSaved) this.onSaved();
          });
        }
      } else {
        state.pendingSubtasks.forEach((subTitle, idx) => {
          const row = list.createDiv({ cls: "taskutil-st-row" });
          row.createSpan({ text: "•", cls: "taskutil-nav-icon" });
          row.createSpan({ text: subTitle, cls: "taskutil-st-title" });
          const rmBtn = row.createEl("button", {
            cls: "taskutil-icon-btn",
            attr: { type: "button", title: "Remove" },
          });
          setIcon(rmBtn, "x");
          rmBtn.addEventListener("click", () => {
            state.pendingSubtasks.splice(idx, 1);
            renderSubtasks();
          });
        });
      }

      const addRow = sec.createDiv({ cls: "taskutil-st-add" });
      const plusIc = addRow.createSpan({ cls: "taskutil-st-add-ic" });
      setIcon(plusIc, "plus");
      const subIn = addRow.createEl("input", {
        type: "text",
        placeholder: "Add subtask... (Enter)",
        cls: "taskutil-st-input",
      });
      subIn.addEventListener("keydown", async (e) => {
        if (e.key === "Enter") {
          e.preventDefault();
          const stTitle = subIn.value.trim();
          if (!stTitle) return;
          if (isEdit) {
            await this.store.createTask({
              title: stTitle,
              projects: state.project ? [state.project] : [],
              parent: state.title.trim() || this.task.title,
            });
            subIn.value = "";
            renderSubtasks();
            if (this.onSaved) this.onSaved();
          } else {
            state.pendingSubtasks.push(stTitle);
            subIn.value = "";
            renderSubtasks();
          }
        }
      });
    };

    const renderInteractive = () => {
      renderChips();
      renderTray();
      renderSubtasks();
    };

    renderInteractive();

    // Footer actions
    const actions = contentEl.createDiv({ cls: "taskutil-modal-actions" });
    const spacer = actions.createDiv({ cls: "taskutil-spacer" });
    spacer.setAttr("aria-hidden", "true");

    const cancelBtn = actions.createEl("button", { text: "Cancel", attr: { type: "button" } });
    cancelBtn.addEventListener("click", () => this.close());

    const saveBtn = actions.createEl("button", {
      text: isEdit ? "Save Changes" : "Create Task",
      cls: "mod-cta",
      attr: { type: "button" },
    });
    saveBtn.addEventListener("click", saveTask);

    contentEl.addEventListener("keydown", (e) => {
      if ((e.metaKey || e.ctrlKey) && e.key === "Enter") {
        e.preventDefault();
        saveTask();
      }
    });
  }

  onClose() {
    this.contentEl.empty();
  }
}

class NewProjectModal extends Modal {
  constructor(app, store, onCreated) {
    super(app);
    this.store = store;
    this.onCreated = onCreated;
  }

  onOpen() {
    const { contentEl } = this;
    contentEl.empty();
    contentEl.createEl("h2", { text: "New Project" });

    let name = "";
    let color = "#4589ff";

    new Setting(contentEl).setName("Project name").addText((t) => {
      t.setPlaceholder("e.g. Uniwersytet").onChange((v) => (name = v));
      setTimeout(() => t.inputEl.focus(), 20);
    });

    new Setting(contentEl).setName("Color").addText((t) => {
      t.inputEl.type = "color";
      t.setValue(color).onChange((v) => (color = v));
    });

    const actions = contentEl.createDiv({ cls: "taskutil-modal-actions" });
    const cancel = actions.createEl("button", { text: "Cancel" });
    cancel.addEventListener("click", () => this.close());
    const create = actions.createEl("button", { text: "Create", cls: "mod-cta" });
    create.addEventListener("click", async () => {
      if (!name.trim()) {
        new Notice("Project name is required.");
        return;
      }
      try {
        await this.store.createProject(name.trim(), color);
        new Notice(`Created project "${name.trim()}"`);
        this.close();
        if (this.onCreated) this.onCreated(name.trim());
      } catch (e) {
        new Notice(e.message || "Could not create project");
      }
    });
  }

  onClose() {
    this.contentEl.empty();
  }
}

const PROJECT_COLOR_PRESETS = [
  "#0F62FE",
  "#A855F7",
  "#EC4899",
  "#DA1E28",
  "#F97316",
  "#F1C21B",
  "#24A148",
  "#14B8A6",
  "#8D8D8D",
];

const PROJECT_ICON_PRESETS = [
  "",
  "📁",
  "💼",
  "🏠",
  "🎓",
  "💻",
  "🖥️",
  "❤️",
  "💰",
  "🛒",
  "✈️",
  "📚",
  "⭐",
  "🚀",
  "🛠️",
  "🎵",
];

class ProjectSettingsModal extends Modal {
  constructor(app, store, projectName, onSaved) {
    super(app);
    this.store = store;
    this.projectName = projectName;
    this.onSaved = onSaved;
  }

  onOpen() {
    const { contentEl } = this;
    contentEl.empty();
    contentEl.createEl("h2", { text: `Project Settings — ${this.projectName}` });

    let color = this.store.getProjectColor(this.projectName) || "";
    let icon = this.store.getProjectIcon(this.projectName) || "";

    const preview = contentEl.createDiv({ cls: "taskutil-proj-settings-preview" });
    const previewBadge = preview.createSpan({ cls: "taskutil-proj-icon" });
    preview.createSpan({ text: this.projectName });

    const syncPreview = () => {
      const displayColor = color || "#4589ff";
      previewBadge.textContent = icon || "📁";
      previewBadge.style.borderColor = displayColor;
      previewBadge.style.color = displayColor;
      previewBadge.style.backgroundColor = `${displayColor}28`;
    };
    syncPreview();

    const colorSetting = new Setting(contentEl).setName("Color");
    let colorInputEl = null;
    colorSetting.addText((t) => {
      colorInputEl = t.inputEl;
      t.inputEl.type = "color";
      t.setValue(color || "#4589ff").onChange((v) => {
        color = v;
        syncPreview();
        updateSwatchSelection();
      });
    });
    colorSetting.addButton((b) =>
      b.setButtonText("Default").onClick(() => {
        color = "";
        if (colorInputEl) colorInputEl.value = "#4589ff";
        syncPreview();
        updateSwatchSelection();
      })
    );

    const swatchGrid = contentEl.createDiv({ cls: "taskutil-swatch-grid" });
    const swatchBtns = [];
    const updateSwatchSelection = () => {
      for (const { hex, el } of swatchBtns) {
        el.classList.toggle("is-selected", color.toLowerCase() === hex.toLowerCase());
      }
    };
    for (const hex of PROJECT_COLOR_PRESETS) {
      const btn = swatchGrid.createEl("button", {
        cls: "taskutil-swatch-btn",
        attr: { title: hex, type: "button" },
      });
      btn.style.backgroundColor = hex;
      btn.addEventListener("click", () => {
        color = hex;
        if (colorInputEl) colorInputEl.value = hex;
        syncPreview();
        updateSwatchSelection();
      });
      swatchBtns.push({ hex, el: btn });
    }
    updateSwatchSelection();

    let iconInputEl = null;
    new Setting(contentEl)
      .setName("Icon")
      .setDesc("Pick a preset below or enter any emoji / symbol.")
      .addText((t) => {
        iconInputEl = t.inputEl;
        t.setPlaceholder("e.g. 🚀").setValue(icon).onChange((v) => {
          icon = v.trim();
          syncPreview();
          updateIconSelection();
        });
      });

    const iconGrid = contentEl.createDiv({ cls: "taskutil-icon-grid" });
    const iconBtns = [];
    const updateIconSelection = () => {
      for (const { value, el } of iconBtns) {
        el.classList.toggle("is-selected", icon === value);
      }
    };
    for (const value of PROJECT_ICON_PRESETS) {
      const btn = iconGrid.createEl("button", {
        cls: "taskutil-icon-choice",
        text: value || "Default",
        attr: { type: "button" },
      });
      btn.addEventListener("click", () => {
        icon = value;
        if (iconInputEl) iconInputEl.value = value;
        syncPreview();
        updateIconSelection();
      });
      iconBtns.push({ value, el: btn });
    }
    updateIconSelection();

    const actions = contentEl.createDiv({ cls: "taskutil-modal-actions" });
    const cancel = actions.createEl("button", { text: "Cancel", attr: { type: "button" } });
    cancel.addEventListener("click", () => this.close());
    const save = actions.createEl("button", { text: "Save", cls: "mod-cta", attr: { type: "button" } });
    save.addEventListener("click", async () => {
      try {
        await this.store.updateProjectSettings(this.projectName, { color, icon });
        new Notice(`Updated settings for "${this.projectName}"`);
        this.close();
        if (this.onSaved) this.onSaved();
      } catch (e) {
        new Notice(e.message || "Could not save project settings");
      }
    });
  }

  onClose() {
    this.contentEl.empty();
  }
}

class QuickAddTaskModal extends Modal {
  constructor(app, store, defaults, onCreated) {
    super(app);
    this.store = store;
    this.defaults = defaults || {};
    this.onCreated = onCreated;
  }

  onOpen() {
    const { contentEl } = this;
    contentEl.empty();
    contentEl.createEl("h2", { text: "Quick Add Task" });

    const row = contentEl.createDiv({ cls: "taskutil-quick-add-modal-row" });
    const input = row.createEl("input", {
      type: "text",
      placeholder: "e.g. Submit lab !high @tomorrow ^tomorrowT09:00 #uni [[Uniwersytet]]",
    });

    const submit = async () => {
      const raw = input.value.trim();
      if (!raw) return;
      const parsed = parseQuickInput(raw);
      if (!parsed.title) {
        new Notice("Enter a task title.");
        return;
      }
      if (this.defaults.project && parsed.projects.length === 0) {
        parsed.projects.push(this.defaults.project);
      }
      if (this.defaults.due && !parsed.due) {
        parsed.due = this.defaults.due;
      }
      await this.store.createTask(parsed);
      new Notice(`Added "${parsed.title}"`);
      this.close();
      if (this.onCreated) this.onCreated();
    };

    input.addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        e.preventDefault();
        submit();
      }
    });

    const addBtn = row.createEl("button", { text: "Add", cls: "mod-cta" });
    addBtn.addEventListener("click", submit);

    setTimeout(() => input.focus(), 20);
  }

  onClose() {
    this.contentEl.empty();
  }
}

class TaskSearchModal extends FuzzySuggestModal {
  constructor(app, store, onUpdated) {
    super(app);
    this.store = store;
    this.onUpdated = onUpdated;
    this.setPlaceholder("Search tasks by title, project, tag, due date...");
  }

  getItems() {
    return this.store.tasks;
  }

  getItemText(task) {
    return [
      task.title,
      task.due,
      task.priority && task.priority !== "none" ? task.priority : "",
      ...task.projects,
      ...task.tags.map((tg) => `#${tg}`),
    ]
      .filter(Boolean)
      .join(" · ");
  }

  onChooseItem(task) {
    new TaskEditorModal(this.app, this.store, task, null, () => {
      if (this.onUpdated) this.onUpdated();
    }).open();
  }
}

class TaskUtilSidebarView extends ItemView {
  constructor(leaf, plugin) {
    super(leaf);
    this.plugin = plugin;
  }

  getViewType() {
    return VIEW_TYPE_SIDEBAR;
  }

  getDisplayText() {
    return "TaskUtil";
  }

  getIcon() {
    return "check-square";
  }

  async onOpen() {
    this.plugin.store.reload();
    this.render();
  }

  render() {
    const root = this.contentEl;
    root.empty();
    root.addClass("taskutil-sidebar-only");

    const launcher = root.createDiv({ cls: "taskutil-launcher" });
    const btn = launcher.createEl("button", { cls: "taskutil-add-primary" });
    const ic = btn.createSpan({ cls: "taskutil-btn-icon" });
    setIcon(ic, "check-square");
    btn.createSpan({ text: "Open TaskUtil" });
    btn.addEventListener("click", () => {
      this.plugin.openMainView();
    });
  }
}

class TaskUtilView extends ItemView {
  constructor(leaf, plugin) {
    super(leaf);
    this.plugin = plugin;
    this.viewMode = "list"; // list | kanban | calendar
    this.sortBy = "due"; // due | priority | title | modified
    this.searchQuery = "";
    this.calendarMonth = new Date(new Date().getFullYear(), new Date().getMonth(), 1);
  }

  get activeSpace() {
    return this.plugin.getEffectiveActiveSpace();
  }

  getViewType() {
    return VIEW_TYPE_TASKUTIL;
  }

  getDisplayText() {
    return `TaskUtil · ${this.getActiveTitle()}`;
  }

  getIcon() {
    return "check-square";
  }

  async onOpen() {
    this.plugin.store.reload();
    this.render();
  }

  getFilteredTasks() {
    const todayStr = formatLocalDate(new Date());
    const q = this.searchQuery.trim().toLowerCase();
    const showCompleted = this.plugin.settings.showCompleted || this.activeSpace === "completed";

    let list = this.plugin.store.tasks.filter((t) => {
      if (!showCompleted && isClosedStatus(t.status)) return false;

      if (this.activeSpace === "inbox") {
        if (t.projects.length > 0 || isClosedStatus(t.status)) return false;
      } else if (this.activeSpace === "today") {
        const effDate = t.dueDate || t.scheduledDate;
        if (!effDate || effDate > todayStr) return false;
      } else if (this.activeSpace === "upcoming") {
        const effDate = t.dueDate || t.scheduledDate;
        if (!effDate) return false;
      } else if (this.activeSpace === "completed") {
        if (!isClosedStatus(t.status)) return false;
      } else if (this.activeSpace.startsWith("project:")) {
        const target = this.activeSpace.slice("project:".length).toLowerCase();
        if (!t.projects.some((p) => p.toLowerCase() === target)) return false;
      } else if (this.activeSpace.startsWith("tag:")) {
        const target = this.activeSpace.slice("tag:".length).toLowerCase();
        if (!t.tags.some((tg) => tg.toLowerCase() === target)) return false;
      }

      if (q) {
        const haystack = [
          t.title,
          t.parent,
          ...t.projects,
          ...t.tags,
          t.status,
          t.priority,
          t.due,
        ]
          .join(" ")
          .toLowerCase();
        if (!haystack.includes(q)) return false;
      }

      return true;
    });

    list.sort((a, b) => {
      if (this.sortBy === "priority") {
        const diff = priorityRank(b.priority) - priorityRank(a.priority);
        if (diff !== 0) return diff;
      } else if (this.sortBy === "title") {
        return a.title.localeCompare(b.title);
      } else if (this.sortBy === "modified") {
        return (b.mtime || 0) - (a.mtime || 0);
      }
      // Default due date sort
      const da = a.dueDate || a.scheduledDate || "9999-99-99";
      const db = b.dueDate || b.scheduledDate || "9999-99-99";
      if (da !== db) return da.localeCompare(db);
      const pd = priorityRank(b.priority) - priorityRank(a.priority);
      if (pd !== 0) return pd;
      return a.title.localeCompare(b.title);
    });

    return list;
  }

  getSpaceCounts() {
    return this.plugin.store.getSpaceCounts();
  }

  getActiveTitle() {
    if (this.activeSpace === "inbox") return "Inbox";
    if (this.activeSpace === "today") return "Today";
    if (this.activeSpace === "upcoming") return "Upcoming";
    if (this.activeSpace === "all") return "All Tasks";
    if (this.activeSpace === "completed") return "Completed";
    if (this.activeSpace.startsWith("project:")) return this.activeSpace.slice("project:".length);
    if (this.activeSpace.startsWith("tag:")) return `#${this.activeSpace.slice("tag:".length)}`;
    return "Tasks";
  }

  render() {
    const root = this.contentEl;
    root.empty();
    root.addClass("taskutil-root");

    const shell = root.createDiv({ cls: "taskutil-shell" });
    this.renderSidebar(shell);

    const main = shell.createDiv({ cls: "taskutil-main" });
    this.renderHeader(main);
    this.renderToolbar(main);

    const body = main.createDiv({ cls: "taskutil-body" });
    this.renderBody(body);
  }

  renderBody(body) {
    if (!body) return;
    body.empty();
    if (this.viewMode === "list") {
      this.renderListView(body);
    } else if (this.viewMode === "kanban") {
      this.renderKanbanView(body);
    } else {
      this.renderCalendarView(body);
    }
  }

  renderSidebar(shell) {
    const sidebar = shell.createDiv({ cls: "taskutil-sidebar" });
    const counts = this.getSpaceCounts();

    const addBtn = sidebar.createEl("button", { cls: "taskutil-add-primary" });
    const addIcon = addBtn.createSpan({ cls: "taskutil-btn-icon" });
    setIcon(addIcon, "plus-circle");
    addBtn.createSpan({ text: "Add task" });
    addBtn.addEventListener("click", () => {
      const defaults = {};
      if (this.activeSpace.startsWith("project:")) {
        defaults.project = this.activeSpace.slice("project:".length);
      } else if (this.activeSpace === "today") {
        defaults.due = formatLocalDate(new Date());
      }
      new TaskEditorModal(this.app, this.plugin.store, null, defaults, () => this.render()).open();
    });

    const navList = sidebar.createDiv({ cls: "taskutil-nav-section" });
    const smartViews = [
      { id: "inbox", label: "Inbox", icon: "inbox", count: counts.inbox },
      { id: "today", label: "Today", icon: "calendar", count: counts.today },
      { id: "upcoming", label: "Upcoming", icon: "calendar-days", count: counts.upcoming },
      { id: "all", label: "All Tasks", icon: "layers", count: counts.all },
      { id: "completed", label: "Completed", icon: "check-circle-2", count: counts.completed },
    ];

    for (const v of smartViews) {
      const item = navList.createDiv({
        cls: `taskutil-nav-item ${this.activeSpace === v.id ? "is-active" : ""}`,
      });
      const ic = item.createSpan({ cls: "taskutil-nav-icon" });
      setIcon(ic, v.icon);
      item.createSpan({ text: v.label, cls: "taskutil-nav-label" });
      if (v.count > 0) item.createSpan({ text: String(v.count), cls: "taskutil-nav-count" });
      item.addEventListener("click", () => {
        this.plugin.activeSpace = v.id;
        this.render();
      });
    }

    // Projects section
    const projHeader = sidebar.createDiv({ cls: "taskutil-sidebar-heading" });
    projHeader.createSpan({ text: "Projects" });
    const newProjBtn = projHeader.createEl("button", {
      cls: "taskutil-icon-btn",
      attr: { title: "New Project" },
    });
    setIcon(newProjBtn, "plus");
    newProjBtn.addEventListener("click", () => {
      new NewProjectModal(this.app, this.plugin.store, () => this.render()).open();
    });

    const projList = sidebar.createDiv({ cls: "taskutil-nav-section" });
    const allProjectNames = new Set(this.plugin.store.projects.map((p) => p.name));
    for (const name of counts.projects.keys()) allProjectNames.add(name);
    const sortedProjects = Array.from(allProjectNames).sort((a, b) => a.localeCompare(b));

    for (const name of sortedProjects) {
      const key = `project:${name}`;
      const item = projList.createDiv({
        cls: `taskutil-nav-item ${this.activeSpace === key ? "is-active" : ""}`,
      });
      const projColor = this.plugin.store.getProjectColor(name) || "";
      const projIcon = this.plugin.store.getProjectIcon(name) || "";
      if (projIcon) {
        const badge = item.createSpan({ cls: "taskutil-proj-icon", text: projIcon });
        if (projColor) {
          badge.style.borderColor = projColor;
          badge.style.color = projColor;
          badge.style.backgroundColor = `${projColor}28`;
        }
      } else {
        const dot = item.createSpan({ cls: "taskutil-proj-dot" });
        dot.style.backgroundColor = projColor || "var(--text-muted)";
      }
      item.createSpan({ text: name, cls: "taskutil-nav-label" });
      const cnt = counts.projects.get(name) || 0;
      if (cnt > 0) item.createSpan({ text: String(cnt), cls: "taskutil-nav-count" });
      const settingsBtn = item.createEl("button", {
        cls: "taskutil-icon-btn taskutil-proj-settings-btn",
        attr: { title: "Project settings", "aria-label": `Project settings for ${name}` },
      });
      setIcon(settingsBtn, "settings");
      settingsBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        new ProjectSettingsModal(this.app, this.plugin.store, name, () => this.render()).open();
      });
      item.addEventListener("click", () => {
        this.plugin.activeSpace = key;
        this.render();
      });
    }

    // Tags section
    if (counts.tags.size > 0) {
      const tagHeader = sidebar.createDiv({ cls: "taskutil-sidebar-heading" });
      tagHeader.createSpan({ text: "Tags" });
      const tagList = sidebar.createDiv({ cls: "taskutil-nav-section" });
      const sortedTags = Array.from(counts.tags.keys()).sort((a, b) => a.localeCompare(b));
      for (const tg of sortedTags) {
        const key = `tag:${tg}`;
        const item = tagList.createDiv({
          cls: `taskutil-nav-item ${this.activeSpace === key ? "is-active" : ""}`,
        });
        item.createSpan({ text: `#${tg}`, cls: "taskutil-nav-label" });
        item.createSpan({ text: String(counts.tags.get(tg)), cls: "taskutil-nav-count" });
        item.addEventListener("click", () => {
          this.plugin.activeSpace = key;
          this.render();
        });
      }
    }
  }

  renderHeader(main) {
    const header = main.createDiv({ cls: "taskutil-header" });
    const left = header.createDiv({ cls: "taskutil-header-left" });
    left.createSpan({ cls: "taskutil-title-accent" });
    left.createEl("h2", { text: this.getActiveTitle(), cls: "taskutil-title" });

    const counts = this.getSpaceCounts();
    const todayStr = formatLocalDate(new Date());
    const overdueCount = this.plugin.store.tasks.filter((t) => {
      if (isClosedStatus(t.status)) return false;
      const d = t.dueDate || t.scheduledDate;
      return Boolean(d && d < todayStr);
    }).length;
    const telemetry = left.createDiv({ cls: "taskutil-header-telemetry" });
    telemetry.createSpan({ text: `${counts.all} open`, cls: "taskutil-telemetry-badge" });
    if (overdueCount > 0) {
      telemetry.createSpan({
        text: `${overdueCount} overdue`,
        cls: "taskutil-telemetry-badge is-overdue",
      });
    }

    const controls = header.createDiv({ cls: "taskutil-header-controls" });
    if (this.activeSpace.startsWith("project:")) {
      const activeProjectName = this.activeSpace.slice("project:".length);
      const projSettingsBtn = controls.createEl("button", {
        cls: "taskutil-icon-btn",
        attr: { title: "Project settings", "aria-label": `Project settings for ${activeProjectName}` },
      });
      setIcon(projSettingsBtn, "settings");
      projSettingsBtn.addEventListener("click", () => {
        new ProjectSettingsModal(this.app, this.plugin.store, activeProjectName, () => this.render()).open();
      });
    }
    const refreshBtn = controls.createEl("button", {
      cls: "taskutil-icon-btn",
      attr: { title: "Refresh vault tasks" },
    });
    setIcon(refreshBtn, "refresh-cw");
    refreshBtn.addEventListener("click", () => {
      this.plugin.store.reload();
      this.render();
    });
  }

  renderToolbar(main) {
    const toolbar = main.createDiv({ cls: "taskutil-toolbar" });

    const search = toolbar.createEl("input", {
      type: "search",
      placeholder: "Filter tasks...",
      cls: "taskutil-search",
      value: this.searchQuery,
    });
    search.addEventListener("input", (e) => {
      this.searchQuery = e.target.value;
      this.renderBody(main.querySelector(".taskutil-body"));
    });

    const sortSel = toolbar.createEl("select", { cls: "taskutil-sort" });
    for (const s of [
      { id: "due", label: "Sort: Due" },
      { id: "priority", label: "Sort: Priority" },
      { id: "title", label: "Sort: Title" },
      { id: "modified", label: "Sort: Recent" },
    ]) {
      const opt = sortSel.createEl("option", { value: s.id, text: s.label });
      if (this.sortBy === s.id) opt.selected = true;
    }
    sortSel.addEventListener("change", (e) => {
      this.sortBy = e.target.value;
      this.renderBody(main.querySelector(".taskutil-body"));
    });

    const modes = toolbar.createDiv({ cls: "taskutil-mode-switch" });
    for (const mode of [
      { id: "list", label: "List" },
      { id: "kanban", label: "Kanban" },
      { id: "calendar", label: "Calendar" },
    ]) {
      const btn = modes.createEl("button", {
        text: mode.label,
        cls: `taskutil-mode-btn ${this.viewMode === mode.id ? "is-active" : ""}`,
      });
      btn.addEventListener("click", () => {
        this.viewMode = mode.id;
        this.render();
      });
    }
  }

  renderListView(body) {
    const tasks = this.getFilteredTasks();
    if (tasks.length === 0) {
      const empty = body.createDiv({ cls: "taskutil-empty" });
      const hasQuery = Boolean(this.searchQuery && this.searchQuery.trim().length > 0);
      empty.createDiv({
        text: hasQuery ? "No matching tasks" : `Nothing in ${this.getActiveTitle()}`,
        cls: "taskutil-empty-title",
      });
      empty.createDiv({
        text: hasQuery
          ? "Clear the filter text or switch views to see other tasks."
          : "Use Add task to capture a task into this view.",
        cls: "taskutil-empty-hint",
      });
      return;
    }

    const todayStr = formatLocalDate(new Date());
    if (this.activeSpace === "today") {
      const overdue = tasks.filter((t) => (t.dueDate || t.scheduledDate) < todayStr);
      const dueToday = tasks.filter((t) => (t.dueDate || t.scheduledDate) === todayStr);
      if (overdue.length > 0) {
        this.renderTaskGroup(body, `Overdue (${overdue.length})`, overdue, true);
      }
      if (dueToday.length > 0) {
        this.renderTaskGroup(body, `Today (${dueToday.length})`, dueToday, false);
      }
      return;
    }

    if (this.activeSpace === "upcoming") {
      const groups = new Map();
      for (const t of tasks) {
        const key = t.dueDate || t.scheduledDate || "No Date";
        if (!groups.has(key)) groups.set(key, []);
        groups.get(key).push(t);
      }
      for (const [dateKey, groupTasks] of groups.entries()) {
        const label = dateKey === todayStr ? `Today · ${dateKey}` : dateKey;
        this.renderTaskGroup(body, label, groupTasks, dateKey < todayStr);
      }
      return;
    }

    this.renderTaskGroup(body, `${this.getActiveTitle()} (${tasks.length})`, tasks, false);
  }

  renderTaskGroup(container, title, tasks, isOverdueGroup) {
    const section = container.createDiv({ cls: "taskutil-group" });
    section.createDiv({
      text: title,
      cls: `taskutil-group-header ${isOverdueGroup ? "is-overdue" : ""}`,
    });
    const list = section.createDiv({ cls: "taskutil-list" });

    const byKey = new Map();
    for (const t of tasks) {
      for (const key of [t.title, t.file?.basename]) {
        const norm = key ? String(key).trim().toLowerCase() : "";
        if (norm && !byKey.has(norm)) byKey.set(norm, t);
      }
    }

    const childrenByParentPath = new Map();
    const attachedPaths = new Set();
    for (const t of tasks) {
      if (!t.parent) continue;
      const parent = byKey.get(t.parent.trim().toLowerCase());
      if (parent && parent.path !== t.path) {
        if (!childrenByParentPath.has(parent.path)) {
          childrenByParentPath.set(parent.path, []);
        }
        childrenByParentPath.get(parent.path).push(t);
        attachedPaths.add(t.path);
      }
    }

    const rendered = new Set();
    for (const task of tasks) {
      if (attachedPaths.has(task.path)) continue;
      this.renderTaskWithSubtasks(list, task, childrenByParentPath, rendered);
    }
    // Render any remaining tasks (e.g. from a parent cycle) so none are dropped.
    for (const task of tasks) {
      if (!rendered.has(task.path)) {
        this.renderTaskWithSubtasks(list, task, childrenByParentPath, rendered);
      }
    }
  }

  renderTaskWithSubtasks(list, task, childrenByParentPath, rendered) {
    if (rendered.has(task.path)) return;
    rendered.add(task.path);
    this.renderTaskRow(list, task);
    const children = childrenByParentPath.get(task.path);
    if (children && children.length > 0) {
      const subList = list.createDiv({ cls: "taskutil-subtask-list" });
      for (const child of children) {
        this.renderTaskWithSubtasks(subList, child, childrenByParentPath, rendered);
      }
    }
  }

  renderTaskRow(list, task) {
    const todayStr = formatLocalDate(new Date());
    const closed = isClosedStatus(task.status);
    const row = list.createDiv({
      cls: `taskutil-row ${closed ? "is-done" : ""} ${task.parent ? "is-subtask" : ""}`,
    });

    const checkBtn = row.createEl("button", {
      cls: `taskutil-check prio-${task.priority} ${closed ? "is-checked" : ""}`,
      attr: { title: closed ? "Reopen task" : "Complete task" },
    });
    if (closed) setIcon(checkBtn, "check");
    checkBtn.addEventListener("click", async (e) => {
      e.stopPropagation();
      await this.plugin.store.toggleComplete(task);
      this.render();
    });

    const content = row.createDiv({ cls: "taskutil-row-content" });
    content.addEventListener("click", () => {
      new TaskEditorModal(this.app, this.plugin.store, task, null, () => this.render()).open();
    });

    const titleLine = content.createDiv({ cls: "taskutil-row-title" });
    titleLine.createSpan({ text: task.title });
    if (task.status !== "open" && task.status !== "done") {
      titleLine.createSpan({ text: task.status, cls: "taskutil-pill status-pill" });
    }

    const meta = content.createDiv({ cls: "taskutil-row-meta" });
    const effDate = task.dueDate || task.scheduledDate;
    if (effDate) {
      const isOverdue = !closed && effDate < todayStr;
      const isToday = !closed && effDate === todayStr;
      const dateText = task.dueTime ? `${effDate} ${task.dueTime}` : effDate;
      meta.createSpan({
        text: dateText,
        cls: `taskutil-pill ${isOverdue ? "is-overdue" : isToday ? "is-today" : ""}`,
      });
    }
    if (task.reminder) {
      meta.createSpan({ text: `⏰ ${task.reminder}`, cls: "taskutil-pill" });
    }
    if (task.parent) {
      const parentTask = this.plugin.store.findParentTask(task);
      const pill = meta.createSpan({
        cls: `taskutil-pill taskutil-parent-pill ${parentTask ? "is-clickable" : ""}`,
        attr: { title: `Parent: ${parentTask ? parentTask.title : task.parent}` },
      });
      const pic = pill.createSpan({ cls: "taskutil-parent-pill-icon" });
      setIcon(pic, "corner-down-right");
      pill.createSpan({ text: parentTask ? parentTask.title : task.parent });
      if (parentTask) {
        pill.addEventListener("click", (e) => {
          e.stopPropagation();
          new TaskEditorModal(this.app, this.plugin.store, parentTask, null, () => this.render()).open();
        });
      }
    }
    for (const proj of task.projects) {
      const pill = meta.createSpan({ cls: "taskutil-pill taskutil-proj-pill" });
      const dot = pill.createSpan({ cls: "taskutil-proj-dot" });
      dot.style.backgroundColor = this.plugin.store.getProjectColor(proj) || "var(--text-muted)";
      pill.createSpan({ text: proj });
    }
    for (const tg of task.tags) {
      meta.createSpan({ text: `#${tg}`, cls: "taskutil-pill taskutil-tag-pill" });
    }

    const rowActions = row.createDiv({ cls: "taskutil-row-actions" });
    const openBtn = rowActions.createEl("button", {
      cls: "taskutil-icon-btn",
      attr: { title: "Open note" },
    });
    setIcon(openBtn, "file-text");
    openBtn.addEventListener("click", (e) => {
      e.stopPropagation();
      this.app.workspace.getLeaf(false).openFile(task.file);
    });

    const archBtn = rowActions.createEl("button", {
      cls: "taskutil-icon-btn",
      attr: { title: "Archive task" },
    });
    setIcon(archBtn, "archive");
    archBtn.addEventListener("click", async (e) => {
      e.stopPropagation();
      await this.plugin.store.archiveTask(task);
      new Notice(`Archived "${task.title}"`);
      this.render();
    });
  }

  renderKanbanView(body) {
    const tasks = this.getFilteredTasks();
    const board = body.createDiv({ cls: "taskutil-kanban" });

    for (const col of KANBAN_COLUMNS) {
      const colTasks = tasks.filter((t) => col.statuses.includes(t.status));
      const colEl = board.createDiv({ cls: "taskutil-kanban-col" });
      const colHead = colEl.createDiv({ cls: "taskutil-kanban-head" });
      colHead.createSpan({ text: col.label });
      colHead.createSpan({ text: String(colTasks.length), cls: "taskutil-nav-count" });

      const cardsEl = colEl.createDiv({ cls: "taskutil-kanban-cards" });
      colEl.addEventListener("dragover", (e) => {
        e.preventDefault();
        colEl.addClass("is-drag-over");
      });
      colEl.addEventListener("dragleave", () => colEl.removeClass("is-drag-over"));
      colEl.addEventListener("drop", async (e) => {
        e.preventDefault();
        colEl.removeClass("is-drag-over");
        const taskPath = e.dataTransfer?.getData("text/plain");
        const dragged = this.plugin.store.tasks.find((t) => t.path === taskPath);
        if (dragged && dragged.status !== col.id) {
          await this.plugin.store.updateTask(dragged, { status: col.id });
          this.render();
        }
      });

      for (const task of colTasks) {
        const card = cardsEl.createDiv({
          cls: `taskutil-kanban-card prio-border-${task.priority}`,
          attr: { draggable: "true" },
        });
        card.addEventListener("dragstart", (e) => {
          e.dataTransfer?.setData("text/plain", task.path);
        });
        card.addEventListener("click", () => {
          new TaskEditorModal(this.app, this.plugin.store, task, null, () => this.render()).open();
        });
        card.createDiv({ text: task.title, cls: "taskutil-card-title" });
        const cardMeta = card.createDiv({ cls: "taskutil-row-meta" });
        if (task.parent) {
          const parentTask = this.plugin.store.findParentTask(task);
          const pill = cardMeta.createSpan({
            cls: `taskutil-pill taskutil-parent-pill ${parentTask ? "is-clickable" : ""}`,
            attr: { title: `Parent: ${parentTask ? parentTask.title : task.parent}` },
          });
          const pic = pill.createSpan({ cls: "taskutil-parent-pill-icon" });
          setIcon(pic, "corner-down-right");
          pill.createSpan({ text: parentTask ? parentTask.title : task.parent });
          if (parentTask) {
            pill.addEventListener("click", (e) => {
              e.stopPropagation();
              new TaskEditorModal(this.app, this.plugin.store, parentTask, null, () => this.render()).open();
            });
          }
        }
        if (task.dueDate) cardMeta.createSpan({ text: task.dueDate, cls: "taskutil-pill" });
        if (task.projects[0]) {
          cardMeta.createSpan({ text: task.projects[0], cls: "taskutil-pill" });
        }
      }
    }
  }

  renderCalendarView(body) {
    const tasks = this.getFilteredTasks();
    const year = this.calendarMonth.getFullYear();
    const month = this.calendarMonth.getMonth();
    const monthName = this.calendarMonth.toLocaleString("en-US", {
      month: "long",
      year: "numeric",
    });

    const calNav = body.createDiv({ cls: "taskutil-cal-nav" });
    const prev = calNav.createEl("button", { text: "‹" });
    calNav.createSpan({ text: monthName, cls: "taskutil-cal-title" });
    const next = calNav.createEl("button", { text: "›" });
    const todayBtn = calNav.createEl("button", { text: "Today" });

    prev.addEventListener("click", () => {
      this.calendarMonth = new Date(year, month - 1, 1);
      this.render();
    });
    next.addEventListener("click", () => {
      this.calendarMonth = new Date(year, month + 1, 1);
      this.render();
    });
    todayBtn.addEventListener("click", () => {
      const now = new Date();
      this.calendarMonth = new Date(now.getFullYear(), now.getMonth(), 1);
      this.render();
    });

    const grid = body.createDiv({ cls: "taskutil-cal-grid" });
    for (const wd of ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]) {
      grid.createDiv({ text: wd, cls: "taskutil-cal-weekday" });
    }

    const firstDay = new Date(year, month, 1);
    const startOffset = (firstDay.getDay() + 6) % 7; // Monday = 0
    const daysInMonth = new Date(year, month + 1, 0).getDate();
    const todayStr = formatLocalDate(new Date());

    for (let i = 0; i < startOffset; i++) {
      grid.createDiv({ cls: "taskutil-cal-cell is-empty" });
    }

    for (let day = 1; day <= daysInMonth; day++) {
      const dateStr = `${year}-${pad2(month + 1)}-${pad2(day)}`;
      const cell = grid.createDiv({
        cls: `taskutil-cal-cell ${dateStr === todayStr ? "is-today" : ""}`,
      });
      const cellHead = cell.createDiv({ cls: "taskutil-cal-cell-head" });
      cellHead.createSpan({ text: String(day) });
      const addDayBtn = cellHead.createEl("button", {
        text: "+",
        cls: "taskutil-cal-add",
        attr: { title: `Add task for ${dateStr}` },
      });
      addDayBtn.addEventListener("click", () => {
        new TaskEditorModal(
          this.app,
          this.plugin.store,
          null,
          { due: dateStr },
          () => this.render()
        ).open();
      });

      const dayTasks = tasks.filter((t) => (t.dueDate || t.scheduledDate) === dateStr);
      for (const t of dayTasks.slice(0, 4)) {
        const chip = cell.createDiv({
          text: t.title,
          cls: `taskutil-cal-chip ${isClosedStatus(t.status) ? "is-done" : ""}`,
        });
        chip.addEventListener("click", () => {
          new TaskEditorModal(this.app, this.plugin.store, t, null, () => this.render()).open();
        });
      }
      if (dayTasks.length > 4) {
        cell.createDiv({
          text: `+${dayTasks.length - 4} more`,
          cls: "taskutil-cal-more",
        });
      }
    }
  }
}

class TaskUtilSettingTab extends PluginSettingTab {
  constructor(app, plugin) {
    super(app, plugin);
    this.plugin = plugin;
  }

  display() {
    const { containerEl } = this;
    containerEl.empty();
    containerEl.createEl("h2", { text: "TaskUtil Settings" });

    new Setting(containerEl)
      .setName("Tasks folder")
      .setDesc("Vault folder where new TaskUtil task notes are created.")
      .addText((t) =>
        t
          .setValue(this.plugin.settings.tasksFolder)
          .onChange(async (v) => {
            this.plugin.settings.tasksFolder = v.trim() || "taskutil";
            await this.plugin.saveSettings();
          })
      );

    new Setting(containerEl)
      .setName("Archive folder")
      .setDesc("Folder for archived TaskUtil tasks.")
      .addText((t) =>
        t
          .setValue(this.plugin.settings.archiveFolder)
          .onChange(async (v) => {
            this.plugin.settings.archiveFolder = v.trim() || "taskutil/Archive";
            await this.plugin.saveSettings();
          })
      );

    new Setting(containerEl)
      .setName("Projects folder")
      .setDesc("Folder for TaskUtil project notes.")
      .addText((t) =>
        t
          .setValue(this.plugin.settings.projectsFolder)
          .onChange(async (v) => {
            this.plugin.settings.projectsFolder = v.trim() || "taskutil/Projects";
            await this.plugin.saveSettings();
          })
      );

    new Setting(containerEl)
      .setName("Include Legacy folder")
      .setDesc("Also read and update existing tasks in Legacy/Items and Legacy/Projects.")
      .addToggle((t) =>
        t
          .setValue(this.plugin.settings.includeLegacy)
          .onChange(async (v) => {
            this.plugin.settings.includeLegacy = v;
            await this.plugin.saveSettings();
          })
      );

    new Setting(containerEl)
      .setName("Show completed tasks in lists")
      .addToggle((t) =>
        t
          .setValue(this.plugin.settings.showCompleted)
          .onChange(async (v) => {
            this.plugin.settings.showCompleted = v;
            await this.plugin.saveSettings();
          })
      );

    new Setting(containerEl)
      .setName("In-editor reminder notifications")
      .setDesc("Show a notice when a task reminder timestamp is reached while the editor is open.")
      .addToggle((t) =>
        t
          .setValue(this.plugin.settings.enableReminders)
          .onChange(async (v) => {
            this.plugin.settings.enableReminders = v;
            await this.plugin.saveSettings();
          })
      );
  }
}

class TaskUtilPlugin extends Plugin {
  async onload() {
    this.settings = Object.assign({}, DEFAULT_SETTINGS, await this.loadData());
    if (this.settings.includeLegacy === undefined && this.settings.includeBeautyTasks !== undefined) {
      this.settings.includeLegacy = this.settings.includeBeautyTasks;
    }
    this.store = new TaskStore(this.app, this);
    this.activeSpace = null;
    this.firedReminders = new Set();
    this.refreshTimer = null;
    this._openingMainView = false;

    this.registerView(VIEW_TYPE_SIDEBAR, (leaf) => new TaskUtilSidebarView(leaf, this));
    this.registerView(VIEW_TYPE_TASKUTIL, (leaf) => new TaskUtilView(leaf, this));

    this.addRibbonIcon("check-square", "Open TaskUtil", () => {
      this.activateView();
    });

    this.statusBarEl = this.addStatusBarItem();
    this.statusBarEl.addClass("taskutil-statusbar-btn");
    this.statusBarEl.setAttr("title", "Open TaskUtil");
    this.statusBarEl.addEventListener("click", () => {
      this.activateView();
    });
    this.updateStatusBar();

    this.addCommand({
      id: "open-taskutil",
      name: "Open TaskUtil",
      callback: () => this.activateView(),
    });

    this.addCommand({
      id: "open-taskutil-tab",
      name: "Open TaskUtil in Main Tab",
      callback: () => this.openInMainTab(),
    });

    this.addCommand({
      id: "open-inbox",
      name: "Open Inbox",
      callback: () => this.openMainView("inbox"),
    });

    this.addCommand({
      id: "open-today",
      name: "Open Today",
      callback: () => this.openMainView("today"),
    });

    this.addCommand({
      id: "open-upcoming",
      name: "Open Upcoming",
      callback: () => this.openMainView("upcoming"),
    });

    this.addCommand({
      id: "open-all",
      name: "Open All Tasks",
      callback: () => this.openMainView("all"),
    });

    this.addCommand({
      id: "open-completed",
      name: "Open Completed",
      callback: () => this.openMainView("completed"),
    });

    this.addCommand({
      id: "new-task",
      name: "New Task",
      callback: () => {
        this.store.reload();
        new TaskEditorModal(this.app, this.store, null, this.getNewTaskDefaults(), () => this.refreshOpenViews()).open();
      },
    });

    this.addCommand({
      id: "quick-add-task",
      name: "Quick Add Task",
      callback: () => {
        this.store.reload();
        new QuickAddTaskModal(this.app, this.store, this.getNewTaskDefaults(), () => this.refreshOpenViews()).open();
      },
    });

    this.addCommand({
      id: "new-project",
      name: "New Project",
      callback: () => {
        new NewProjectModal(this.app, this.store, () => this.refreshOpenViews()).open();
      },
    });

    this.addCommand({
      id: "search-tasks",
      name: "Search Tasks",
      callback: () => {
        this.store.reload();
        new TaskSearchModal(this.app, this.store, () => this.refreshOpenViews()).open();
      },
    });

    this.addCommand({
      id: "convert-note-to-task",
      name: "Turn Current Note into a Task",
      checkCallback: (checking) => {
        const file = this.app.workspace.getActiveFile();
        if (!file || file.extension !== "md") return false;
        if (this.store.tasks.some((t) => t.path === file.path)) return false;
        if (!checking) {
          (async () => {
            const now = formatLocalDateTime(new Date());
            await this.app.fileManager.processFrontMatter(file, (fm) => {
              if (!fm.id) fm.id = generateTaskId();
              if (!fm.title) fm.title = file.basename;
              if (!fm.status) fm.status = "open";
              if (!fm.dateCreated) fm.dateCreated = now;
              fm.dateModified = now;
            });
            this.store.reload();
            this.refreshOpenViews();
            new Notice(`Converted "${file.basename}" into a task`);
          })();
        }
        return true;
      },
    });

    this.addCommand({
      id: "count-tasks",
      name: "Count Tasks",
      callback: () => {
        this.store.reload();
        const counts = this.store.getSpaceCounts();
        const todayStr = formatLocalDate(new Date());
        const overdue = this.store.tasks.filter((t) => {
          if (isClosedStatus(t.status)) return false;
          const d = t.dueDate || t.scheduledDate;
          return d && d < todayStr;
        }).length;
        new Notice(
          `Tasks: ${counts.all} open · ${counts.today} today (${overdue} overdue) · ${counts.completed} completed`,
          6000
        );
      },
    });

    this.addSettingTab(new TaskUtilSettingTab(this.app, this));

    this.app.workspace.onLayoutReady(async () => {
      this.store.reload();
      await this.detachMisplacedMainViews();
      await this.ensureSidebarLeaf();
      this.refreshOpenViews();
    });

    const scheduleRefresh = () => {
      if (this.refreshTimer) clearTimeout(this.refreshTimer);
      this.refreshTimer = setTimeout(() => {
        this.store.reload();
        this.refreshOpenViews();
      }, 250);
    };

    this.registerEvent(this.app.vault.on("create", scheduleRefresh));
    this.registerEvent(this.app.vault.on("modify", scheduleRefresh));
    this.registerEvent(this.app.vault.on("delete", scheduleRefresh));
    this.registerEvent(this.app.vault.on("rename", scheduleRefresh));
    this.registerEvent(this.app.metadataCache.on("changed", scheduleRefresh));

    this.registerEvent(
      this.app.workspace.on("active-leaf-change", async (leaf) => {
        if (this._openingMainView) return;
        if (leaf?.view?.getViewType?.() === VIEW_TYPE_SIDEBAR) {
          await this.openMainView();
          const filesLeaf = this.app.workspace.getLeavesOfType("file-explorer")[0];
          if (filesLeaf) {
            this.app.workspace.revealLeaf(filesLeaf);
          }
        }
      })
    );

    this.registerInterval(
      window.setInterval(() => {
        this.checkDueReminders();
      }, 30000)
    );
  }

  onunload() {
    if (this.refreshTimer) clearTimeout(this.refreshTimer);
  }

  async saveSettings() {
    await this.saveData(this.settings);
    this.store.reload();
    this.refreshOpenViews();
  }

  getEffectiveActiveSpace() {
    if (this.activeSpace) return this.activeSpace;
    const counts = this.store.getSpaceCounts();
    return counts.today > 0 ? "today" : "all";
  }

  getNewTaskDefaults() {
    const space = this.getEffectiveActiveSpace();
    const defaults = {};
    if (space.startsWith("project:")) {
      defaults.project = space.slice("project:".length);
    } else if (space === "today") {
      defaults.due = formatLocalDate(new Date());
    }
    return defaults;
  }

  async detachMisplacedMainViews() {
    const { workspace } = this.app;
    for (const leaf of workspace.getLeavesOfType(VIEW_TYPE_TASKUTIL)) {
      if (leaf.getRoot && leaf.getRoot() === workspace.leftSplit) {
        leaf.detach();
      }
    }
  }

  async ensureSidebarLeaf() {
    const { workspace } = this.app;
    const existing = workspace.getLeavesOfType(VIEW_TYPE_SIDEBAR);
    if (existing.length > 0) return existing[0];
    const leaf = workspace.getLeftLeaf(false);
    if (leaf) {
      await leaf.setViewState({ type: VIEW_TYPE_SIDEBAR, active: false });
    }
    return leaf;
  }

  async openMainView(space) {
    if (space) {
      this.activeSpace = space;
    }
    if (this._openingMainView) return;
    this._openingMainView = true;
    try {
      const { workspace } = this.app;
      await this.detachMisplacedMainViews();
      let leaf = workspace
        .getLeavesOfType(VIEW_TYPE_TASKUTIL)
        .find((l) => !l.getRoot || l.getRoot() === workspace.rootSplit);
      if (!leaf) {
        leaf = workspace.getLeaf("tab");
        if (leaf && leaf.getRoot && leaf.getRoot() !== workspace.rootSplit && workspace.createLeafInParent) {
          leaf = workspace.createLeafInParent(workspace.rootSplit, 0);
        }
        await leaf.setViewState({ type: VIEW_TYPE_TASKUTIL, active: true });
      }
      await workspace.revealLeaf(leaf);
      this.refreshOpenViews();
    } finally {
      this._openingMainView = false;
    }
  }

  async activateView() {
    await this.openMainView();
  }

  async openInMainTab() {
    await this.openMainView();
  }

  updateStatusBar() {
    if (!this.statusBarEl) return;
    const openCount = this.store.tasks.filter((t) => !isClosedStatus(t.status)).length;
    this.statusBarEl.setText(`TaskUtil (${openCount})`);
  }

  refreshOpenViews() {
    this.updateStatusBar();
    for (const leaf of this.app.workspace.getLeavesOfType(VIEW_TYPE_SIDEBAR)) {
      if (leaf.view && typeof leaf.view.render === "function") {
        leaf.view.render();
      }
    }
    for (const leaf of this.app.workspace.getLeavesOfType(VIEW_TYPE_TASKUTIL)) {
      if (leaf.view && typeof leaf.view.render === "function") {
        leaf.view.render();
      }
    }
  }

  checkDueReminders() {
    if (!this.settings.enableReminders) return;
    const now = Date.now();
    for (const task of this.store.tasks) {
      if (isClosedStatus(task.status) || !task.reminder) continue;
      const triggerMs = parseReminderMillis(task.reminder);
      if (triggerMs === null) continue;
      const key = `${task.path}|${task.reminder}`;
      if (this.firedReminders.has(key)) continue;
      if (triggerMs <= now && now - triggerMs <= 60000) {
        this.firedReminders.add(key);
        new Notice(`⏰ Reminder: ${task.title}`, 10000);
        if (typeof Notification !== "undefined" && Notification.permission === "granted") {
          new Notification("TaskUtil Reminder", { body: task.title });
        }
      }
    }
  }
}

module.exports = TaskUtilPlugin;
module.exports._internals = {
  normalizeStatus,
  normalizePriority,
  parseQuickInput,
  parseReminderMillis,
  resolveDateToken,
  stripWikilink,
};
