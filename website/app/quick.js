// Understands lines such as "Gym tomorrow 6pm", by the same rules as QuickAdd.kt in
// shared/src/com/uphill/app/data. tools/quick-add.txt checks both.
import { plus, repeatText, weekday, dayKey } from './store.js';

const DOW = 'mon(?:day)?|tue(?:s|sday)?|wed(?:s|nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?';
const MONTH = 'jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?';
const NAMED = 'today|tomorrow|tmrw|tmr', PART = 'morning|afternoon|evening|night', AMOUNT = '\\d{1,3}|an?|one|two|three|four|five|six|seven';
const DAYS = ['mon', 'tue', 'wed', 'thu', 'fri', 'sat', 'sun'], MONTHS = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];
const NUMBERS = ['one', 'two', 'three', 'four', 'five', 'six', 'seven'], HOURS = { morning: 9, afternoon: 13, evening: 18, night: 20 };

/** What is looked for, in this order, at the end of the line; those with `true` may also open it. */
const PHRASES = [
  ['clock', '(?:at\\s+|@\\s*)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*([ap])\\.?m\\.?', true],
  ['clock', '(?:at\\s+|@\\s*)?(\\d{1,2}):(\\d{2})()', true],
  ['clock', '(?:at\\s+|@\\s*)(\\d{1,2})()()', true],
  ['noon', '(?:at\\s+)?noon'],
  ['soon', `in\\s+(${AMOUNT}|half\\s+an)\\s+(m|min|mins|minutes?|h|hrs?|hours?)`, true],
  ['tonight', 'tonight', true],
  ['every', `(?:every|each)\\s+(${PART})`, true],
  ['part', `(?:this|in\\s+the)\\s+(${PART})`],
  ['part', `(${PART})`, false, new RegExp(`(?:^|\\s)(?:${NAMED}|${DOW})$`)],
  ['daily', '(?:every|each)\\s+day', true],
  ['daily', 'daily|everyday'],
  ['weekdays', 'every\\s+weekdays?', true],
  ['weekdays', 'weekdays'],
  ['weekends', 'every\\s+weekends?', true],
  ['weekends', 'weekends'],
  ['on', `(?:every|each)\\s+((?:${DOW})s?(?:(?:\\s*,\\s*and\\s+|\\s*[,&]\\s*|\\s+and\\s+|\\s+)(?:${DOW})s?)*)`, true],
  ['named', `(${NAMED})`, true],
  ['next', `next\\s+(week|${DOW})`, true],
  ['weekday', `(?:on|this)\\s+(${DOW})`, true],
  // Not "sat" and "sun", which end other sentences too.
  ['weekday', '(mon(?:day)?|tue(?:s|sday)?|wed(?:s|nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|saturday|sunday)'],
  ['weekend', '(?:this|on\\s+the|at\\s+the)\\s+weekend'],
  ['ahead', `in\\s+(${AMOUNT})\\s+(day|week)s?`, true],
  ['date', `(?:on\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?(${MONTH})`],
  ['date', `(?:on\\s+)?(${MONTH})\\s+(\\d{1,2})(?:st|nd|rd|th)?`],
  // The older browsers this runs in can't look behind, so what must come before is a check of its own.
].map(([kind, pattern, first, after]) => ({ kind, after, end: new RegExp(`^(.*?)[\\s,]+(?:${pattern})[.,]?$`), start: first && new RegExp(`^(?:${pattern})[\\s,]+(.*)$`) }));

/** A name that would end like this has lost a part of its sentence: "Prepare for", "Gym every other". */
const CUT = /(?:^|.*\s)(?:at|by|for|on|in|to|of|the|a|an|and|or|every|each|other|next|last|this|until|till|before|after|from|since|with|about|than|is|[&+,-])$/;
const AND = /^(?:and|or|to|until|till|[&+-])\s/;

const dow = text => DAYS.indexOf(text.slice(0, 3)), amount = text => +text || Math.max(1, NUMBERS.indexOf(text) + 1);
/** The first `d` (Monday is 0) after `day`, or on it. */
const following = (day, d, same) => plus(day, (d - weekday(day) + 7) % 7 || (same ? 0 : 7));

