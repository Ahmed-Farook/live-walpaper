// The web app's rules: node tools/web-test.mjs
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { test } from 'node:test';
import { bestStreak, clean, dayKey, duration, focusByDay, leftovers, listOn, openStore, plus, repeatText, sceneOf, streak, tasksOn, weekday } from '../website/app/store.js';

const memory = (start = {}) => { const m = new Map(Object.entries(start)); return { getItem: k => m.get(k) ?? null, setItem: (k, v) => m.set(k, String(v)), m }; };
/** A store whose clock can be turned; it starts on Thursday 24 December 2026 at 10:00. */
function open(storage = memory()) {
  const time = { now: new Date(2026, 11, 24, 10).getTime() }, store = openStore(storage, () => time.now);
  const names = (day = store.today()) => listOn(store.state, day).map(t => t.title), id = title => store.state.tasks.find(t => t.title === title).id;
  return { store, time, storage, names, id, next: (days = 1) => { time.now += days * 864e5; store.settle(); } };
}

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

test('the offline copy is up to date', () => { execFileSync('sh', [new URL('./web-version.sh', import.meta.url).pathname.replace(/%20/g, ' '), '--check']); });
