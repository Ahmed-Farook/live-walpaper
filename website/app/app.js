import { climb, paintScene, still } from '/assets/scene.js';
import { openStore, listOn, laterThan, share, leftovers, repeatOf, repeatText, sceneOf, streak, bestStreak, focusByDay, duration, plus, week, weekStart, weekText, weekToShow, weekday, KEEP_DAYS, WEIGHTS, EVERY_DAY, MAX_NOTE, MAX_STEP, MAX_STEPS } from '/app/store.js';
import { readPlan, describe, dayName, timeText } from '/app/quick.js';
import { openSync } from '/app/sync.js';
import { openCalendar, eventsOn, eventTime, isOver, isNow } from '/app/calendar.js';

const $ = id => document.getElementById(id), root = document.documentElement;
let storage;
try { storage = localStorage; storage.getItem('uphill'); } catch { storage = { getItem: () => null, setItem() { throw Error('blocked'); } }; }
const store = openStore(storage), sync = openSync(store, storage), calendar = openCalendar(storage);

// ---------------------------------------------------------------- a tiny way to describe the page

/** An element. `k` names it, so that it stays the same one, with its focus and its text, when the page changes. */
function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props ?? {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on') || k === 'value') el[k] = v; else if (k === 'k') el.dataset.k = v; else el.setAttribute(k, v === true ? '' : v);
  }
  el.append(...kids.flat(9).filter(c => c != null && c !== false));
  return el;
}
const EVENTS = ['onclick', 'onchange', 'oninput', 'onsubmit', 'onkeydown', 'onblur', 'onpointerdown'];
function icon(d) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  svg.setAttribute('viewBox', '0 0 24 24'); svg.setAttribute('aria-hidden', 'true'); path.setAttribute('d', d); svg.append(path);
  return svg;
}
/** Makes el's children like `kids`, changing as little as possible. */
function patch(el, kids) {
  const named = new Map([...el.children].filter(c => c.dataset?.k).map(c => [c.dataset.k, c]));
  let at = el.firstChild;
  for (const kid of kids) {
    const key = kid.dataset?.k, old = key ? named.get(key) : at && !at.dataset?.k ? at : null;
    if (!old || old.nodeName !== kid.nodeName) { el.insertBefore(kid, at); continue; }
    if (old === at) at = at.nextSibling; else el.insertBefore(old, at);
    if (old.nodeType === 3) { if (old.data !== kid.data) old.data = kid.data; continue; }
    for (const { name } of [...old.attributes]) if (!kid.hasAttribute(name) && !(old.nodeName === 'CANVAS')) old.removeAttribute(name);
    for (const { name, value } of kid.attributes) if (old.getAttribute(name) !== value) old.setAttribute(name, value);
    for (const e of EVENTS) old[e] = kid[e];
    if (['INPUT', 'TEXTAREA'].includes(old.nodeName) && old !== document.activeElement && old.value !== kid.value) old.value = kid.value;
    patch(old, [...kid.childNodes]);
  }
  while (at) { const next = at.nextSibling; at.remove(); at = next; }
}

const choice = (label, options, now, pick) => h('div', { class: 'seg', role: 'radiogroup', 'aria-label': label },
  options.map(([value, text]) => h('button', { type: 'button', role: 'radio', 'aria-checked': String(value === now), onclick: () => pick(value) }, text)));
const pill = (text, onclick, main) => h('button', { type: 'button', class: main ? 'pill main' : 'pill', onclick }, text);
const longDay = key => new Date(Date.parse(key)).toLocaleDateString('en', { weekday: 'long', month: 'long', day: 'numeric', timeZone: 'UTC' });
const count = (n, one, many = one + 's') => `${n} ${n === 1 ? one : many}`;

// ---------------------------------------------------------------- where we are

const ua = navigator.userAgent, ios = /iPhone|iPad|iPod/.test(ua) || /Macintosh/.test(ua) && navigator.maxTouchPoints > 1;
const installed = navigator.standalone || matchMedia('(display-mode: standalone)').matches, touch = matchMedia('(pointer: coarse)');
const pages = { home, focus, climbs, settings };
/** Which tasks Home lists; also how many days ahead each list begins. */
const TODAY = 0, TOMORROW = 1, LATER = 2;
let page = 'home', list = TODAY, draft = '', asTyped = false, opened = null, weight = 2, picked = null, custom = {}, month = store.today().slice(0, 7), day = store.today(), monday = weekStart(day), poster = false, wanted = null, allEvents = '', seenWeek = '', prompt = null, hintClosed = false;
try { hintClosed = !!storage.getItem('uphill.hint'); seenWeek = storage.getItem('uphill.week') ?? ''; } catch { /* blocked */ }

function go() {
  page = location.hash.slice(1) in pages ? location.hash.slice(1) : 'home';
  opened = null; custom = {}; day = store.today(); month = day.slice(0, 7);
  monday = wanted ?? weekStart(day); poster = !!wanted; wanted = null;
  if (page === 'settings') sync.check();
  render(); scrollTo(0, 0);
}
let toastTimer;
function toast(text) {
  document.querySelector('.toast')?.remove(); clearTimeout(toastTimer);
  document.body.append(h('div', { class: 'toast', role: 'status' }, text));
  toastTimer = setTimeout(() => document.querySelector('.toast')?.remove(), 4000);
}

// ---------------------------------------------------------------- Home

