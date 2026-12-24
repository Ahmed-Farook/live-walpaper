import { climb, css, mix, lightAt } from './scene.js';
const $ = id => document.getElementById(id), root = document.documentElement.style;

// Which computer or phone is this? Only used here, to put the right download first.
const ua = navigator.userAgent, os = /Android/.test(ua) ? 'android' : /Windows/.test(ua) ? 'windows' : /Macintosh/.test(ua) && navigator.maxTouchPoints < 2 ? 'mac' : /iPhone|iPad|iPod|Macintosh/.test(ua) ? 'ios' : null;
const row = os && document.querySelector(`[data-os=${os}]`);
if (row) {
  row.classList.add('yours');
  if (os !== 'ios') $('get').textContent = { android: 'Download for Android', windows: 'Download for Windows', mac: 'Download for Mac' }[os];
  // A browser can't tell an Intel Mac from an Apple silicon one, so Macs choose from the list.
  if (os === 'android' || os === 'windows') $('get').href = row.querySelector('a').href;
}
if (!os || os === 'ios') {
  // There is no app for these, so the one in the browser comes first.
  $('get').textContent = 'Open Uphill'; $('get').href = '/app/';
  $('other').textContent = 'See the apps'; $('other').href = '#download';
}

const scene = climb($('climb'), { from: 0, progress: 0 }, L => { root.setProperty('--ground', css(L.slope)); root.setProperty('--glow', css(mix(L.stops[1], lightAt(null).stops[1], L.night))); });
climb($('summit'), { progress: 1, hour: 22, cairns: 30, moon: false });

const WEIGHTS = ['Light', 'Medium', 'Heavy'], ROOM = 5;
const tasks = [{ title: 'Morning walk', weight: 1, done: true }, { title: 'Write the report', weight: 2, done: false }, { title: 'Water the plants', weight: 0, done: false }];
const minutes = { length: 25, left: 1500, timer: 0 };
let part = 'tasks';

function show() {
  const units = tasks.reduce((n, t) => n + t.weight + 1, 0), done = tasks.reduce((n, t) => n + (t.done ? t.weight + 1 : 0), 0);
  const share = done / units, count = tasks.filter(t => t.done).length;
  const focus = part === 'focus' && minutes.timer, valley = part === 'days';
  scene.set({
    progress: valley ? 0 : share, focusing: !!focus,
    hour: part === 'light' ? +$('hour').value : valley ? 6 : part === 'after' ? 22 : null,
    cairns: valley ? +$('days').value : 0,
  }, part === 'light' && document.activeElement === $('hour'));
  document.querySelector('.score').hidden = valley;
  $('percent').textContent = Math.round(share * 100) + '%';
  $('count').textContent = count === tasks.length ? 'You reached the summit' : `${count} of ${tasks.length} done`;
}

function list() {
  $('tasks').replaceChildren(...tasks.map(t => {
    const li = document.createElement('li'), label = document.createElement('label'), box = document.createElement('input'), name = document.createElement('span'), size = document.createElement('small');
    box.type = 'checkbox'; box.checked = t.done; name.textContent = t.title; size.textContent = WEIGHTS[t.weight];
    box.onchange = () => { t.done = box.checked; show(); };
    label.append(box, name, size); li.append(label); return li;
  }));
  $('room').textContent = `${tasks.length} of ${ROOM}`;
  const full = tasks.length >= ROOM;
  $('title').disabled = full; $('title').placeholder = full ? 'Five is plenty for one day' : 'Add a task';
}
let weight = 1;
$('weight').onclick = () => { weight = (weight + 1) % 3; $('weight').textContent = WEIGHTS[weight]; $('weight').setAttribute('aria-label', 'Weight: ' + WEIGHTS[weight]); };
$('add').onsubmit = e => {
  e.preventDefault();
  const title = $('title').value.trim();
  if (!title || tasks.length >= ROOM) return $('title').focus();
  tasks.push({ title, weight, done: false }); $('title').value = ''; list(); show();
};

const now = new Date(); $('hour').value = Math.round((now.getHours() + now.getMinutes() / 60) * 4) / 4;
const hourText = () => { const h = +$('hour').value, text = new Date(2000, 0, 1, h, h % 1 * 60).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }); $('hour-text').textContent = text; $('hour').setAttribute('aria-valuetext', text); };
$('hour').oninput = () => { hourText(); show(); };
const daysText = () => { $('days-text').textContent = $('days').value; };
$('days').oninput = () => { daysText(); show(); };

const time = () => {
  const { left, length, timer } = minutes;
  $('clock').textContent = `${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}`;
  $('ring').style.strokeDashoffset = 1 - left / (length * 60);
  $('session').textContent = timer ? 'End session' : `Start ${length}-minute focus`;
};
const stop = () => { clearInterval(minutes.timer); minutes.timer = 0; minutes.left = minutes.length * 60; time(); show(); };
$('session').onclick = () => {
  if (minutes.timer) return stop();
  const end = Date.now() + minutes.left * 1000;
  minutes.timer = setInterval(() => { minutes.left = Math.max(0, Math.round((end - Date.now()) / 1000)); minutes.left ? time() : stop(); }, 1000);
  time(); show();
};
document.querySelectorAll('[data-min]').forEach(b => b.onclick = () => {
  document.querySelectorAll('[data-min]').forEach(o => o.setAttribute('aria-pressed', o === b));
  minutes.length = +b.dataset.min; stop();
});

const parts = [...document.querySelectorAll('[data-scene]')];
const narrow = matchMedia('(max-width: 860px)');
const watch = () => {
  // The part under this line owns the scene: mid-screen, or midway down what the climb leaves free on a phone.
  const line = innerHeight * (narrow.matches ? .68 : .5);
  const at = parts.findLast(p => p.getBoundingClientRect().top < line) ?? parts[0];
  const next = parts.at(-1).getBoundingClientRect().bottom < line ? 'after' : at.dataset.scene;
  if (next !== part) { part = next; show(); }
};
addEventListener('scroll', watch, { passive: true }); addEventListener('resize', watch);

list(); hourText(); daysText(); time(); show(); watch();
