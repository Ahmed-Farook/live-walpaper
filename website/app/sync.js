// Keeps the tasks here the same as in the user's other Uphill apps, through a hidden folder in their own
// Google Drive. The same as Sync.kt and SyncDoc.kt in shared/src/com/uphill/app/data: every device keeps one
// file there and reads the others', so no two ever write the same one.
import { clean } from './store.js';

const LIGHTS = ['LAMP', 'CLOCK'], SCENES = ['MOUNTAIN', 'SNOW', 'DESERT', 'FOREST', 'OCEAN', 'CITY', 'AUTUMN'], FIRST_SHARED_ID = 1e12;

// ---------------------------------------------------------------- what devices tell each other

export const docOf = s => ({
  tasks: s.tasks, gone: s.gone, summits: s.summits, light: s.settings.light, dailyCap: s.settings.dailyCap, settingsAt: s.settingsAt, repeats: s.repeats, focused: s.focused,
  scene: s.settings.scene !== 'MOUNTAIN' || s.settingsAt > 0 ? s.settings.scene : null,
});
const byId = l => [...l].sort((a, b) => a.id - b.id), sorted = o => Object.fromEntries(Object.entries(o).sort(([a], [b]) => a - b));
/** The same content always gives the same text. */
export function encode(d) {
  const time = t => t.time >= 0 ? { time: t.time } : {};
  const noted = t => ({ ...t.note && { note: t.note }, ...t.steps && { steps: t.steps.map(p => ({ text: p.text, done: p.done })) }, ...t.notedAt > 0 && { notedAt: t.notedAt } });
  return JSON.stringify({
    v: 1, tasks: byId(d.tasks).map(t => ({ id: t.id, title: t.title, weight: t.weight, date: t.date, done: t.done, changedAt: t.changedAt, tickedAt: t.tickedAt, ...time(t), ...t.rank > 0 && { rank: t.rank }, ...noted(t) })),
    gone: sorted(d.gone), summits: [...d.summits].sort(), light: d.light, dailyCap: d.dailyCap, settingsAt: d.settingsAt,
    ...d.repeats.length && { repeats: byId(d.repeats).map(r => ({ id: r.id, title: r.title, weight: r.weight, days: r.days, from: r.from, changedAt: r.changedAt, ...time(r), ...noted(r) })) },
    ...Object.keys(d.focused).length && { focused: sorted(d.focused) }, ...d.scene && { scene: d.scene },
  });
}
/** Null for anything damaged, or written by a later version in a way this one doesn't know. */
export function decode(text) {
  let json;
  try { json = JSON.parse(text); } catch { return null; }
  if (json?.v !== 1) return null;
  const s = clean({ ...json, focus: null, settings: { light: json.light, dailyCap: json.dailyCap, scene: json.scene } });
  return s && { ...docOf(s), scene: SCENES.includes(json.scene) ? json.scene : null };
}

/** Compares by each part in turn. Missing ones come first. */
const by = (...parts) => (a, b) => { for (const p of parts) { const x = p(a), y = p(b); if (x !== y) return x < y ? -1 : 1; } return 0; };
const time = t => t.time ?? -1, rest = by(t => t.changedAt, t => t.date, t => t.weight, time, t => t.rank ?? 0, t => t.title), tick = by(t => t.tickedAt, t => t.done);
const rule = by(r => r.changedAt, r => r.days, r => r.weight, r => r.from, time, r => r.title), look = by(d => d.settingsAt, d => LIGHTS.indexOf(d.light), d => d.dailyCap, d => SCENES.indexOf(d.scene));
const stepsKey = t => (t.steps ?? []).map(p => (p.done ? '1' : '0') + p.text + '\n').join(''), notes = by(t => t.notedAt ?? 0, t => t.note ?? '', stepsKey);
/** `t`, with the later one's note and steps. */
function withNotes(t, a, b) {
  const { note, steps, notedAt, ...rest } = t, more = notes(b, a) > 0 ? b : a;
  return { ...rest, ...more.note && { note: more.note }, ...more.steps && { steps: more.steps }, ...more.notedAt && { notedAt: more.notedAt } };
}
const most = (a, b) => { const all = { ...a }; for (const [k, v] of Object.entries(b)) all[k] = Math.max(all[k] ?? 0, v); return all; };

/**
 * Brings in what another device knows. The later change wins, for a tick, for the note and steps, and for
 * the rest of a task separately, and a deleted task stays deleted. The order devices are heard in makes no difference,
 * and hearing the same thing twice changes nothing.
 */
