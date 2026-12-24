// What the web version knows and how it changes, by the same rules as the other apps
// (shared/src/com/uphill/app/data) and in the same format, so that a saved copy fits them all.
export const WEIGHTS = ['Light', 'Medium', 'Heavy'], EVERY_DAY = 127;
export const MAX_STEPS = 10, MAX_STEP = 120, MAX_NOTE = 1000;
const DAY = 864e8, AHEAD = 7, KEEP_GONE = 60 * 864e5, KEEP_FOCUSED = 340 * 864e5; // ids are microseconds, times milliseconds

export const dayKey = (d = new Date()) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
export const plus = (key, days) => new Date(Date.parse(key) + days * 864e5).toISOString().slice(0, 10);
/** Monday is 0. */
export const weekday = key => (new Date(Date.parse(key)).getUTCDay() + 6) % 7;
const isDay = key => typeof key === 'string' && /^\d{4}-\d\d-\d\d$/.test(key) && !isNaN(Date.parse(key)) && plus(key, 0) === key;

const place = t => t.rank || t.id;
export const tasksOn = (s, day) => s.tasks.filter(t => t.date === day).sort((a, b) => place(a) - place(b) || a.id - b.id);
/** What is left to do first, then what is done. */
export const listOn = (s, day) => tasksOn(s, day).sort((a, b) => a.done - b.done);
const part = r => (r.id + DAY / 2) % DAY;
const idOn = (r, day) => Date.parse(day) / 864e5 * DAY + part(r);
const made = (r, t) => t.id === r.id || t.id % DAY === part(r);
export const repeatOf = (s, t) => s.repeats.find(r => made(r, t));
/** What is planned for after `day`, without the days a repeating task comes back on. */
export const laterThan = (s, day) => s.tasks.filter(t => t.date > day && !s.repeats.some(r => r.id !== t.id && made(r, t))).sort((a, b) => a.date < b.date ? -1 : a.date > b.date ? 1 : a.done - b.done || place(a) - place(b));
/** How much of a task is behind the climber. Its steps take it nearly there; ticking it does the rest. */
export const share = t => t.done ? 1 : t.steps ? .9 * t.steps.filter(p => p.done).length / t.steps.length : 0;
export const leftovers = (s, today) => s.tasks.filter(t => !t.done && t.date < today && !repeatOf(s, t));

export function streak(s, today) {
  let day = s.summits.includes(today) ? today : plus(today, -1), n = 0;
  while (s.summits.includes(day)) { n++; day = plus(day, -1); }
  return n;
}
export function bestStreak(s) {
  let best = 0, run = 0, last;
  for (const day of [...s.summits].sort()) { run = last && plus(last, 1) === day ? run + 1 : 1; best = Math.max(best, run); last = day; }
  return best;
}
export function focusByDay(s) {
  const days = {};
  for (const [at, minutes] of Object.entries(s.focused)) { const day = dayKey(new Date(+at)); days[day] = (days[day] ?? 0) + minutes; }
  return days;
}
export const repeatText = days => ({ 0: '', 127: 'Every day', 31: 'Weekdays', 96: 'Weekends' })[days]
  ?? ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].filter((_, i) => days & 1 << i).join(', ');