function home(s) {
  const today = store.today(), on = plus(today, list), tasks = list === LATER ? laterThan(s, plus(today, 1)) : listOn(s, on), cap = s.settings.dailyCap, old = leftovers(s, today), todays = listOn(s, today), back = weekToShow(s, today, new Date().getHours() >= 17, seenWeek);
  return [
    h('header', { class: 'head', k: 'head' }, h('h1', null, 'Today'), h('p', null, longDay(today) + (streak(s, today) ? ` · ${streak(s, today)}-day streak` : ''))),
    h('div', { class: 'steps', k: 'steps', 'aria-hidden': 'true' }, todays.sort((a, b) => b.done - a.done).map(t => h('i', null, h('b', { style: `width:${share(t) * 100}%` })))),
    ios && !installed && !hintClosed && h('section', { class: 'card', k: 'hint' }, h('h2', null, 'Keep Uphill on your Home Screen'),
      h('p', { class: 'note' }, 'Press Share, then Add to Home Screen. Do this before you add your tasks: the Home Screen version starts its own list, and Safari may clear this one if you don\u2019t open it for a week.'),
      pill('Got it', () => { hintClosed = true; try { storage.setItem('uphill.hint', '1'); } catch { /* blocked */ } render(); })),
    store.failed && h('section', { class: 'card', k: 'failed', role: 'alert' }, h('h2', null, 'Your browser isn\u2019t keeping your tasks'), h('p', { class: 'note' }, 'They will be gone when you close this page. A private window or blocked site data is the usual reason.')),
    back && h('section', { class: 'card', k: 'week' }, h('h2', null, 'Look back on your week'), h('p', { class: 'note' }, weekFacts(back)),
      h('div', { class: 'pills' }, pill('Look back', () => { wanted = back.start; saw(back.start); location.hash = 'climbs'; }, true), pill('Not now', () => { saw(back.start); render(); }))),
    old.length > 0 && h('section', { class: 'card', k: 'old' }, h('h2', null, `${old.length} unfinished from before`), h('p', { class: 'note' }, 'Bring them into today, or let them go.'),
      h('div', { class: 'pills' }, pill('Carry over', store.carryOver, true), pill('Let go', store.letGo))),
    h('div', { class: 'days', k: 'days' }, ['Today', 'Tomorrow', 'Later'].map((text, v) => h('button', { type: 'button', 'aria-pressed': String(list === v), onclick: () => { list = v; opened = null; render(); } }, text)), list !== LATER && h('span', null, `${tasks.length} of ${cap}`)),
    list !== LATER && eventCard(on, today),
    !tasks.length && h('p', { class: 'empty', k: 'empty' }, list === LATER ? 'Nothing planned further ahead. Type a task with its day, like \u201CDentist Friday 10am\u201D.' : list ? `What should tomorrow start with? Add up to ${cap}.` : `What would make today a good day? Add up to ${cap}.`),
    h('ul', { id: 'tasks', k: 'tasks' }, tasks.map((t, i) => [list === LATER && t.date !== tasks[i - 1]?.date && h('li', { class: 'when', k: t.date }, dayName(t.date, today)), row(s, t, t.date, tasks)])),
    (list === LATER || tasks.length < cap) && h('form', { id: 'add', k: 'add', onsubmit: submit },
      h('input', { id: 'title', k: 'title', 'aria-label': 'Add a task', placeholder: 'Add a task', maxlength: 200, autocomplete: 'off', enterkeyhint: 'done', value: draft, oninput: e => { draft = e.target.value; if (!draft.trim()) asTyped = false; render(); } }),
      h('button', { type: 'button', class: 'pill', k: 'weight', 'aria-label': 'Weight: ' + WEIGHTS[weight - 1], onclick: () => { weight = weight % 3 + 1; render(); } }, WEIGHTS[weight - 1]),
      h('button', { class: 'icon', k: 'plus', 'aria-label': 'Add the task' }, icon('M11 4h2v7h7v2h-7v7h-2v-7H4v-2h7z'))),
    list !== LATER && tasks.length >= cap ? h('p', { class: 'under', k: 'under' }, list ? 'Tomorrow\u2019s hill is full.' : 'Today\u2019s hill is full. Finish these first.') : understood(s, on)
      ?? h('p', { class: 'under', k: 'under' }, list === LATER ? 'Say when, like \u201CFriday 10am\u201D or \u201CMarch 3\u201D.' : tasks.length < 2 ? 'Try \u201CGym tomorrow 6pm\u201D or \u201CRead every day\u201D.' : touch.matches ? 'Hold a task and drag to reorder it.' : 'Drag a task to reorder it.'),
  ];
}
/** What is on the user's calendar that day: at most three until the rest is asked for, as the tasks are what Home is about. */
function eventCard(on, today) {
  const events = eventsOn(calendar.state.events, on), now = on === today ? Date.now() : 0, coming = events.filter(e => !isOver(e, now)), short = coming.slice(0, 3), whole = allEvents === on;
  if (!events.length) return null;
  return h('section', { class: 'events', k: 'events', 'aria-label': 'Calendar' },
    !short.length && !whole && h('p', null, 'Nothing more on your calendar today'),
    h('ul', null, (whole ? events : short).map(e => h('li', { class: isOver(e, now) ? 'over' : isNow(e, now) ? 'on' : null }, h('span', null, e.title), h('small', null, isNow(e, now) ? 'Now' : eventTime(e, on))))),
    events.length > short.length && h('button', { type: 'button', 'aria-expanded': String(whole), onclick: () => { allEvents = whole ? '' : on; render(); } }, whole ? 'Show less' : `Show all ${events.length}`));
}
/** What the line being typed will become, and the day it will be on. */
function plan(on) {
  const found = draft.trim() ? readPlan(draft, on) : null;
  return { found, use: found && !asTyped ? found : { title: draft.trim(), day: on, time: -1, days: 0 } };
}
/** Shown before it counts. Null for a plain task on the open list, which needs no explaining. */
function understood(s, on) {
  const { found, use } = plan(on), today = store.today(), full = draft.trim() && listOn(s, use.day).length >= s.settings.dailyCap;
  if (!found && !full && !(draft.trim() && list === LATER)) return null;
  return h('div', { class: 'plan', k: 'plan' }, h('p', { role: 'status' }, h('b', null, full ? `${dayName(use.day, today)} is full, with ${s.settings.dailyCap} tasks.` : describe(use, today)),
    use.time >= 0 && !full && h('small', null, sync.state.on ? 'Your other Uphill apps will remind you.' : 'Shown on the task. Only the apps can remind you.')),
    found && h('button', { type: 'button', k: 'typed', onclick: () => { asTyped = !asTyped; render(); $('title')?.focus(); } }, asTyped ? 'Use the date' : 'Keep as typed'));
}
function submit(e) {
  e.preventDefault();
  const on = plus(store.today(), list), { use } = plan(on), typed = draft;
  draft = ''; // before the store changes, which draws the page again
  if (store.add(use.title, weight, use.day, use.time, use.days)) {
    asTyped = false; keep();
    const name = dayName(use.day, store.today());
    if (use.day !== on) toast(`Added for ${use.day <= plus(store.today(), 1) ? name.toLowerCase() : name}.`);
  } else draft = typed;
  const field = $('title');
  if (field) { field.value = draft; field.focus(); }
  render();
}