/** Null when nothing in `text` asks for a day or time. `day` is where the task goes if only a time is given. */
export function readPlan(text, day, now = new Date()) {
  let rest = text.trim().replace(/\s+/g, ' '), asked = null, days = 0, time = -1, vague = false;
  const today = dayKey(now), minute = now.getHours() * 60 + now.getMinutes();
  function take(kind, g) {
    if (['clock', 'noon', 'soon', 'every', 'part'].includes(kind) && time >= 0) return false;
    if (!['clock', 'noon', 'part'].includes(kind) && (asked || days)) return false;
    if (kind === 'clock') {
      const h = +g[0], m = +(g[1] || 0), half = g[2];
      if (m > 59 || h > 23 || half && (h < 1 || h > 12)) return false;
      vague = !half && h >= 1 && h <= 12 && g[0][0] !== '0';
      time = (half ? h % 12 + (half === 'p' ? 12 : 0) : h) * 60 + m;
    } else if (kind === 'noon') time = 720;
    else if (kind === 'soon') {
      const at = new Date(now.getTime() + (g[0].startsWith('half') ? 30 : amount(g[0]) * (g[1][0] === 'h' ? 60 : 1)) * 6e4);
      asked = dayKey(at); time = at.getHours() * 60 + at.getMinutes();
    } else if (kind === 'tonight') { asked = today; if (time < 0) time = 20 * 60; }
    else if (kind === 'every') { days = 127; time = HOURS[g[0]] * 60; }
    else if (kind === 'part') time = HOURS[g[0]] * 60;
    else if (kind === 'daily') days = 127;
    else if (kind === 'weekdays') days = 31;
    else if (kind === 'weekends') days = 96;
    else if (kind === 'on') days = g[0].match(new RegExp(DOW, 'g')).reduce((bits, d) => bits | 1 << dow(d), 0);
    else if (kind === 'named') asked = g[0] === 'today' ? today : plus(today, 1);
    // The one in the week after this one, which starts on a Monday.
    else if (kind === 'next') { const monday = following(today, 0); asked = g[0] === 'week' ? monday : following(monday, dow(g[0]), true); }
    else if (kind === 'weekday') asked = following(today, dow(g[0]));
    else if (kind === 'weekend') asked = following(today, 5, true);
    else if (kind === 'ahead') asked = plus(today, amount(g[0]) * (g[1] === 'week' ? 7 : 1));
    else if (kind === 'date') {
      const [number, name] = /^\d/.test(g[0]) ? g : [g[1], g[0]], month = MONTHS.indexOf(name.slice(0, 3)), year = +today.slice(0, 4);
      asked = [year, year + 1].map(y => new Date(Date.UTC(y, month, +number))).filter(d => d.getUTCMonth() === month && +number > 0).map(d => d.toISOString().slice(0, 10)).find(d => d >= today) ?? null;
      if (!asked) return false;
    }
    return true;
  }
  /** Takes one phrase out of the line, if there is one. */
  function peel() {
    const lower = rest.toLowerCase();
    if (lower.length !== rest.length) return false;
    for (const p of PHRASES) {
      let m = p.end.exec(lower);
      if (m) {
        const left = rest.slice(0, m[1].length).replace(/[ ,]+$/, ''), low = left.toLowerCase();
        if (left && !CUT.test(low) && (!p.after || p.after.test(low)) && take(p.kind, [...m.slice(2).map(g => g ?? ''), '', '', ''])) { rest = left; return true; }
      }
      m = p.start && p.start.exec(lower);
      if (m) {
        const left = m[m.length - 1];
        if (left && !AND.test(left) && take(p.kind, [...m.slice(1, -1).map(g => g ?? ''), '', '', ''])) { rest = rest.slice(-left.length); return true; }
      }
    }
    return false;
  }
  while (peel()) { /* until nothing is left to understand */ }
  if (!asked && !days && time < 0) return null;

  const gone = on => on === today && time >= 0 && time <= minute;
  if (vague) {
    // "At 6" is six in the evening, "at 9" nine in the morning, unless that has gone by.
    const first = asked ?? (days ? null : day);
    if (time < 420 || time < 720 && first && gone(first)) time += 720;
  }
  let on = asked ?? day;
  if (!asked && days) while (!(days & 1 << weekday(on)) || gone(on)) on = plus(on, 1); else if (!asked && gone(on)) on = plus(on, 1);
  return { title: rest[0].toUpperCase() + rest.slice(1), day: on, time, days };
}

export const timeText = m => `${Math.floor(m / 60) % 12 || 12}:${String(m % 60).padStart(2, '0')} ${m < 720 ? 'AM' : 'PM'}`;
/** Today, Tomorrow, or Fri, Jan 1. */
export const dayName = (day, today) => day === today ? 'Today' : day === plus(today, 1) ? 'Tomorrow'
  : new Date(Date.parse(day)).toLocaleDateString('en-US', { weekday: 'short', month: 'short', day: 'numeric', timeZone: 'UTC' });
/** What will be done with it, as in "Tomorrow · 6:00 PM". */
export function describe(plan, today) {
  const name = dayName(plan.day, today), from = plan.day === today ? '' : ' from ' + (plan.day === plus(today, 1) ? 'tomorrow' : name.slice(5));
  return [plan.days ? repeatText(plan.days) + from : name, plan.time >= 0 && timeText(plan.time)].filter(Boolean).join(' \u00B7 ');
}