export const duration = m => m < 60 ? `${m} min` : m % 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m / 60} h`;

export const KEEP_DAYS = 45, weekStart = day => plus(day, -weekday(day));
/** What the week that `day` is in came to by `today`: its finished days, tasks done, share of what was planned, focus and best day. */
export function week(s, day, today) {
  const start = weekStart(day), days = [0, 1, 2, 3, 4, 5, 6].map(i => plus(start, i)).filter(d => d <= today), minutes = focusByDay(s), sum = l => l.reduce((n, t) => n + t.weight, 0);
  const all = days.flatMap(d => tasksOn(s, d)), units = d => sum(tasksOn(s, d).filter(t => t.done)), better = (a, b) => units(b) - units(a) || (minutes[b] ?? 0) - (minutes[a] ?? 0) || (a < b ? -1 : 1);
  return {
    start, finished: days.filter(d => s.summits.includes(d)), tasksDone: all.filter(t => t.done).length, share: all.length ? sum(all.filter(t => t.done)) / sum(all) : 0,
    focus: days.reduce((n, d) => n + (minutes[d] ?? 0), 0), best: days.filter(d => units(d)).sort(better)[0] ?? null,
  };
}
/** The week to look back on now: from Sunday evening until Monday is over, once, and only if something got done. */
export function weekToShow(s, today, evening, seen) {
  const on = weekday(today);
  if (on !== 0 && !(on === 6 && evening)) return null;
  const w = week(s, on ? today : plus(today, -1), today);
  return w.tasksDone && (seen ?? '') < w.start ? w : null;
}
/** Dec 21 – 27, or Dec 28 – Jan 3. */
export function weekText(start) {
  const end = plus(start, 6), say = (d, o) => new Date(Date.parse(d)).toLocaleDateString('en', { ...o, timeZone: 'UTC' });
  return `${say(start, { month: 'short', day: 'numeric' })} \u2013 ${say(end, end.slice(0, 7) === start.slice(0, 7) ? { day: 'numeric' } : { month: 'short', day: 'numeric' })}`;
}

/** Everything the scene needs. */
export function sceneOf(s, now = new Date()) {
  const today = dayKey(now), tasks = tasksOn(s, today), total = tasks.reduce((n, t) => n + t.weight, 0), units = tasks.reduce((n, t) => n + t.weight * share(t), 0);
  const focus = s.focus && tasks.find(t => t.id === s.focus.taskId && !t.done);
  const creep = focus ? focus.weight * (.9 - share(focus)) * Math.min(1, Math.max(0, (now - s.focus.startedAt) / (s.focus.endsAt - s.focus.startedAt))) : 0;
  const hour = now.getHours() + now.getMinutes() / 60, monthAgo = plus(today, -30);
  return {
    progress: total ? Math.min(1, (units + creep) / total) : 0, total: tasks.length, done: tasks.filter(t => t.done).length, focusing: !!focus,
    hour: s.settings.light === 'CLOCK' ? hour : null, scene: s.settings.scene, cairns: s.summits.filter(d => d >= monthAgo && d <= today).length,
    mist: tasks.length && !units ? Math.max(0, Math.min(1, (hour - 14) / 3, 22 - hour)) : 0,
  };
}

const one = (value, of) => of.includes(value) ? value : of[0];
const whole = (v, low, high, or) => Number.isFinite(v) && v >= low && v <= high ? Math.round(v) : or;
const at = v => whole(v, 0, Number.MAX_SAFE_INTEGER, 0);
/** Anything read from outside, made safe: what makes no sense is left out. Null when it isn't Uphill's at all. */
export function clean(json) {
  if (!json || typeof json !== 'object' || !Array.isArray(json.tasks)) return null;
  const list = (v, fn) => Array.isArray(v) ? v.filter(x => x && typeof x === 'object').map(fn).filter(Boolean) : [];
  const title = t => typeof t === 'string' ? t.trim().slice(0, 500) : '';
  const time = v => whole(v, 0, 1439, -1), seen = new Set();
  /** Notes and steps, left out where there are none. */
  const noted = t => {
    const note = typeof t.note === 'string' ? t.note.slice(0, MAX_NOTE) : '';
    const steps = list(t.steps, p => typeof p.text === 'string' && p.text.trim() ? { text: p.text.slice(0, MAX_STEP), done: p.done === true } : null).slice(0, MAX_STEPS);
    return { ...note && { note }, ...steps.length && { steps }, ...at(t.notedAt) && { notedAt: at(t.notedAt) } };
  };
  const map = (v, max) => Object.fromEntries(Object.entries(v && typeof v === 'object' ? v : {}).filter(([k, n]) => +k > 0 && Number.isSafeInteger(+k) && whole(n, 0, max, null) != null));
  const g = json.settings && typeof json.settings === 'object' ? json.settings : {}, f = json.focus;
  const tasks = list(json.tasks, t => {
    if (!Number.isSafeInteger(t.id) || t.id <= 0 || seen.has(t.id) || !title(t.title) || !isDay(t.date)) return null;
    seen.add(t.id);
    const task = { id: t.id, title: title(t.title), weight: whole(t.weight, 1, 3, 2), date: t.date, done: t.done === true, changedAt: at(t.changedAt), tickedAt: at(t.tickedAt) };
    if (time(t.time) >= 0) task.time = time(t.time);
    if (at(t.rank)) task.rank = at(t.rank);
    return Object.assign(task, noted(t));
  });
  return {
    tasks, summits: [...new Set((Array.isArray(json.summits) ? json.summits : []).filter(isDay))].sort(), gone: map(json.gone, Number.MAX_SAFE_INTEGER),
    settingsAt: at(json.settingsAt), focused: map(json.focused, 1440),
    repeats: list(json.repeats, r => Number.isSafeInteger(r.id) && r.id > 0 && title(r.title) && isDay(r.from) && Number.isInteger(r.days)
      ? { id: r.id, title: title(r.title), weight: whole(r.weight, 1, 3, 2), days: r.days & 127, from: r.from, changedAt: at(r.changedAt), ...time(r.time) >= 0 && { time: time(r.time) }, ...noted(r) } : null),
    settings: {
      theme: one(g.theme, ['SYSTEM', 'LIGHT', 'DARK']), light: one(g.light, ['LAMP', 'CLOCK']), scene: one(g.scene, ['MOUNTAIN', 'SNOW', 'DESERT', 'FOREST', 'OCEAN', 'CITY', 'AUTUMN']),
      focusMinutes: whole(g.focusMinutes, 1, 180, 25), dailyCap: whole(g.dailyCap, 1, 99, 5),
    },
    focus: f && tasks.some(t => t.id === f.taskId) && at(f.startedAt) && f.endsAt > f.startedAt ? { taskId: f.taskId, startedAt: f.startedAt, endsAt: f.endsAt } : null,
  };
}

/** What each task of a repeating one starts with, besides its name and weight. */
const told = r => ({ ...r.time >= 0 && { time: r.time }, ...r.note && { note: r.note }, ...r.steps && { steps: r.steps } });

/** Makes the coming days match what repeats. Doing it again changes nothing. */
function withRepeats(s, today) {
  const tasks = s.tasks.flatMap(t => {
    const r = t.done || t.date <= today ? null : s.repeats.find(r => r.id !== t.id && made(r, t) && t.date >= r.from);
    if (!r) return [t];
    if (!(r.days & 1 << weekday(t.date))) return [];
    const { time, note, steps, ...rest } = t;
    return [{ ...rest, title: r.title, weight: r.weight, ...told(r) }];
  });
  const there = new Set(tasks.map(t => t.id));
  for (let i = 0; i < AHEAD; i++) for (const r of s.repeats) {
    const day = plus(today, i), id = idOn(r, day);
    if (r.days & 1 << weekday(day) && day >= r.from && !there.has(id) && !(id in s.gone))
      tasks.push({ id, title: r.title, weight: r.weight, date: day, done: false, changedAt: 0, tickedAt: 0, rank: idOn(r, plus(day, -2)), ...told(r) });
  }
  return { ...s, tasks };
}

function prune(s, today, now) {
  const cutoff = plus(today, -KEEP_DAYS), forget = now - KEEP_GONE, keep = (o, fn) => Object.fromEntries(Object.entries(o).filter(fn));
  return { ...s, tasks: s.tasks.filter(t => t.date >= cutoff), gone: keep(s.gone, ([, t]) => t > forget), repeats: s.repeats.filter(r => r.days || r.changedAt > forget), focused: keep(s.focused, ([k]) => +k > forget - KEEP_FOCUSED) };
}

function withSummits(s, today) {
  const tasks = tasksOn(s, today), others = s.summits.filter(d => d !== today);
  return { ...s, summits: tasks.length && tasks.every(t => t.done) ? [...others, today].sort() : others };
}

/** Notes when each thing changed, for the user's other devices. */
function stamp(before, after, now) {
  const old = new Map(before.tasks.map(t => [t.id, t])), left = new Set(after.tasks.map(t => t.id)), later = was => Math.max(now, (was ?? 0) + 1);
  const same = (a, b) => a && ['title', 'weight', 'date', 'time', 'rank', 'days', 'from'].every(k => a[k] === b[k]);
  const alike = (a, b) => (a?.note ?? '') === (b.note ?? '') && JSON.stringify(a?.steps ?? []) === JSON.stringify(b.steps ?? []);
  /** Apart from the rest, as versions before 1.13 don't know notes and steps. */
  const noted = (was, now) => alike(was, now) ? {} : { notedAt: later(was?.notedAt) };
  const f = before.focus, minutes = f && f !== after.focus ? Math.floor((Math.min(now, f.endsAt) - f.startedAt) / 6e4) : 0;
  return {
    ...after,
    focused: minutes > 0 ? { ...after.focused, [f.startedAt]: minutes } : after.focused,
    repeats: after.repeats.map(r => { const was = before.repeats.find(o => o.id === r.id); return { ...r, ...!same(was, r) && { changedAt: later(was?.changedAt) }, ...noted(was, r) }; }),
    tasks: after.tasks.map(t => { const was = old.get(t.id); return !was ? { ...t, changedAt: now, tickedAt: now, ...noted(null, t) } : { ...t, changedAt: same(was, t) ? was.changedAt : later(was.changedAt), tickedAt: was.done === t.done ? was.tickedAt : later(was.tickedAt), ...noted(was, t) }; }),
    gone: { ...after.gone, ...Object.fromEntries(before.tasks.filter(t => !left.has(t.id)).map(t => [t.id, now])) },
    settingsAt: ['light', 'dailyCap', 'scene'].some(k => before.settings[k] !== after.settings[k]) ? later(before.settingsAt) : before.settingsAt,
  };
}

const KEY = 'uphill';
/** Keeps the tasks in `storage`. `clock` gives the time, so tests can turn it. */
export function openStore(storage, clock = Date.now) {
  let raw = null, state = clean({ tasks: [] }), failed = false;
  const listeners = [], today = () => dayKey(new Date(clock()));
  /** Another tab may have changed them. True if so. */
  function read() {
    let text = null;
    try { text = storage.getItem(KEY); } catch { return false; }
    if (text === raw) return false;
    let next = null;
    try { next = clean(JSON.parse(text)); } catch { /* damaged */ }
    // Kept aside rather than written over.
    if (text != null && !next) try { storage.setItem(KEY + '.damaged', text); } catch { /* full */ }
    raw = text; state = next ?? clean({ tasks: [] });
    return true;
  }
  const tell = () => listeners.forEach(fn => fn(state));
  function commit(fn) {
    const other = read(), day = today(), next = withSummits(withRepeats(prune(fn(state), day, clock()), day), day), text = JSON.stringify(next);
    if (text === JSON.stringify(state)) { if (other) tell(); return; }
    state = next;
    try { storage.setItem(KEY, text); raw = text; failed = false; } catch { failed = true; }
    tell();
  }
  const update = fn => commit(s => stamp(s, fn(s), clock()));
  const edit = (id, change) => update(s => ({ ...s, tasks: s.tasks.map(t => t.id === id ? { ...t, ...change(t) } : t) }));
  /** The task, and the ones to come if it repeats. */
  const editAll = (id, change) => update(s => {
    const task = s.tasks.find(t => t.id === id), r = task && repeatOf(s, task);
    return { ...s, tasks: s.tasks.map(t => t.id === id ? { ...t, ...change } : t), repeats: s.repeats.map(o => o === r ? { ...o, ...change } : o) };
  });
  const repeatFrom = (t, days) => ({ id: t.id, title: t.title, weight: t.weight, days, from: plus(t.date, 1), changedAt: 0, ...told({ ...t, steps: t.steps?.map(p => ({ ...p, done: false })) }) });
  const newId = s => Math.max(clock() * 1000, ...s.tasks.map(t => t.id + 1).filter(id => id < clock() * 1000 + 6e7)) + Math.floor(Math.random() * 1000);
  const without = (s, ids) => ({ ...s, tasks: s.tasks.filter(t => !ids.has(t.id)), focus: s.focus && ids.has(s.focus.taskId) ? null : s.focus });

  const store = {
    get state() { return state; },
    /** True when the browser won't keep anything, as in some private windows. */
    get failed() { return failed; },
    today, onChange: fn => { listeners.push(fn); },
    refresh() { if (read()) tell(); store.settle(); },
    /** A new day's repeating tasks, and a focus session that ran out. */
    settle() {
      commit(s => s);
      const f = state.focus;
      if (f && clock() >= f.endsAt) update(s => ({ ...s, tasks: s.tasks.map(t => t.id === f.taskId ? { ...t, done: true } : t), focus: null }));
    },
    /** With `days` it comes back on those from the day after `day`. */
    add(title, weight, day = today(), time = -1, days = 0) {
      let added = false;
      title = title.trim();
      if (title) update(s => {
        if (tasksOn(s, day).length >= s.settings.dailyCap) return s;
        const task = { id: newId(s), title, weight, date: day, done: false, ...time >= 0 && { time } };
        added = true;
        return { ...s, tasks: [...s.tasks, task], repeats: days ? [...s.repeats, repeatFrom(task, days)] : s.repeats };
      });
      return added;
    },
    toggle: id => update(s => ({ ...s, tasks: s.tasks.map(t => t.id === id ? { ...t, done: !t.done } : t), focus: s.focus?.taskId === id ? null : s.focus })),
    remove: id => update(s => without(s, new Set([id]))),
    rename: (id, title) => { title = title.trim(); if (title) editAll(id, { title }); },
    weigh: (id, weight) => editAll(id, { weight }),
    /** The task's, and those of the ones to come if it repeats. Empty steps are left out. */
    note: (id, note) => editAll(id, { note: note.trim().slice(0, MAX_NOTE) }),
    steps: (id, change) => update(s => {
      const task = s.tasks.find(t => t.id === id), r = task && repeatOf(s, task);
      if (!task) return s;
      const steps = change(task.steps ?? []).map(p => ({ ...p, text: p.text.replace(/\s+/g, ' ').trim().slice(0, MAX_STEP) })).filter(p => p.text).slice(0, MAX_STEPS);
      const put = (o, steps) => { const { steps: old, ...rest } = o; return steps.length ? { ...rest, steps } : rest; };
      return { ...s, tasks: s.tasks.map(t => t === task ? put(t, steps) : t), repeats: s.repeats.map(o => o === r ? put(o, steps.map(p => ({ ...p, done: false }))) : o) };
    }),
    tickStep: (id, i) => edit(id, t => ({ steps: t.steps.map((p, at) => at === i ? { ...p, done: !p.done } : p) })),
    move: (id, date) => edit(id, () => ({ date })),
    /** Puts tasks of one day in this order. They trade places among themselves, so any others stay where they are. */
    arrange: ids => update(s => {
      let last = 0;
      const moving = s.tasks.filter(t => ids.includes(t.id)), places = moving.map(place).sort((a, b) => a - b).map(p => last = Math.max(p, last + 1));
      const ranks = new Map(ids.filter(id => moving.some(t => t.id === id)).map((id, i) => [id, places[i]]));
      return { ...s, tasks: s.tasks.map(t => ranks.has(t.id) && ranks.get(t.id) !== place(t) ? { ...t, rank: ranks.get(t.id) } : t) };
    }),
    repeat: (id, days) => update(s => {
      const task = s.tasks.find(t => t.id === id), old = task && repeatOf(s, task);
      if (!task) return s;
      const from = plus(task.date, 1);
      return { ...s, repeats: old ? s.repeats.map(r => r === old ? { ...r, days, from } : r) : [...s.repeats, repeatFrom(task, days)] };
    }),
    /** Today's task stays; the ones already made for later days go. */
    stopRepeat: id => update(s => { const task = s.tasks.find(t => t.id === id), old = task && repeatOf(s, task); return { ...s, repeats: s.repeats.map(r => r === old ? { ...r, days: 0, from: plus(today(), 1) } : r) }; }),
    /** Unfinished tasks from earlier days onto today, as many as fit; the rest go. */
    carryOver: () => update(s => {
      const day = today(), old = leftovers(s, day).sort((a, b) => a.date < b.date ? 1 : -1), room = Math.max(0, s.settings.dailyCap - tasksOn(s, day).length);
      const moving = new Set(old.slice(0, room).map(t => t.id)), next = without(s, new Set(old.slice(room).map(t => t.id)));
      return { ...next, tasks: next.tasks.map(t => moving.has(t.id) ? { ...t, date: day } : t) };
    }),
    letGo: () => update(s => without(s, new Set(leftovers(s, today()).map(t => t.id)))),
    focus: (taskId, minutes) => update(s => ({ ...s, focus: { taskId, startedAt: clock(), endsAt: clock() + minutes * 6e4 } })),
    stopFocus: () => update(s => ({ ...s, focus: null })),
    set: change => update(s => ({ ...s, settings: { ...s.settings, ...change } })),
    /** For what comes from the user's other devices, which already says when it changed. */
    change: commit,
    save: () => JSON.stringify(state, null, 1),
    /** Replaces everything with a saved copy. False if it isn't one. */
    restore(text) {
      let next = null;
      try { next = clean(JSON.parse(text)); } catch { /* not JSON */ }
      if (next) commit(() => ({ ...next, focus: null }));
      return !!next;
    },
  };
  read(); store.settle();
  return store;
}