function row(s, t, on, tasks) {
  const r = repeatOf(s, t), days = r?.days ?? 0, open = opened === t.id, now = s.focus?.taskId === t.id, today = on === store.today();
  const steps = t.steps ?? [], facts = [now && 'Focusing now', WEIGHTS[t.weight - 1], repeatText(days), t.time >= 0 && !t.done && timeText(t.time), steps.length && `${steps.filter(p => p.done).length} of ${count(steps.length, 'step')}`].filter(Boolean).join(' · ');
  const other = today ? plus(on, 1) : store.today(), change = (i, text) => store.steps(t.id, l => l.map((p, at) => at === i ? { ...p, text } : p)), leave = e => { if (e.key === 'Enter') e.target.blur(); };
  return h('li', { class: 'task ' + (t.done ? 'done' : ['light', 'medium', 'heavy'][t.weight - 1]), k: t.id },
    h('div', { class: 'row', onpointerdown: t.done || open || list === LATER ? null : e => grab(e, t.id) },
      h('button', { type: 'button', class: 'check', k: 'check', role: today ? 'checkbox' : null, 'aria-checked': today ? String(t.done) : null, 'aria-keyshortcuts': 'Alt+ArrowUp Alt+ArrowDown',
        onclick: () => today ? store.toggle(t.id) : toast(list === LATER ? 'You can tick this one off on its day.' : 'You can tick this one off tomorrow.'),
        onkeydown: e => {
          if (!e.altKey || !['ArrowUp', 'ArrowDown'].includes(e.key) || t.done || list === LATER) return;
          e.preventDefault();
          const ids = tasks.filter(o => !o.done).map(o => o.id), i = ids.indexOf(t.id), j = i + (e.key === 'ArrowUp' ? -1 : 1);
          if (ids[j]) { [ids[i], ids[j]] = [ids[j], ids[i]]; store.arrange(ids); }
        } }, h('i'), h('span', null, h('b', null, t.title), h('small', { class: now ? 'now' : null }, facts), t.note && !t.done && !open && h('small', { class: 'line' }, t.note))),
      today && !t.done && h('button', { type: 'button', class: 'icon', k: 'play', 'aria-label': `Focus on ${t.title}`, onclick: () => { picked = t.id; location.hash = 'focus'; } }, icon('M7 4.5v15l13-7.5z')),
      h('button', { type: 'button', class: 'icon soft', k: 'more', 'aria-label': `Options for ${t.title}`, 'aria-expanded': String(open), onclick: () => { opened = open ? null : t.id; render(); } }, icon('M5 10a2 2 0 1 1 0 4 2 2 0 0 1 0-4zm7 0a2 2 0 1 1 0 4 2 2 0 0 1 0-4zm7 0a2 2 0 1 1 0 4 2 2 0 0 1 0-4z'))),
    steps.length > 0 && !t.done && !open && h('ul', { class: 'parts', k: 'parts' }, steps.map((p, i) => h('li', null, today
      ? h('button', { type: 'button', role: 'checkbox', 'aria-checked': String(p.done), onclick: () => store.tickStep(t.id, i) }, h('i'), h('span', null, p.text))
      : h('div', null, h('i'), h('span', null, p.text))))),
    open && h('div', { class: 'box', k: 'box' },
      h('input', { class: 'field', k: 'name', 'aria-label': 'Task name', value: t.title, maxlength: 200, enterkeyhint: 'done', onchange: e => { store.rename(t.id, e.target.value); if (!e.target.value.trim()) e.target.value = t.title; }, onkeydown: leave }),
      h('textarea', { class: 'field', k: 'note', 'aria-label': 'Note', placeholder: 'Add a note', rows: Math.min(5, (t.note ?? '').split('\n').length), maxlength: MAX_NOTE, value: t.note ?? '', onchange: e => store.note(t.id, e.target.value) }),
      h('div', { class: 'edit', k: 'edit' }, steps.map((p, i) => h('div', { k: 'step' + i, class: p.done ? 'on' : null }, h('i'),
        h('input', { k: 'text', 'aria-label': `Step ${i + 1}`, value: p.text, maxlength: MAX_STEP, enterkeyhint: 'done', onchange: e => change(i, e.target.value), onkeydown: leave }),
        h('button', { type: 'button', class: 'icon soft', k: 'gone', 'aria-label': `Remove step ${i + 1}`, onclick: () => store.steps(t.id, l => l.filter((_, at) => at !== i)) }, icon('M18.300 7.100 16.900 5.700 12 10.600 7.100 5.700 5.700 7.100 10.600 12l-4.900 4.900 1.400 1.400 4.900-4.900 4.900 4.900 1.400-1.400L13.400 12z')))),
        steps.length < MAX_STEPS && h('input', { k: 'fresh', 'aria-label': 'New step', placeholder: steps.length ? 'Add a step' : 'Break it into small steps', maxlength: MAX_STEP, enterkeyhint: 'done', onchange: addStep(t.id), onkeydown: e => { if (e.key === 'Enter') addStep(t.id)(e); } })),
      !t.done && choice('Weight', WEIGHTS.map((w, i) => [i + 1, w]), t.weight, w => store.weigh(t.id, w)),
      h('h3', null, 'Repeat', days === EVERY_DAY ? h('span', { class: 'note' }, 'Every day') : pill('Every day', () => store.repeat(t.id, EVERY_DAY))),
      h('div', { class: 'week', role: 'group', 'aria-label': 'Repeat on' }, ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'].map((name, i) =>
        h('button', { type: 'button', 'aria-pressed': String(!!(days & 1 << i)), 'aria-label': name, onclick: () => days ^ 1 << i ? store.repeat(t.id, days ^ 1 << i) : store.stopRepeat(t.id) }, name[0]))),
      h('div', { class: 'pills' }, days ? [
        !t.done && pill(['Skip today', 'Skip tomorrow', 'Skip this day'][list], () => store.remove(t.id)), pill('Stop repeating', () => store.stopRepeat(t.id)),
      ] : [
        !t.done && pill(today ? 'Move to tomorrow' : 'Move to today', () => {
          if (listOn(store.state, other).length >= s.settings.dailyCap) return toast(today ? 'Tomorrow\u2019s hill is full.' : 'Today\u2019s hill is full.');
          opened = null; store.move(t.id, other);
        }), pill('Delete', () => store.remove(t.id)),
      ])));
}

