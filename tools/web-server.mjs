// The website on this computer, with its sign-in function and a stand-in for Google:
//   node tools/web-server.mjs [port]
// The same stand-in serves the desktop app: ./gradlew :desktop:run -PgoogleTest=http://127.0.0.1:<port>
// POST /test?down=1, ?refuse=1 (signed out) or ?no=1 (the user says no) makes Google fail, ?free=1 empties the calendar; GET /test shows its files.
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { extname, join, normalize } from 'node:path';

const root = new URL('../website/', import.meta.url).pathname.replaceAll('%20', ' '), port = +(process.argv[2] ?? 8124);
const TYPES = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.webmanifest': 'application/manifest+json', '.png': 'image/png', '.webp': 'image/webp', '.jpg': 'image/jpeg', '.woff2': 'font/woff2' };
process.env.GOOGLE_WEB_ID ??= 'test-id'; process.env.GOOGLE_WEB_SECRET ??= 'test-secret';

const files = new Map(), codes = new Map(), how = { down: false, refuse: false, no: false, free: false };
let count = 0, keys = 0, live = new Set(['test']); // 'test' is what the Android test build sends
const CALENDAR = 'https://www.googleapis.com/auth/calendar.events.owned.readonly https://www.googleapis.com/auth/userinfo.email';
const md5 = b => createHash('md5').update(b).digest('hex'), reply = (body, status = 200) => new Response(typeof body === 'string' ? body : JSON.stringify(body), { status });

function token(f) {
  let asked;
  if (f.grant_type === 'authorization_code') {
    asked = codes.get(f.code);
    codes.delete(f.code);
    if (!asked || asked.redirect_uri !== f.redirect_uri || asked.code_challenge !== createHash('sha256').update(f.code_verifier).digest('base64url')) return reply({ error: 'invalid_grant' }, 400);
  } else if (how.refuse || !f.refresh_token?.startsWith('stay//')) return reply({ error: 'invalid_grant' }, 400);
  const key = 'key' + ++keys, calendar = asked?.scope.includes('calendar') || f.refresh_token === 'stay//calendar'; live.add(key);
  return reply({ access_token: key, expires_in: 3599, scope: calendar ? CALENDAR : 'https://www.googleapis.com/auth/drive.appdata', ...f.code && { refresh_token: calendar ? 'stay//calendar' : 'stay//signed+in' } });
}
/** A day with something over, something on now, something later and something all day, and one for tomorrow. */
function events() {
  const at = minutes => ({ dateTime: new Date(Date.now() + minutes * 60000).toISOString() }), day = n => ({ date: new Date(Date.now() + n * 864e5).toLocaleDateString('sv') });
  return [
    { summary: 'Parents visiting', start: day(0), end: day(2) }, { summary: 'Breakfast with Sam', start: at(-120), end: at(-60) }, { summary: 'Design review with the whole team and two guests from the other office', start: at(-20), end: at(25) },
    { summary: 'Dentist', start: at(40), end: at(70) }, { summary: 'Call the bank', start: at(75), end: at(80) }, { summary: 'Declined', start: at(20), end: at(30), attendees: [{ self: true, responseStatus: 'declined' }] },
    { summary: 'Home', eventType: 'workingLocation', start: day(0), end: day(1) }, { summary: 'Flight to Delhi', start: at(1440), end: at(1560) },
  ];
}
async function google(path, q, method, headers, body) {
  if (path === '/auth') {
    const back = new URL(q.get('redirect_uri')); back.searchParams.set('state', q.get('state'));
    if (how.no) back.searchParams.set('error', 'access_denied'); else { const code = 'code' + ++keys; codes.set(code, Object.fromEntries(q)); back.searchParams.set('code', code); }
    return new Response(null, { status: 302, headers: { Location: back.href } });
  }
  if (path === '/token') return token(Object.fromEntries(new URLSearchParams(body.toString())));
  if (how.down) return reply('down', 503);
  if (!live.has((headers.authorization ?? '').slice(7))) return reply({ error: 'expired' }, 401);
  if (path === '/oauth2/v2/userinfo') return reply({ email: 'me@example.com' });
  if (path.startsWith('/calendar/')) return reply({ items: how.free ? [] : events() });
  const id = path.match(/\/files\/(.+)$/)?.[1], item = files.get(id);
  if (path.endsWith('/about')) return reply({ user: { emailAddress: 'me@example.com' } });
  if (id && !item) return reply('gone', 404);
  if (method === 'GET' && id) return q.get('alt') === 'media' ? reply(item.body.toString()) : reply({ md5Checksum: md5(item.body) });
  if (method === 'GET') return reply({ files: [...files].map(([id, f]) => ({ id, name: f.name, md5Checksum: md5(f.body), modifiedTime: f.at })) });
  const at = new Date().toISOString();
  if (id) { item.body = body; item.at = at; return reply({ id }); }
  const edge = headers['content-type'].split('boundary=')[1], parts = body.toString().split('--' + edge).slice(1, 3).map(p => p.slice(p.indexOf('\r\n\r\n') + 4, -2)), made = 'f' + ++count;
  files.set(made, { name: JSON.parse(parts[0]).name, body: Buffer.from(parts[1]), at });
  return reply({ id: made });
}
// The function asks the real Google; here the stand-in answers.
const real = globalThis.fetch;
globalThis.fetch = (url, init) => String(url) === 'https://oauth2.googleapis.com/token' ? (how.down ? Promise.reject(Error('down')) : Promise.resolve(token(Object.fromEntries(init.body)))) : real(url, init);
const signIn = await import('../website/api/google.mjs');

createServer(async (req, res) => {
  const chunks = [];
  for await (const c of req) chunks.push(c);
  const url = new URL(req.url, `http://${req.headers.host}`), path = url.pathname, method = req.headers['x-http-method-override'] ?? req.method, body = Buffer.concat(chunks);
  let r;
  if (path === '/test') {
    for (const [k, v] of url.searchParams) if (k in how) how[k] = v === '1'; else if (k === 'expire') live = new Set(['test']); else if (k === 'empty') files.clear();
    r = reply(Object.fromEntries([...files.values()].map(f => [f.name, JSON.parse(f.body)])));
  } else if (path === '/api/google') {
    r = await signIn[method](new Request(url, { method, headers: req.headers }));
    const to = r.headers.get('location');
    if (to?.startsWith('https://accounts.google.com')) { const h = new Headers(r.headers); h.set('Location', '/auth' + new URL(to).search); r = new Response(null, { status: 302, headers: h }); }
  } else if (path === '/auth' || path === '/token' || /^\/((upload\/)?drive|calendar|oauth2)\//.test(path)) r = await google(path, url.searchParams, method, req.headers, body);
  else try {
    const file = join(root, normalize(path.endsWith('/') ? path + 'index.html' : path));
    let data = await readFile(file);
    if (path === '/app/sync.js') data = Buffer.from(data.toString().replace("'https://www.googleapis.com'", "''"));
    r = new Response(data, { headers: { 'Content-Type': TYPES[extname(file)] ?? 'application/octet-stream', 'Cache-Control': 'no-store' } });
  } catch { r = reply('Not found', 404); }
  const h = {}; r.headers.forEach((v, k) => { if (k !== 'set-cookie') h[k] = v; });
  if (r.headers.getSetCookie().length) h['set-cookie'] = r.headers.getSetCookie();
  res.writeHead(r.status, h).end(Buffer.from(await r.arrayBuffer()));
}).listen(port, '127.0.0.1', () => console.log(`http://localhost:${port}/app/`));