export function merge(s, other) {
  const gone = most(s.gone, other.gone), mine = new Map(s.tasks.map(t => [t.id, t])), theirs = new Map(other.tasks.map(t => [t.id, t]));
  const tasks = [...new Set([...mine.keys(), ...theirs.keys()])].filter(id => !(id in gone)).sort((a, b) => a - b).map(id => {
    const a = mine.get(id), b = theirs.get(id);
    if (!a || !b) return a ?? b;
    const last = rest(b, a) > 0 ? b : a, ticked = tick(b, a) > 0 ? b : a;
    return { ...withNotes(last, a, b), done: ticked.done, tickedAt: ticked.tickedAt };
  });
  const unfinished = new Set(tasks.filter(t => !t.done).map(t => t.date)), repeats = new Map();
  for (const r of [...s.repeats, ...other.repeats]) {
    const was = repeats.get(r.id);
    repeats.set(r.id, was ? withNotes(rule(r, was) > 0 ? r : was, was, r) : r);
  }
  return {
    ...s, tasks, gone, summits: [...new Set([...s.summits, ...other.summits])].filter(d => !unfinished.has(d)).sort(),
    settings: look(other, docOf(s)) > 0 ? { ...s.settings, light: other.light, dailyCap: other.dailyCap, scene: other.scene ?? s.settings.scene } : s.settings,
    settingsAt: Math.max(s.settingsAt, other.settingsAt), repeats: byId(repeats.values()), focused: most(s.focused, other.focused),
    // A task finished or deleted elsewhere needs no more focus here.
    focus: s.focus && tasks.some(t => t.id === s.focus.taskId && (!t.done || mine.get(t.id)?.done)) ? s.focus : null,
  };
}

/** Before the first merge: a task the user had typed on two devices becomes one, and so does what repeats. */
export function join(s, others, now) {
  const equal = (a, b) => a.title.toLowerCase() === b.title.toLowerCase(), part = id => (id + 432e8) % 864e8;
  const known = new Map(others.flatMap(d => d.tasks).map(t => [t.id, t])), free = new Map([...known].filter(([id]) => !s.tasks.some(t => t.id === id && id >= FIRST_SHARED_ID)));
  const theirs = others.flatMap(d => d.repeats).filter(r => r.days), doubles = s.repeats.filter(r => theirs.some(o => o.id !== r.id && equal(o, r))), ids = new Map();
  let next = Math.max(now * 1000, ...s.tasks.map(t => t.id + 1000));
  const tasks = s.tasks.flatMap(t => {
    if (known.has(t.id) && t.id >= FIRST_SHARED_ID) return [t];
    if (!t.done && doubles.some(r => r.id !== t.id && t.id % 864e8 === part(r.id))) return [];
    const same = [...free.values()].find(o => o.date === t.date && equal(o, t));
    let fresh = t;
    if (same) {
      free.delete(same.id);
      fresh = { ...same, done: same.done || t.done, tickedAt: t.done && !same.done ? Math.max(now, same.tickedAt + 1) : same.tickedAt };
    } else if (t.id < FIRST_SHARED_ID) { fresh = { ...t, id: next + Math.floor(Math.random() * 1000) }; next += 1000; }
    ids.set(t.id, fresh.id);
    return [fresh];
  });
  return { ...s, tasks, repeats: s.repeats.filter(r => !doubles.includes(r)), focus: s.focus && { ...s.focus, taskId: ids.get(s.focus.taskId) ?? s.focus.taskId } };
}

// ---------------------------------------------------------------- Google

const GOOGLE = 'https://www.googleapis.com';
export class SignInNeeded extends Error {}
export class Refused extends Error {}
export const problemOf = e => e instanceof SignInNeeded ? 'SIGN_IN' : e instanceof Refused ? 'REFUSED' : 'OFFLINE';