/** The cursor stays in the field, ready for the next one. */
const addStep = id => e => {
  const text = e.target.value;
  e.target.value = '';
  if (text.trim()) store.steps(id, l => [...l, { text, done: false }]);
};

// ---------------------------------------------------------------- dragging

let held = null, dropped = 0;
/** With a mouse a task moves straight away; with a finger only after a moment, as otherwise the page scrolls. */
function grab(e, id) {
  if (e.button || held || e.target.closest('.icon')) return;
  const start = { x: e.clientX, y: e.clientY }, mouse = e.pointerType === 'mouse', pointer = e.pointerId, li = e.currentTarget.closest('li');
  let timer = mouse ? 0 : setTimeout(lift, 380);
  const move = ev => {
    if (ev.pointerId !== pointer) return;
    const far = Math.hypot(ev.clientX - start.x, ev.clientY - start.y);
    if (!held) { if (mouse && far > 5) lift(); else if (!mouse && far > 9) return stop(); else return; }
    held.y = ev.clientY; follow();
  };
  const stop = () => { clearTimeout(timer); for (const [n, f] of [['pointermove', move], ['pointerup', drop], ['pointercancel', cancel]]) removeEventListener(n, f); };
  const cancel = ev => { if (ev.pointerId === pointer) { stop(); finish(false); } }, drop = ev => { if (ev.pointerId === pointer) { stop(); finish(true); } };
  function lift() {
    const rows = [...$('tasks').children].filter(r => !r.classList.contains('done'));
    if (rows.length < 2 || !li.isConnected) return stop();
    opened = null; render();
    held = { id, li, y: start.y, from: start.y, scroll: scrollY, rows: rows.map(r => ({ li: r, id: +r.dataset.k, top: r.offsetTop, height: r.offsetHeight })), order: null };
    li.classList.add('held'); $('tasks').classList.add('sorting');
    if (!mouse) navigator.vibrate?.(12);
    follow(); edge();
  }
  addEventListener('pointermove', move); addEventListener('pointerup', drop); addEventListener('pointercancel', cancel);
}
function follow() {
  const { rows, li } = held, me = rows.find(r => r.li === li), shift = held.y - held.from + scrollY - held.scroll, top = me.top + shift;
  li.style.transform = `translateY(${shift}px)`;
  // It takes another's place once it covers half of it.
  const others = rows.filter(r => r !== me), at = others.filter(r => r.top < me.top ? top >= r.top + r.height / 2 : top + me.height > r.top + r.height / 2).length;
  others.forEach((r, i) => { const down = r.top < me.top && i >= at, up = r.top > me.top && i < at; r.li.style.transform = down ? `translateY(${me.height}px)` : up ? `translateY(${-me.height}px)` : ''; });
  held.order = others.map(r => r.id); held.order.splice(at, 0, me.id);
}
/** Near the top or bottom the page scrolls on by itself. */
function edge() {
  if (!held) return;
  const by = held.y < 90 ? (held.y - 90) / 6 : held.y > innerHeight - 130 ? (held.y - innerHeight + 130) / 6 : 0, was = scrollY;
  if (by) { scrollBy(0, by); if (scrollY !== was) follow(); }
  requestAnimationFrame(edge);
}
function finish(keepOrder) {
  if (!held) return;
  const { rows, order } = held;
  held = null; dropped = performance.now();
  $('tasks')?.classList.remove('sorting');
  rows.forEach(r => { r.li.style.transform = ''; r.li.classList.remove('held'); });
  if (keepOrder) store.arrange(order);
  render();
}
// Letting go is not a click, and a finger that holds a task must not scroll the page or open a menu.
addEventListener('click', e => { if (performance.now() - dropped < 300 && e.target.closest('#tasks')) { e.preventDefault(); e.stopPropagation(); } }, true);
addEventListener('touchmove', e => { if (held) e.preventDefault(); }, { passive: false });
addEventListener('contextmenu', e => { if (e.target.closest('.row') && touch.matches) e.preventDefault(); });
addEventListener('keydown', e => { if (e.key === 'Escape') { if (held) finish(false); else if (opened) { opened = null; render(); } } });

// ---------------------------------------------------------------- Focus

