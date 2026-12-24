// The web app's rules: node tools/web-test.mjs
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { bestStreak, clean, dayKey, duration, focusByDay, leftovers, listOn, openStore, plus, repeatText, sceneOf, streak, tasksOn, week, weekText, weekToShow, weekday } from '../website/app/store.js';
import { decode, docOf, encode, join, merge } from '../website/app/sync.js';
import { eventsOn, eventsPath, eventTime, readEvents } from '../website/app/calendar.js';
import { describe, readPlan } from '../website/app/quick.js';
import { DELETE, GET, POST } from '../website/api/google.mjs';

const memory = (start = {}) => { const m = new Map(Object.entries(start)); return { getItem: k => m.get(k) ?? null, setItem: (k, v) => m.set(k, String(v)), m }; };
/** A store whose clock can be turned; it starts on Thursday 24 December 2026 at 10:00. */
function open(storage = memory()) {
  const time = { now: new Date(2026, 11, 24, 10).getTime() }, store = openStore(storage, () => time.now);
  const names = (day = store.today()) => listOn(store.state, day).map(t => t.title), id = title => store.state.tasks.find(t => t.title === title).id;
  return { store, time, storage, names, id, next: (days = 1) => { time.now += days * 864e5; store.settle(); } };
}

test('typed days and times', () => {
  const now = new Date(2026, 11, 24, 10), time = m => m < 0 ? '-' : `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
  const lines = readFileSync(new URL('./quick-add.txt', import.meta.url), 'utf8').split('\n').filter(l => l.trim() && l[0] !== '#');
  assert(lines.length > 50);
  for (const line of lines) {
    const [typed, ...wanted] = line.split(' | '), p = readPlan(typed, '2026-12-24', now);
    assert.equal(p ? [p.title, p.day, time(p.time), p.days || '-'].join(' | ') : '', wanted.join(' | '), typed);
  }
  const say = text => describe(readPlan(text, '2026-12-24', now), '2026-12-24');
  assert.equal(say('Gym tomorrow 6pm'), 'Tomorrow \u00B7 6:00 PM'); assert.equal(say('Gym every monday'), 'Mon from Dec 28');
  assert.equal(say('Gym daily 7am'), 'Every day from tomorrow \u00B7 7:00 AM'); assert.equal(say('Gym next friday'), 'Fri, Jan 1');
});

test('notes and steps', () => {
  const { store, id, next, storage } = open(), task = () => tasksOn(store.state, store.today())[0];
  store.add('Clean', 2, store.today(), 540, 127); store.add('Read', 2);
  store.steps(id('Clean'), l => [...l, { text: ' Kitchen ', done: false }, { text: 'Bath', done: false }, { text: ' ', done: false }]); store.note(id('Clean'), ' Cloths under the sink ');
  store.tickStep(id('Clean'), 0);
  assert.deepEqual(task().steps, [{ text: 'Kitchen', done: true }, { text: 'Bath', done: false }]); assert.equal(task().note, 'Cloths under the sink'); assert.equal(task().time, 540);
  assert.equal(sceneOf(store.state, new Date(2026, 11, 24, 10)).progress, .9 * .5 * 2 / 4);
  assert.deepEqual(open(storage).store.state.tasks.map(t => t.steps), store.state.tasks.map(t => t.steps), 'kept');
  // A version that knows nothing of notes can't take them away.
  const old = decode(encode(docOf(store.state)));
  for (const o of [...old.tasks, ...old.repeats]) { delete o.note; delete o.steps; delete o.notedAt; o.title = 'Tidy'; o.changedAt += 5; }
  const both = merge(store.state, old);
  assert.deepEqual([both.tasks[0].title, both.tasks[0].note, both.tasks[0].steps.length], ['Tidy', 'Cloths under the sink', 2]); assert.equal(both.repeats[0].note, 'Cloths under the sink');
  next(); assert.deepEqual(task().steps, [{ text: 'Kitchen', done: false }, { text: 'Bath', done: false }], 'afresh every day'); assert.equal(task().note, 'Cloths under the sink');
  store.steps(task().id, () => []); assert(!task().steps);
});

test('days', () => {
  assert.equal(plus('2026-12-31', 1), '2027-01-01'); assert.equal(plus('2028-03-01', -1), '2028-02-29');
  assert.equal(weekday('2026-12-24'), 3); assert.equal(dayKey(new Date(2026, 0, 5, 0, 1)), '2026-01-05');
  assert.equal(repeatText(31), 'Weekdays'); assert.equal(repeatText(9), 'Mon, Thu'); assert.equal(duration(125), '2 h 5 min'); assert.equal(duration(60), '1 h');
});

test('adding, ticking and the summit', () => {
  const { store, names, id, storage } = open();
  assert(!store.add('   ', 2));
  for (const [t, w] of [['A', 1], ['B', 2], ['C', 3]]) assert(store.add(t, w));
  assert.deepEqual(names(), ['A', 'B', 'C']);
  store.toggle(id('B'));
  assert.deepEqual(names(), ['A', 'C', 'B']);
  assert.equal(sceneOf(store.state, new Date(2026, 11, 24, 10)).progress, 2 / 6);
  store.toggle(id('A')); store.toggle(id('C'));
  assert.deepEqual(store.state.summits, ['2026-12-24']); assert.equal(streak(store.state, '2026-12-24'), 1);
  store.toggle(id('C')); assert.deepEqual(store.state.summits, []);
  store.add('D', 1); store.add('E', 1); assert(!store.add('F', 1), 'the day is full');
  assert.deepEqual(open(storage).names(), names(), 'kept');
});

test('order', () => {
  const { store, names, id } = open();
  [...'ABCD'].forEach(t => store.add(t, 1));
  for (const to of ['DCBA', 'BACD', 'ABCD', 'CDAB']) { store.arrange([...to].map(id)); assert.equal(names().join(''), to); }
  store.toggle(id('D')); store.arrange(['B', 'A', 'C'].map(id)); assert.equal(names().join(''), 'BACD');
});

test('repeating', () => {
  const { store, names, id, next } = open();
  store.add('Gym', 3); store.repeat(id('Gym'), 127);
  assert.equal(store.state.tasks.length, 7, 'a week ahead');
  store.add('Milk', 1, plus(store.today(), 1));
  assert.deepEqual(names('2026-12-25'), ['Gym', 'Milk'], 'what repeats comes first');
  store.rename(id('Gym'), 'Swim'); assert.equal(store.state.tasks.filter(t => t.title === 'Swim').length, 7);
  next(); assert.deepEqual(names(), ['Swim', 'Milk']);
  assert.equal(leftovers(store.state, store.today()).length, 0, 'yesterday\u2019s is not left over');
  store.remove(listOn(store.state, store.today())[0].id); store.settle(); assert.deepEqual(names(), ['Milk'], 'skipped once');
  next(); assert.deepEqual(names(), ['Swim']);
  store.stopRepeat(listOn(store.state, store.today())[0].id); assert.deepEqual(names(), ['Swim']);
  next(); assert.deepEqual(names(), []);
});

test('weekdays only', () => {
  const { store, id } = open();
  store.add('Work', 2); store.repeat(id('Work'), 31);
  assert.deepEqual([...new Set(store.state.tasks.map(t => weekday(t.date)))].sort(), [0, 1, 2, 3, 4]);
});

test('carrying over', () => {
  const { store, names, next } = open();
  ['A', 'B', 'C'].forEach(t => store.add(t, 1)); next();
  assert.equal(leftovers(store.state, store.today()).length, 3);
  store.set({ dailyCap: 2 }); store.carryOver();
  assert.equal(names().length, 2); assert.equal(store.state.tasks.length, 2);
  next(); store.letGo(); assert.equal(store.state.tasks.length, 0);
});

test('focus', () => {
  const { store, time, id } = open();
  store.add('A', 2); store.add('B', 2); store.focus(id('A'), 25);
  time.now += 10 * 6e4; const mid = sceneOf(store.state, new Date(time.now)); assert(mid.focusing && mid.progress > .1 && mid.progress < .5);
  time.now += 3600e3; store.settle();
  assert(store.state.tasks.find(t => t.title === 'A').done); assert.equal(store.state.focus, null);
  assert.deepEqual(focusByDay(store.state), { '2026-12-24': 25 });
  store.focus(id('B'), 25); time.now += 7 * 6e4; store.stopFocus();
  assert.equal(focusByDay(store.state)['2026-12-24'], 32); assert(!store.state.tasks.find(t => t.title === 'B').done);
});

test('streaks', () => {
  const s = clean({ tasks: [], summits: ['2026-12-20', '2026-12-21', '2026-12-22', '2026-12-23', '2026-12-01', '2026-12-02'] });
  assert.equal(streak(s, '2026-12-24'), 4); assert.equal(streak(s, '2026-12-25'), 0); assert.equal(bestStreak(s), 4);
});

test('a week in review', () => {
  const task = (id, date, done, weight = 2) => ({ id, title: 'T' + id, weight, date, done }), noon = d => String(new Date(...d.split('-').map((n, i) => i === 1 ? n - 1 : +n), 12).getTime());
  const s = { tasks: [task(1, '2026-12-21', true, 1), task(2, '2026-12-22', true), task(3, '2026-12-22', true), task(4, '2026-12-23', false, 3), task(5, '2026-12-24', false), task(6, '2026-12-20', true)],
    summits: ['2026-12-20', '2026-12-21', '2026-12-22'], focused: { [noon('2026-12-21')]: 25, [noon('2026-12-22')]: 50, [noon('2026-12-20')]: 100 } };
  assert.deepEqual(week(s, '2026-12-23', '2026-12-23'), { start: '2026-12-21', finished: ['2026-12-21', '2026-12-22'], tasksDone: 3, share: 5 / 8, focus: 75, best: '2026-12-22' });
  assert.equal(weekText('2026-12-21'), 'Dec 21 \u2013 27'); assert.equal(weekText('2026-12-28'), 'Dec 28 \u2013 Jan 3');
  const shown = (...a) => weekToShow(s, ...a)?.start ?? null;
  assert.deepEqual([shown('2026-12-26', true), shown('2026-12-27', false), shown('2026-12-27', true), shown('2026-12-28', false), shown('2026-12-29', true), shown('2026-12-27', true, '2026-12-21')], [null, null, '2026-12-21', '2026-12-21', null, null]);
});

test('mist rolls in on an idle afternoon', () => {
  const { store, id } = open(); store.add('A', 1);
  const at = h => sceneOf(store.state, new Date(2026, 11, 24, h)).mist;
  assert.deepEqual([at(10), at(17), at(22)], [0, 1, 0]); store.toggle(id('A')); assert.equal(at(17), 0);
});

test('two tabs', () => {
  const storage = memory(), a = open(storage), b = open(storage);
  a.store.add('From A', 1); b.store.add('From B', 1); a.store.refresh();
  assert.deepEqual(a.names(), ['From A', 'From B']);
});

test('a copy, saved and restored', () => {
  const a = open(); a.store.add('A', 3); a.store.repeat(a.id('A'), 127); a.store.set({ scene: 'SNOW' });
  const b = open(); b.store.add('Old', 1);
  assert(!b.store.restore('nonsense')); assert(!b.store.restore('{"a":1}')); assert(!b.store.restore('null')); assert.deepEqual(b.names(), ['Old']);
  assert(b.store.restore(a.store.save()));
  assert.deepEqual(b.names(), ['A']); assert.equal(b.store.state.settings.scene, 'SNOW'); assert.equal(b.store.state.tasks.length, 7);
});

test('bad data does no harm', () => {
  const s = clean({ tasks: [{ id: 1, title: 'ok', date: '2026-12-24', weight: 99 }, { id: 1, title: 'twice', date: '2026-12-24' }, { id: 2, title: '', date: '2026-12-24' }, { id: 3, title: 'x', date: '2026-02-31' }, null, 5, { id: 'x' }],
    summits: ['x', '2026-12-24'], settings: { dailyCap: 1e9, theme: 'PINK' }, repeats: [{}], focus: { taskId: 9 } });
  assert.deepEqual([s.tasks.length, s.tasks[0].weight, s.summits, s.settings.dailyCap, s.settings.theme, s.repeats, s.focus], [1, 2, ['2026-12-24'], 5, 'SYSTEM', [], null]);
  const damaged = memory({ uphill: '{"tasks":[{' }), { store } = open(damaged); store.add('New', 1);
  assert.equal(damaged.m.get('uphill.damaged'), '{"tasks":[{', 'kept aside'); assert.equal(store.state.tasks.length, 1);
  const blocked = open({ getItem: () => null, setItem() { throw Error('full'); } }); blocked.store.add('A', 1);
  assert(blocked.store.failed); assert.deepEqual(blocked.names(), ['A']);
});

/** A small random generator, so that a failure can be had again. */
const dice = seed => n => (seed = Math.imul(seed ^ seed >>> 15, 0x2c1b3c6d) + 0x9e3779b9 | 0, (seed >>> 0) % n);

test('syncing devices always agree', () => {
  for (let seed = 1; seed <= 200; seed++) {
    const roll = dice(seed), devices = [open(), open(), open()], docs = [];
    devices.forEach((d, i) => { d.time.now += i; d.store.add('Shared', 1); d.store.add('Own ' + i, 2); });
    const hear = d => { for (const text of docs) if (text) d.store.change(s => merge(s, decode(text))); };
    devices.forEach((d, i) => { d.store.change(s => join(s, docs.map(decode), d.time.now)); hear(d); docs[i] = encode(docOf(d.store.state)); });
    for (let step = 0; step < 25; step++) {
      const i = roll(3), { store, time } = devices[i], tasks = store.state.tasks, t = tasks[roll(tasks.length || 1)];
      devices.forEach(d => { d.time.now += roll(3); });
      if (roll(3) === 0) { hear(devices[i]); docs[i] = encode(docOf(store.state)); continue; }
      if (!t) store.add('New', 1); else [() => store.toggle(t.id), () => store.remove(t.id), () => store.rename(t.id, 'Name ' + step), () => store.weigh(t.id, 1 + roll(3)), () => store.repeat(t.id, 1 + roll(127)), () => store.add('New ' + step, 2),
        () => store.arrange(tasks.map(t => t.id).reverse()), () => store.set({ scene: ['SNOW', 'DESERT', 'OCEAN', 'AUTUMN'][roll(4)] }), () => store.note(t.id, ['', 'Note ' + step][roll(2)]),
        () => store.steps(t.id, l => roll(3) ? [...l, { text: 'Step ' + step, done: false }] : []), () => t.steps && store.tickStep(t.id, roll(t.steps.length))][roll(11)]();
    }
    for (let round = 0; round < 3; round++) devices.forEach((d, i) => { hear(d); docs[i] = encode(docOf(d.store.state)); });
    assert.equal(docs[1], docs[0], 'seed ' + seed); assert.equal(docs[2], docs[0], 'seed ' + seed);
    const days = decode(docs[0]).tasks.filter(t => t.title === 'Shared').map(t => t.date);
    assert.equal(new Set(days).size, days.length, 'typed on three devices, there once a day');
  }
});

test('what is on the calendar', () => {
  const { answer, days } = JSON.parse(readFileSync(new URL('./calendar.json', import.meta.url), 'utf8')), was = process.env.TZ;
  process.env.TZ = 'Asia/Kolkata';
  try {
    const events = readEvents(JSON.stringify(answer));
    for (const [day, wanted] of Object.entries(days)) assert.deepEqual(eventsOn(events, day).map(e => `${eventTime(e, day)} | ${e.title}`), wanted, day);
    const path = eventsPath(new Date(2026, 11, 24, 10).getTime());
    assert(path.includes('timeMin=2026-12-23T04:30:00.000Z&timeMax=2026-12-26T08:30:00.000Z'), path); assert(!/description|location,|email/.test(path));
    for (const zone of ['Pacific/Honolulu', 'UTC', 'Pacific/Kiritimati']) {
      process.env.TZ = zone;
      assert.deepEqual(['2026-12-24', '2026-12-25', '2026-12-26'].map(day => eventsOn(events, day).filter(e => e.title === 'Holiday').length), [0, 1, 0], zone);
    }
  } finally { if (was) process.env.TZ = was; else delete process.env.TZ; }
});

test('damaged files are skipped', () => {
  for (const text of ['', '{', 'null', '[]', '{"v":2,"tasks":[]}', '{"v":1}']) assert.equal(decode(text), null);
});

test('signing in', async () => {
  const SCOPE = 'https://www.googleapis.com/auth/drive.appdata', at = 'https://uphill.test/api/google', real = globalThis.fetch;
  const get = (query = '', cookie = '') => GET(new Request(at + query, { headers: { host: 'uphill.test', cookie } })), to = r => r.headers.get('location'), jar = r => r.headers.getSetCookie();
  let google = {}, asked;
  globalThis.fetch = async (url, init) => { asked = Object.fromEntries(init.body); return new Response(JSON.stringify(google.body), { status: google.status ?? 200 }); };
  try {
    assert.deepEqual(await (await get('?ready')).json(), { ready: false });
    process.env.GOOGLE_WEB_ID = 'an id'; process.env.GOOGLE_WEB_SECRET = 'a secret';
    assert.deepEqual(await (await get('?ready')).json(), { ready: true });
    const start = await get(), question = new URL(to(start)).searchParams, way = jar(start)[0].split(';')[0];
    assert.equal(question.get('redirect_uri'), at); assert.equal(question.get('scope'), SCOPE); assert(!to(start).includes('secret'));

    google = { body: { access_token: 'a', refresh_token: 'r//1+2', scope: SCOPE } };
    const back = await get(`?code=c&state=${question.get('state')}`, way);
    assert.equal(to(back), '/app/?sync=yes#settings'); assert.equal(asked.redirect_uri, at);
    const kept = jar(back).find(c => c.startsWith('__Secure-uphill='));
    for (const part of ['HttpOnly', 'Secure', 'SameSite=Strict', 'Path=/api/google']) assert(kept.includes(part), part);
    // Not when this browser didn't ask, the user said no, or left out the permission.
    for (const [query, cookie] of [['?code=c&state=x', way], [`?code=c&state=${question.get('state')}`, ''], ['?code=c&state=', '__Secure-uphill-way=.'], ['?error=access_denied', way], [`?error=access_denied&state=${question.get('state')}`, way]]) {
      const no = await get(query, cookie); assert.equal(to(no), '/app/?sync=no#settings'); assert(!jar(no).some(c => c.startsWith('__Secure-uphill=')));
    }
    google.body.scope = 'openid'; assert.equal(to(await get(`?code=c&state=${question.get('state')}`, way)), '/app/?sync=no#settings');

    const post = cookie => POST(new Request(at, { method: 'POST', headers: { cookie } })), mine = kept.split(';')[0];
    google = { body: { access_token: 'key', expires_in: 3599 } };
    const key = await post(mine); assert.deepEqual(await key.json(), { token: 'key', seconds: 3599 }); assert.equal(asked.refresh_token, 'r//1+2'); assert(jar(key)[0].startsWith(mine));
    assert.equal((await post('')).status, 401);
    google = { status: 500, body: {} }; const later = await post(mine); assert.equal(later.status, 503); assert.equal(jar(later).length, 0, 'still signed in');
    google = { status: 400, body: { error: 'invalid_grant' } }; const out = await post(mine); assert.equal(out.status, 401); assert(jar(out)[0].includes('Max-Age=0'));
    assert(jar(DELETE(new Request(at)))[0].startsWith('__Secure-uphill=;'));

    // The calendar is asked for by itself and has a cookie of its own.
    const other = await get('?for=calendar'), ask = new URL(to(other)).searchParams, path = jar(other)[0].split(';')[0], CALENDAR = 'https://www.googleapis.com/auth/calendar.events.owned.readonly';
    assert(ask.get('scope').startsWith(CALENDAR)); assert(!ask.get('scope').includes('drive')); assert.equal(ask.get('redirect_uri'), at);
    google = { body: { access_token: 'a', refresh_token: 'c', scope: CALENDAR + ' openid' } };
    const came = await get(`?code=c&state=${ask.get('state')}`, path);
    assert.equal(to(came), '/app/?calendar=yes#settings');
    const second = jar(came).find(c => c.startsWith('__Secure-uphill-calendar=')).split(';')[0];
    google.body.scope = 'openid'; assert.equal(to(await get(`?code=c&state=${ask.get('state')}`, path)), '/app/?calendar=no#settings');
    google = { body: { access_token: 'key', expires_in: 3599 } };
    const both = `${mine}; ${second}`, keyFor = (query, cookie) => POST(new Request(at + query, { method: 'POST', headers: { cookie } }));
    await keyFor('?for=calendar', both); assert.equal(asked.refresh_token, 'c'); await keyFor('', both); assert.equal(asked.refresh_token, 'r//1+2');
    assert.equal((await keyFor('?for=calendar', mine)).status, 401); assert.equal((await keyFor('', second)).status, 401);
    assert(jar(DELETE(new Request(at + '?for=calendar')))[0].startsWith('__Secure-uphill-calendar=;'));
  } finally { globalThis.fetch = real; }
});

test('the headers allow the one script inside the page, and no other', () => {
  const file = name => readFileSync(new URL('../website/' + name, import.meta.url), 'utf8'), rules = JSON.parse(file('vercel.json')).headers[0].headers.find(h => h.key === 'Content-Security-Policy').value;
  const inside = ['index.html', 'app/index.html', 'privacy/index.html', 'terms/index.html'].flatMap(f => [...file(f).matchAll(/<script(?![^>]*src=)[^>]*>([^]*?)<\/script>/g)].map(m => `'sha256-${createHash('sha256').update(m[1]).digest('base64')}'`));
  assert.deepEqual(rules.match(/'sha256-[^']+'/g), inside); assert(!/script-src[^;]*unsafe/.test(rules));
});

test('the offline copy is up to date', () => { execFileSync('sh', [new URL('./web-version.sh', import.meta.url).pathname.replace(/%20/g, ' '), '--check']); });
