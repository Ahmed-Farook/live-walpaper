// What is on the user's Google Calendar, shown beside their tasks. It only reads titles and times, and keeps
// them in this browser: they are not in the synced file. The apps do the same in GoogleCalendar.kt.
import { openGoogle, problemOf, SignInNeeded } from './sync.js';
import { timeText } from './quick.js';

const DAY = 864e5, startOf = key => new Date(key + 'T00:00').getTime(), numberOf = key => Date.parse(key) / DAY, after = key => new Date(Date.parse(key) + DAY).toISOString().slice(0, 10);

/** Understands Google's list of events. Leaves out what the user said no to, and where they said they'd be working. */
export function readEvents(answer) {
  return (JSON.parse(answer).items ?? []).flatMap(item => {
    if (!item.start || item.status === 'cancelled' || item.eventType === 'workingLocation' || item.attendees?.some(a => a.self && a.responseStatus === 'declined')) return [];
    // One that lasts all day is kept as days, not moments: it is on the same date wherever the user is.
    const allDay = !!item.start.date, at = o => allDay ? numberOf(o.date) : Date.parse(o.dateTime), start = at(item.start), end = at(item.end ?? item.start);
    return Number.isFinite(start) && Number.isFinite(end) ? [{ title: (item.summary ?? '').trim().slice(0, 200) || 'Busy', start, end, allDay }] : [];
  });
}
/** Those of a day, with what lasts all day first. */
export function eventsOn(events, day) {
  const from = startOf(day), to = startOf(after(day)), n = numberOf(day);
  return events.filter(e => e.allDay ? n >= e.start && n < Math.max(e.end, e.start + 1) : e.start < to && (e.end > from || e.start === e.end && e.start >= from))
    .sort((a, b) => b.allDay - a.allDay || (a.allDay ? 0 : a.start - b.start) || a.end - b.end);
}
export const isOver = (e, now) => !e.allDay && e.end <= now, isNow = (e, now) => !e.allDay && e.start <= now && now < e.end;
const minutes = at => { const d = new Date(at); return d.getHours() * 60 + d.getMinutes(); };
/** When it is, for someone looking at that day. */
export function eventTime(e, day) {
  if (e.allDay) return 'All day';
  return e.start >= startOf(day) ? timeText(minutes(e.start)) : e.end >= startOf(after(day)) ? 'All day' : 'Until ' + timeText(minutes(e.end));
}
/** What to ask Google for: today and tomorrow, and a bit around them for calendars kept in another time zone. */
export function eventsPath(now) {
  const d = new Date(now), at = (days, hours) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + days, hours).toISOString();
  return `/calendar/v3/calendars/primary/events?singleEvents=true&orderBy=startTime&maxResults=250&maxAttendees=1&timeMin=${at(0, -14)}&timeMax=${at(2, 14)}`
    + '&fields=items(status,summary,start(date,dateTime),end(date,dateTime),eventType,attendees(self,responseStatus))';
}

const KEY = 'uphill.calendar', SIGN_IN = '/api/google?for=calendar', FRESH = 5 * 60000;

export function openCalendar(storage) {
  const load = () => { try { return JSON.parse(storage.getItem(KEY)) ?? {}; } catch { return {}; } };
  const save = change => { try { storage.setItem(KEY, JSON.stringify({ ...load(), ...change })); } catch { /* full or blocked */ } };
  const kept = () => { const { on, account, at, events } = load(); return { on: !!on, account: account ?? '', at: at ?? 0, events: Array.isArray(events) ? events : [] }; };
  const google = openGoogle(SIGN_IN), listeners = [];
  let state = { ...kept(), signingIn: false, problem: null }, triedAt = 0, failures = 0, timer, running = null;
  const set = change => { state = { ...state, ...change }; listeners.forEach(fn => fn(state)); };

  function now() {
    return running ??= (async () => {
      triedAt = Date.now();
      let problem = null, change = {};
      try {
        const account = state.account || JSON.parse(await google.call('GET', '/oauth2/v2/userinfo?fields=email')).email || '';
        change = { account, events: readEvents(await google.call('GET', eventsPath(Date.now()))), at: Date.now() };
      } catch (e) { problem = problemOf(e); }
      running = null; failures = problem ? failures + 1 : 0;
      if (!load().on) return; // turned off meanwhile
      if (!problem) save(change);
      set({ ...change, problem });
      plan();
    })();
  }
  function plan(wait) {
    clearTimeout(timer);
    if (!state.on || state.problem === 'SIGN_IN' || document.hidden) return;
    timer = setTimeout(now, wait ?? (failures ? Math.min(10000 * 2 ** Math.min(failures - 1, 5), FRESH) : FRESH));
  }
  const returned = () => plan(Date.now() - triedAt > 20000 ? 0 : undefined);

  /** Google's page took this one's place. Whether it worked is known by whether there is a key now. */
  async function back(came) {
    const leftAt = came ? Date.now() : load().leftAt;
    if (!leftAt || state.signingIn) return;
    if (Date.now() - leftAt > 15 * 60000) return save({ leftAt: 0 });
    set({ signingIn: true });
    try {
      google.forget(); await google.token();
      const fresh = { on: true, account: '', at: 0, events: [] }; // perhaps another account than before
      save({ ...fresh, leftAt: 0 }); set({ ...fresh, problem: null, signingIn: false }); failures = 0;
      plan(0);
    } catch (e) {
      if (e instanceof SignInNeeded) save({ leftAt: 0 });
      set({ signingIn: false });
    }
  }

  document.addEventListener('visibilitychange', () => { if (document.hidden) clearTimeout(timer); else { back(); returned(); } });
  addEventListener('online', returned);
  addEventListener('storage', e => { if (e.key === KEY) { const turned = !!load().on !== state.on; set({ ...kept(), ...turned && { problem: null } }); if (turned) plan(0); } });
  back(new URLSearchParams(location.search).get('calendar') === 'yes'); plan(0);
  return {
    get state() { return state; },
    onChange: fn => { listeners.push(fn); }, now,
    signIn() { save({ leftAt: Date.now() }); location.href = SIGN_IN; },
    /** Forgets the events and the sign-in here. Syncing has its own, and goes on. */
    async turnOff() {
      clearTimeout(timer);
      try { storage.removeItem(KEY); } catch { /* blocked */ }
      set({ on: false, account: '', at: 0, events: [], problem: null });
      google.forget();
      await fetch(SIGN_IN, { method: 'DELETE' }).catch(() => {});
    },
  };
}