const clockText = ms => { const n = Math.max(0, Math.ceil(ms / 1000)), m = Math.floor(n / 60); return `${m}:${String(n % 60).padStart(2, '0')}`; };
function focus(s) {
  const f = s.focus, open = listOn(s, store.today()).filter(t => !t.done), minutes = s.settings.focusMinutes;
  const task = f ? s.tasks.find(t => t.id === f.taskId) : open.find(t => t.id === picked) ?? open[0];
  const ring = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  ring.setAttribute('viewBox', '0 0 200 200'); ring.setAttribute('aria-hidden', 'true');
  const share = f ? (Date.now() - f.startedAt) / (f.endsAt - f.startedAt) : 0;
  ring.innerHTML = `<circle cx="100" cy="100" r="94"/><circle class="left" cx="100" cy="100" r="94" pathLength="1" style="stroke-dashoffset:${Math.min(1, share).toFixed(4)}"/>`;
  return [
    h('header', { class: 'head', k: 'head' }, h('h1', null, 'Focus'), h('p', null, f ? 'The climber keeps pushing until the timer ends' : 'One task at a time')),
    h('div', { class: 'ring', k: 'ring' }, ring, h('p', null, h('b', { role: 'timer' }, clockText(f ? f.endsAt - Date.now() : minutes * 6e4)), h('span', null, task?.title ?? 'Nothing to focus on'))),
    f ? h('button', { type: 'button', class: 'go', k: 'go', onclick: store.stopFocus }, 'End session')
      : h('button', { type: 'button', class: 'go', k: 'go', disabled: !task, onclick: () => store.focus(task.id, minutes) }, `Start ${minutes}-minute focus`),
    !f && h('section', { class: 'part', k: 'length' }, h('h2', null, 'Length'), number('focusMinutes', [15, 25, 45, 60], minutes, 'min', 1, 180)),
    !f && h('section', { class: 'part', k: 'pick' }, h('h2', null, 'Task'), open.length ? h('div', { class: 'pick', role: 'radiogroup', 'aria-label': 'Task' }, open.map(t =>
      h('button', { type: 'button', role: 'radio', k: t.id, 'aria-checked': String(t === task), onclick: () => { picked = t.id; render(); } }, h('span', null, t.title), h('small', null, WEIGHTS[t.weight - 1]))))
      : h('p', { class: 'note' }, 'Everything is done, or nothing is planned yet. Add a task on Home first.')),
    h('p', { class: 'under', k: 'under' }, f ? 'The task is ticked when the time is up, also if you close this page and come back later.' : ''),
  ];
}

/** A few numbers to choose from, or any other. */
function number(key, options, now, unit, low, high, advice) {
  const other = custom[key] || !options.includes(now), done = e => {
    const n = Math.round(+e.target.value);
    if (n >= low && n <= high) store.set({ [key]: n }); else { e.target.value = now; toast(`Choose a number from ${low} to ${high}.`); }
  };
  return h('div', null,
    choice(unit, [...options.map(n => [n, unit === 'min' ? `${n} min` : String(n)]), ['other', 'Other']], other ? 'other' : now, n => {
      custom[key] = n === 'other';
      if (n !== 'other') store.set({ [key]: n });
      render(); if (n === 'other') $(key)?.select();
    }),
    other && h('label', { class: 'custom', k: 'custom' }, h('input', { id: key, k: key, type: 'number', inputmode: 'numeric', min: low, max: high, value: now, onchange: done, onkeydown: e => { if (e.key === 'Enter') e.target.blur(); } }), unit === 'min' ? 'minutes' : unit),
    advice && h('p', { class: 'note', k: 'advice' }, advice));
}

// ---------------------------------------------------------------- Climbs