export const within = ms => AbortSignal.timeout?.(ms); // not on the oldest iPhones that can still run this
/** Talks to one part of the user's Google account, with keys from `signIn`, this site's sign-in function. */
export function openGoogle(signIn) {
  let key = '', until = 0;
  async function token(rejected) {
    if (key && key !== rejected && Date.now() < until) return key;
    const response = await fetch(signIn, { method: 'POST', signal: within(15000) });
    if (response.status === 401) throw new SignInNeeded();
    if (!response.ok) throw Error('HTTP ' + response.status);
    const got = await response.json();
    if (!got.token) throw Error('No key');
    key = got.token; until = Date.now() + ((got.seconds || 3600) - 60) * 1000;
    return key;
  }
  async function call(method, path, type, body) {
    for (let rejected; ;) {
      const used = await token(rejected);
      const response = await fetch(GOOGLE + path, { method, body, cache: 'no-store', signal: within(20000), headers: { Authorization: 'Bearer ' + used, ...type && { 'Content-Type': type } } });
      const text = await response.text(), code = response.status;
      if (response.ok) return text;
      if (code === 401) { if (rejected) throw new SignInNeeded(); rejected = used; continue; } // an hour is up; a fresh one will do
      if (code === 404 || code === 429 || code >= 500 || text.includes('ateLimitExceeded')) throw Error('HTTP ' + code);
      console.warn('Google: HTTP', code, text.slice(0, 500));
      throw new Refused();
    }
  }
  return { token, call, forget: () => { key = ''; } };
}
const SIGN_IN = '/api/google', google = openGoogle(SIGN_IN), { call } = google;
const drive = {
  async list() {
    const files = [];
    for (let page = ''; ;) {
      const got = JSON.parse(await call('GET', '/drive/v3/files?spaces=appDataFolder&pageSize=100&orderBy=createdTime&fields=nextPageToken,files(id,name,md5Checksum,modifiedTime)' + page));
      files.push(...got.files ?? []);
      if (!got.nextPageToken) return files;
      page = '&pageToken=' + encodeURIComponent(got.nextPageToken);
    }
  },
  md5: async id => JSON.parse(await call('GET', `/drive/v3/files/${id}?fields=md5Checksum`)).md5Checksum,
  read: id => call('GET', `/drive/v3/files/${id}?alt=media`),
  replace: (id, text) => call('PATCH', `/upload/drive/v3/files/${id}?uploadType=media&fields=id`, 'application/json', text),
  async create(name, text) {
    const edge = 'uphill-' + crypto.randomUUID(), type = 'Content-Type: application/json; charset=UTF-8\r\n\r\n', about = JSON.stringify({ name, parents: ['appDataFolder'] });
    return JSON.parse(await call('POST', '/upload/drive/v3/files?uploadType=multipart&fields=id', 'multipart/related; boundary=' + edge, `--${edge}\r\n${type}${about}\r\n--${edge}\r\n${type}${text}\r\n--${edge}--\r\n`)).id;
  },
  account: async () => JSON.parse(await call('GET', '/drive/v3/about?fields=user(emailAddress)')).user?.emailAddress ?? '',
};

// ---------------------------------------------------------------- when

const KEY = 'uphill.sync', LIST = 30000, CLOSEST = 4, LIVELY_FOR = 5 * 60000;