function saw(start) { seenWeek = start; try { storage.setItem('uphill.week', start); } catch { /* blocked */ } }
const daysFinished = w => count(w.finished.length, 'day') + ' finished';
const weekFacts = w => !w.tasksDone && !w.finished.length && !w.focus ? 'Nothing finished yet' : [daysFinished(w), count(w.tasksDone, 'task') + ' done', w.focus && `${duration(w.focus)} of focus`].filter(Boolean).join(' · ');
/** One week in a line, which opens into a picture to keep or share. */
function weekLook(s, today, first) {
  const w = week(s, monday, today), earliest = weekStart([first, plus(today, 6 - KEEP_DAYS)].sort()[1]), by = n => () => { monday = plus(monday, n); render(); };
  const name = today <= plus(monday, 6) ? 'This week' : today <= plus(monday, 13) ? 'Last week' : weekText(monday), open = poster && w.tasksDone > 0;
  return h('section', { class: 'card', k: 'week' }, h('div', { class: 'month' }, h('div', null, h('h2', null, name)),
    h('button', { type: 'button', class: 'icon', 'aria-label': 'Earlier week', disabled: monday <= earliest, onclick: by(-7) }, icon('M15.5 4 17 5.5 10.5 12l6.5 6.5-1.5 1.5-8-8z')),
    h('button', { type: 'button', class: 'icon', 'aria-label': 'Later week', disabled: monday >= weekStart(today), onclick: by(7) }, icon('M8.500 4 7 5.500 13.500 12 7 18.500 8.500 20l8-8z'))),
    h('p', { class: 'note', k: 'facts' }, weekFacts(w)),
    open && h('canvas', { id: 'poster', k: 'poster', width: 1080, height: 1350, role: 'img', 'aria-label': `${weekText(monday)}: ${weekFacts(w)}` }),
    w.tasksDone > 0 && h('div', { class: 'pills', k: 'do' }, open ? [canShare() && pill('Share', sharePoster, true), pill('Save picture', savePoster, !canShare()), pill('Close', () => { poster = false; render(); })] : pill('Look back', () => { poster = true; render(); }, true)));
}
const LAMPS = { MOUNTAIN: ['#140c07', '#f7eee1', '#f2a33a'], SNOW: ['#17243a', '#eef4fc', '#a9c8f0'], DESERT: ['#35120c', '#ffebd6', '#ffa35c'], FOREST: ['#10231a', '#edf5e6', '#b4d46a'], OCEAN: ['#0a2836', '#e9f6f5', '#7fd0cf'], CITY: ['#231b33', '#f5edf3', '#ffb48c'], AUTUMN: ['#32150b', '#fff0da', '#ffb93f'] };
const NIGHT = ['#141b33', '#e8eefb', '#9db5e8'], DAWN = ['#3b2238', '#ffede4', '#ffa98f'], DAY = ['#fff4dc', '#2a1608', '#a8570f'], DUSK = ['#3a1209', '#ffe9d2', '#ff9a52'];
const hourColors = hour => hour < 5.5 || hour >= 19.5 ? NIGHT : hour < 7.75 ? DAWN : hour < 17.25 ? DAY : DUSK;
/** The week as a poster, 360 units wide and saved at three times that; the apps draw the same one (WeekLook.kt). */
function drawPoster(canvas, s) {
  const w = week(s, monday, store.today()), f = sceneOf(s), [bg, text, accent] = f.hour == null ? LAMPS[f.scene] : hourColors(f.hour), c = canvas.getContext('2d');
  c.setTransform(3, 0, 0, 3, 0, 0); c.fillStyle = bg; c.fillRect(0, 0, 360, 450);
  c.save(); c.beginPath(); c.rect(0, 0, 360, 250); c.clip(); paintScene(c, 360, 250, { progress: w.share, hour: f.hour, cairns: w.finished.length, scene: f.scene, pushing: w.share < 1 }); c.restore();
  const say = (words, x, y, size, weight, color, align = 'left', alpha = 1) => { c.globalAlpha = alpha; c.fillStyle = color; c.textAlign = align; c.font = `${weight} ${size}px system-ui, -apple-system, "Segoe UI", Roboto, sans-serif`; c.fillText(words, x, y); c.globalAlpha = 1; };
  say(daysFinished(w), 22, 288, 23, 700, text); say(weekText(monday), 338, 288, 13, 400, text, 'right', .72);
  for (let i = 0; i < 7; i++) {
    const x = 38 + i * 284 / 6, y = 322;
    c.beginPath(); c.arc(x, y, w.finished.includes(plus(monday, i)) ? 16 : 15.25, 0, Math.PI * 2);
    if (w.finished.includes(plus(monday, i))) { c.fillStyle = accent; c.fill(); c.strokeStyle = bg; c.lineWidth = 2.2; c.lineCap = c.lineJoin = 'round'; c.beginPath(); c.moveTo(x - 6, y + .5); c.lineTo(x - 2, y + 4.5); c.lineTo(x + 6.5, y - 4.5); c.stroke(); }
    else { c.globalAlpha = .35; c.strokeStyle = text; c.lineWidth = 1.5; c.stroke(); c.globalAlpha = 1; say('MTWTFSS'[i], x, y + 4.6, 13, 500, text, 'center', .72); }
  }
  const clock = m => m < 60 ? `${m}m` : `${Math.floor(m / 60)}h${m % 60 ? ` ${m % 60}m` : ''}`;
  const figures = [[String(w.tasksDone), w.tasksDone === 1 ? 'task done' : 'tasks done'], w.focus && [clock(w.focus), 'of focus'], w.best && [new Date(Date.parse(w.best)).toLocaleDateString('en', { weekday: 'short', timeZone: 'UTC' }), 'best day']].filter(Boolean);
  figures.forEach(([number, label], i) => { const x = 22 + i * (316 + 12) / figures.length; say(number, x, 372, 20, 700, accent); say(label, x, 390, 12, 400, text, 'left', .72); });
  say('Uphill', 22, 432, 12, 700, text); say('getuphill.vercel.app', 338, 432, 12, 400, text, 'right', .72);
}
const posterFile = () => new Promise(r => $('poster').toBlob(b => r(b && new File([b], `Uphill week ${monday}.png`, { type: 'image/png' })), 'image/png'));
const canShare = () => { try { return touch.matches && !!navigator.canShare?.({ files: [new File([''], 'a.png', { type: 'image/png' })] }); } catch { return false; } };
async function sharePoster() { const file = await posterFile(); try { if (file) await navigator.share({ files: [file] }); } catch (e) { if (e.name !== 'AbortError') toast('It couldn\u2019t be shared. Try saving it.'); } }
async function savePoster() { const file = await posterFile(); if (file) download(file, file.name); else toast('It couldn\u2019t be saved. Try again.'); }

function climbs(s) {
  const today = store.today(), minutes = focusByDay(s), inMonth = s.summits.filter(d => d.startsWith(month)).length, focused = Object.entries(minutes).reduce((n, [d, m]) => n + (d.startsWith(month) ? m : 0), 0);
  const oldest = [today, ...s.summits, ...Object.keys(minutes), ...s.tasks.map(t => t.date)].sort()[0], first = oldest.slice(0, 7), [y, m] = month.split('-').map(Number);
  const length = new Date(Date.UTC(y, m, 0)).getUTCDate(), turn = by => () => { month = new Date(Date.UTC(y, m - 1 + by, 1)).toISOString().slice(0, 7); render(); };
  const tasks = listOn(s, day), sum = (n, text) => h('div', null, h('b', null, String(n)), text);
  return [
    h('header', { class: 'head', k: 'head' }, h('h1', null, 'Climbs'), h('p', null, s.summits.length ? 'Every day you reached the top' : 'Finish every task of a day and it shows up here')),
    h('div', { class: 'sums', k: 'sums' }, sum(streak(s, today), 'day streak'), sum(bestStreak(s), 'best streak'), sum(s.summits.length, s.summits.length === 1 ? 'day finished' : 'days finished')),
    weekLook(s, today, oldest),
    h('div', { class: 'month', k: 'month' }, h('div', null, h('h2', null, new Date(Date.UTC(y, m - 1, 1)).toLocaleDateString('en', { month: 'long', year: 'numeric', timeZone: 'UTC' })), h('p', { class: 'note' }, count(inMonth, 'day') + ' finished' + (focused ? ` · ${duration(focused)} of focus` : ''))),
      h('button', { type: 'button', class: 'icon', 'aria-label': 'Earlier month', disabled: month <= first, onclick: turn(-1) }, icon('M15.5 4 17 5.5 10.5 12l6.5 6.5-1.5 1.5-8-8z')),
      h('button', { type: 'button', class: 'icon', 'aria-label': 'Later month', disabled: month >= today.slice(0, 7), onclick: turn(1) }, icon('M8.500 4 7 5.500 13.500 12 7 18.500 8.500 20l8-8z'))),
    h('div', { class: 'cal', k: 'cal' }, [...'MTWTFSS'].map(d => h('span', { 'aria-hidden': 'true' }, d)), Array.from({ length }, (_, i) => {
      const key = `${month}-${String(i + 1).padStart(2, '0')}`, full = s.summits.includes(key), some = !full && listOn(s, key).some(t => t.done);
      return h('button', { type: 'button', k: key, style: i ? null : `grid-column:${weekday(key) + 1}`, class: [full && 'full', some && 'some', key === today && 'today'].filter(Boolean).join(' '), 'aria-pressed': String(key === day), disabled: key > today,
        'aria-label': `${longDay(key)}, ${full ? 'finished' : some ? 'partly done' : 'not finished'}`, onclick: () => { day = key; render(); } }, String(i + 1));
    })),
    h('section', { class: 'card', k: 'day' }, h('h2', null, day === today ? 'Today' : longDay(day)),
      h('p', { class: 'note' }, [s.summits.includes(day) ? 'Reached the top' : tasks.length ? `${tasks.filter(t => t.done).length} of ${tasks.length} done` : 'No finished climb', minutes[day] && `${duration(minutes[day])} of focus`].filter(Boolean).join(' · ')),
      tasks.length > 0 && h('ul', { class: 'log' }, tasks.map(t => h('li', { class: t.done ? 'yes' : null }, t.title)))),
  ];
}

// ---------------------------------------------------------------- Settings

function settings(s) {
  const g = s.settings, part = (k, title, note, ...kids) => h('section', { class: 'part', k }, h('h2', null, title), kids, note && h('p', { class: 'note', k: 'note' }, note));
  return [
    h('header', { class: 'head', k: 'head' }, h('h1', null, 'Settings')),
    part('theme', 'Appearance', null, choice('Appearance', [['SYSTEM', 'System'], ['LIGHT', 'Light'], ['DARK', 'Dark']], g.theme, theme => store.set({ theme }))),
    part('scene', 'Scene', null, h('div', { class: 'scenes', role: 'radiogroup', 'aria-label': 'Scene' }, [['MOUNTAIN', 'Mountain'], ['SNOW', 'Snow'], ['DESERT', 'Desert'], ['FOREST', 'Forest'], ['OCEAN', 'Ocean'], ['CITY', 'City'], ['AUTUMN', 'Autumn']].map(([v, text]) =>
      h('button', { type: 'button', role: 'radio', 'aria-checked': String(v === g.scene), onclick: () => store.set({ scene: v }) }, h('div', null, h('canvas', { 'data-scene': v, 'aria-hidden': 'true' })), text)))),
    part('light', 'Scene light', 'Same all day keeps each scene in one steady light. Follow the clock shifts from dawn to moonlight.', choice('Scene light', [['LAMP', 'Same all day'], ['CLOCK', 'Follow the clock']], g.light, light => store.set({ light }))),
    part('cap', 'Tasks per day', null, number('dailyCap', [3, 5, 7, 10], g.dailyCap, 'tasks', 1, 99,
      g.dailyCap > 10 ? 'That\u2019s a lot for one day. A long list can leave you feeling overloaded, so 10 or fewer usually works better.' : 'A short list keeps the hill meaningful.')),
    syncing(part), eventSettings(part),
    part('copy', 'Your tasks', sync.state.on ? 'Your tasks are kept in this browser, with a copy in your Google Drive.' : 'Your tasks are kept in this browser only, and clearing its data deletes them, so save a copy now and then.',
      h('div', { class: 'pills' }, pill('Save a copy', saveCopy), !sync.state.on && pill('Restore a copy', () => $('file').click()), h('input', { id: 'file', k: 'file', type: 'file', accept: '.json,application/json', hidden: true, onchange: restore }))),
    !installed && (ios || prompt) && part('install', 'Install', ios ? 'Press Share in Safari, then Add to Home Screen. Uphill then opens like an app, also without internet. It starts its own list there: save a copy first and restore it there to bring your tasks along.' : null,
      prompt && h('div', { class: 'pills' }, pill('Install Uphill', async () => { const p = prompt; prompt = null; await p.prompt(); render(); }, true))),
    part('apps', 'Uphill apps', ios ? 'There is no iPhone app. The apps for Android, Windows and Mac add reminders, a live wallpaper and widgets.' : 'The apps for Android, Windows and Mac add reminders, a live wallpaper and widgets.',
      h('div', { class: 'pills' }, h('a', { class: 'pill', href: '/#download' }, 'See the apps'), h('a', { class: 'pill', href: '/privacy/' }, 'Privacy'))),
  ];
}
/** Left out where signing in hasn't been set up. */
function syncing(part) {
  const y = sync.state;
  if (!y.on) return (y.ready || y.signingIn) && part('sync', 'Sync', 'Keeps your tasks the same as in your other Uphill apps, through your own Google Drive. Uphill gets a hidden folder there, and can\u2019t see your other files. It still works without internet and catches up later.',
    h('div', { class: 'pills' }, y.signingIn ? h('span', { class: 'note' }, 'Connecting to Google') : pill('Continue with Google', signIn, true)));
  const minutes = Math.floor((Date.now() - y.syncedAt) / 6e4), news = y.problem === 'SIGN_IN' ? 'Google wants you to sign in again.'
    : y.problem === 'OFFLINE' ? 'Can\u2019t reach Google Drive. Your changes are safe and will sync later.' : y.problem === 'REFUSED' ? 'Google Drive refused. Try turning sync off and on again.'
    : !y.syncedAt ? 'Syncing' : minutes < 1 ? 'Synced just now' : minutes < 60 ? `Synced ${minutes} min ago` : 'Synced a while ago';
  return part('sync', 'Sync', null, h('div', { class: 'account' }, h('div', null, h('b', null, y.account || 'On'), h('p', { class: 'note', role: 'status' }, news)),
    y.problem === 'SIGN_IN' && pill('Sign in', signIn, true), pill('Turn off', sync.turnOff)));
}
const readsOnly = 'Shows today\u2019s and tomorrow\u2019s events above your tasks. Uphill only reads titles and times from your main calendar. It can\u2019t change anything there, and the events stay in this browser.';
function eventSettings(part) {
  const c = calendar.state, connect = () => { if (navigator.onLine === false) toast('Signing in needs the internet.'); else calendar.signIn(); };
  if (!c.on) return (sync.state.ready || sync.state.on || c.signingIn) && part('calendar', 'Google Calendar', readsOnly,
    h('div', { class: 'pills' }, c.signingIn ? h('span', { class: 'note' }, 'Connecting to Google') : pill('Connect Google Calendar', connect)));
  const minutes = Math.floor((Date.now() - c.at) / 6e4), news = c.problem === 'SIGN_IN' ? 'Google wants you to sign in again.'
    : c.problem === 'OFFLINE' ? 'Can\u2019t reach Google Calendar. You see your events as they were last time.' : c.problem === 'REFUSED' ? 'Google Calendar refused. Try turning it off and on again.'
    : !c.at ? 'Getting your events' : minutes < 1 ? 'Updated just now' : minutes < 60 ? `Updated ${minutes} min ago` : 'Updated a while ago';
  return part('calendar', 'Google Calendar', 'Turn it on once on each device where you want to see your events.', h('div', { class: 'account' }, h('div', null, h('b', null, c.account || 'On'), h('p', { class: 'note', role: 'status' }, news)),
    c.problem === 'SIGN_IN' && pill('Sign in', connect, true), pill('Turn off', calendar.turnOff)));
}
function signIn() { if (navigator.onLine === false) toast('Signing in needs the internet.'); else sync.signIn(); }
function saveCopy() { download(new Blob([store.save()], { type: 'application/json' }), `uphill-${store.today()}.json`); }
function download(blob, name) {
  const link = h('a', { href: URL.createObjectURL(blob), download: name });
  document.body.append(link); link.click(); link.remove(); setTimeout(() => URL.revokeObjectURL(link.href), 60000);
}
async function restore(e) {
  const file = e.target.files[0]; e.target.value = '';
  if (!file) return;
  const n = store.state.tasks.length;
  if (n && !confirm(`This replaces the ${count(n, 'task')} here with the ones in the copy. Go on?`)) return;
  toast(store.restore(await file.text()) ? 'Your tasks are back.' : 'That file isn\u2019t a copy from Uphill, so nothing changed.');
}