/** Syncs `store`, whose state is what other apps get, for as long as the page is on screen. */
export function openSync(store, storage) {
  const load = () => { try { return JSON.parse(storage.getItem(KEY)) ?? {}; } catch { return {}; } };
  const save = change => { try { storage.setItem(KEY, JSON.stringify({ ...load(), ...change })); } catch { /* full or blocked */ } };
  const listeners = [], seen = new Map();
  let state = { on: !!load().on, account: load().account ?? '', signingIn: false, syncedAt: 0, problem: null, ready: null };
  let others = [], listedAt = 0, own = null, sent = null, failures = 0, activeAt = Date.now(), triedAt = 0, timer, running = null, known = encode(docOf(store.state));
  const set = change => { state = { ...state, ...change }; listeners.forEach(fn => fn(state)); };
  const forget = () => { others = []; listedAt = 0; own = null; sent = null; };

  async function send() {
    const mine = encode(docOf(store.state));
    if (mine === sent) return;
    await drive.replace(own, mine);
    sent = mine;
  }
  async function exchange() {
    let { device, joined } = load();
    if (!device) save({ device: device = crypto.randomUUID() });
    if (!state.account) { const account = await drive.account(); save({ account }); set({ account }); }
    // What changed here goes first, without waiting to hear what changed elsewhere.
    if (joined && own) await send();
    const now = Date.now();
    if (now - listedAt >= 0 && now - listedAt < LIST) {
      for (const f of others.slice(0, CLOSEST)) {
        const sum = await drive.md5(f.id);
        if (sum === seen.get(f.id)) continue;
        const doc = decode(await drive.read(f.id));
        if (doc) store.change(s => merge(s, doc));
        seen.set(f.id, sum);
      }
      return; // whatever that changed here is sent next, like any other change
    }
    const name = `device-${device}.json`, files = (await drive.list()).filter(f => f.name.startsWith('device-')), me = files.find(f => f.name === name);
    const news = await Promise.all(files.filter(f => f !== me && seen.get(f.id) !== f.md5Checksum).map(async f => [f, decode(await drive.read(f.id))]));
    const docs = news.map(([, doc]) => doc).filter(Boolean);
    if (!load().on) return; // turned off meanwhile
    if (!joined) { store.change(s => join(s, docs, Date.now())); save({ joined: true }); }
    for (const doc of docs) store.change(s => merge(s, doc));
    for (const [f] of news) seen.set(f.id, f.md5Checksum);
    if (me) { if (own !== me.id) { own = me.id; sent = await drive.read(own); } await send(); }
    else { const mine = encode(docOf(store.state)); own = await drive.create(name, mine); sent = mine; }
    others = files.filter(f => f !== me).sort((a, b) => (b.modifiedTime ?? '').localeCompare(a.modifiedTime ?? ''));
    listedAt = now;
  }
  /** One at a time, also among this browser's tabs, which share one file in the Drive. */
  const alone = fn => navigator.locks ? navigator.locks.request('uphill-sync', fn) : fn();
  function now() {
    return running ??= (async () => {
      triedAt = Date.now();
      let problem = null;
      try { await alone(async () => { if (load().on) await exchange(); }); }
      catch (e) { problem = problemOf(e); }
      running = null;
      if (problem) forget(); // whatever went wrong, start from the whole folder next time
      failures = problem ? failures + 1 : 0;
      if (state.on) set({ problem, syncedAt: problem ? state.syncedAt : Date.now() });
      plan(!problem && encode(docOf(store.state)) !== sent ? 250 : undefined);
    })();
  }
  function plan(wait) {
    clearTimeout(timer);
    if (!state.on || state.problem === 'SIGN_IN' || document.hidden) return;
    timer = setTimeout(now, wait ?? (failures ? Math.min(5000 * 2 ** Math.min(failures - 1, 6), 300000) : Date.now() - activeAt < LIVELY_FOR ? 2000 : 5000));
  }
  function returned() {
    activeAt = Date.now(); failures = 0;
    if (state.on && Date.now() - triedAt > 1500) plan(0); else plan();
  }

  store.onChange(s => {
    const mine = encode(docOf(s));
    if (mine === known) return;
    known = mine; activeAt = Date.now();
    if (state.on && !running) plan(250); // several ticks in a row travel together
  });
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) { back(); returned(); }
    // The last change must not wait for the user to come back.
    else { clearTimeout(timer); if (state.on && state.problem !== 'SIGN_IN' && own && encode(docOf(store.state)) !== sent) now(); }
  });
  addEventListener('online', returned);
  // Turned on or off in another tab.
  addEventListener('storage', e => { if (e.key === KEY && !!load().on !== state.on) { forget(); seen.clear(); set({ on: !!load().on, account: load().account ?? '', problem: null, syncedAt: 0 }); plan(0); } });

  /** Google's page took this one's place. Whether it worked is known by whether there is a key now. */
  async function back(came) {
    const leftAt = came ? Date.now() : load().leftAt;
    if (!leftAt || state.signingIn) return;
    if (Date.now() - leftAt > 15 * 60000) return save({ leftAt: 0 });
    set({ signingIn: true });
    try {
      google.forget(); await google.token();
      save({ leftAt: 0, account: '', on: true, ...!load().on && { joined: false } });
      forget(); seen.clear(); failures = 0;
      set({ on: true, account: '', problem: null, syncedAt: 0, signingIn: false });
      plan(0);
    } catch (e) {
      if (e instanceof SignInNeeded) save({ leftAt: 0 });
      set({ signingIn: false });
    }
  }

  back(new URLSearchParams(location.search).get('sync') === 'yes'); plan(0);
  return {
    get state() { return state; },
    onChange: fn => { listeners.push(fn); }, now,
    /** Whether signing in has been set up on this site. */
    async check() {
      if (state.ready != null || state.on) return;
      try { set({ ready: !!(await (await fetch(SIGN_IN + '?ready', { signal: within(8000) })).json()).ready }); } catch { /* no internet: asked again next time */ }
    },
    signIn() { save({ leftAt: Date.now() }); location.href = SIGN_IN; },
    /** Stops here. Every device keeps the tasks it has, and what is in the Drive stays for the others. */
    async turnOff() {
      clearTimeout(timer);
      save({ on: false }); set({ on: false, account: '', problem: null, syncedAt: 0, ready: true });
      await running;
      save({ joined: false, account: '' }); forget(); seen.clear(); google.forget();
      await fetch(SIGN_IN, { method: 'DELETE' }).catch(() => {});
    },
  };
}