// ---------------------------------------------------------------- drawing

const start = sceneOf(store.state), scene = climb($('climb'), start), calm = matchMedia('(prefers-reduced-motion: reduce)');
function show(s) {
  const f = sceneOf(s), percent = Math.round(f.progress * 100), wide = innerWidth >= 860;
  scene.set(f);
  const words = !f.total ? 'Resting in the valley' : f.done === f.total ? 'Summit reached' : `${f.done} of ${f.total} done`;
  patch($('score'), wide && f.total ? [h('b', null, percent + '%'), document.createTextNode(words)] : [document.createTextNode(f.total && f.done < f.total ? `${percent}% up · ${words}` : words)]);
  document.title = s.focus ? `${clockText(s.focus.endsAt - Date.now())} Uphill` : 'Uphill';
}
function render() {
  if (held) return;
  const s = store.state, list = $('tasks'), was = new Map([...list?.children ?? []].map(r => [r.dataset.k, r.getBoundingClientRect().top + scrollY]));
  document.body.dataset.view = page;
  if (s.settings.theme === 'SYSTEM') delete root.dataset.theme; else root.dataset.theme = s.settings.theme.toLowerCase();
  document.querySelector('meta[name=theme-color]').content = getComputedStyle(root).getPropertyValue('--bg').trim();
  document.querySelectorAll('.tabs a').forEach(a => a.hash === '#' + page ? a.setAttribute('aria-current', 'page') : a.removeAttribute('aria-current'));
  patch($('main'), pages[page](s).filter(Boolean));
  show(s);
  // A ticked task slides down to the finished ones instead of jumping there.
  if (!calm.matches && performance.now() - dropped > 50) for (const r of $('tasks')?.children ?? []) {
    const by = was.has(r.dataset.k) ? was.get(r.dataset.k) - r.getBoundingClientRect().top - scrollY : 0;
    if (Math.abs(by) > 1) r.animate([{ transform: `translateY(${by}px)` }, { transform: 'none' }], { duration: 260, easing: 'cubic-bezier(.2,.7,.2,1)' });
  }
  const f = sceneOf(s);
  if ($('poster')) drawPoster($('poster'), s);
  document.querySelectorAll('canvas[data-scene]').forEach(c => still(c, { ...f, scene: c.dataset.scene }));
}

/** Asks the browser not to throw the tasks away when it runs out of room. */
let asked = false;
function keep() { if (!asked) { asked = true; navigator.storage?.persist?.().catch(() => {}); } }

store.onChange(render);
let told = '';
sync.onChange(y => { const now = JSON.stringify({ ...y, syncedAt: Math.floor((Date.now() - y.syncedAt) / 6e4) }); if (now !== told) { told = now; if (page === 'settings') render(); } });
calendar.onChange(() => { if (page === 'home' || page === 'settings') render(); });
addEventListener('hashchange', go);
addEventListener('resize', () => show(store.state));
addEventListener('storage', () => store.refresh());
addEventListener('beforeinstallprompt', e => { e.preventDefault(); prompt = e; if (page === 'settings') render(); });
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', render);
document.addEventListener('visibilitychange', () => { if (!document.hidden) { store.refresh(); tick(); } });
let last = store.today(), beats = 0;
function tick() {
  const f = store.state.focus;
  store.settle();
  if (f && !store.state.focus) { const t = store.state.tasks.find(t => t.id === f.taskId); if (t?.done) toast(`${t.title} is done.`); }
  if (last !== store.today()) { last = store.today(); list = TODAY; opened = null; render(); }
  else if (store.state.focus && page === 'focus') render();
  else if (store.state.focus || ++beats % 20 === 0) { show(store.state); if (page === 'home' && calendar.state.events.length) render(); }
}
setInterval(tick, 1000);
if (/[?&](sync|calendar)=/.test(location.search)) {
  if (/=no\b/.test(location.search)) toast('Uphill isn\u2019t connected to Google. You can try again.');
  history.replaceState(null, '', '/app/' + location.hash);
}
go();
if ('serviceWorker' in navigator && location.hostname !== 'localhost') navigator.serviceWorker.register('/app/sw.js');
