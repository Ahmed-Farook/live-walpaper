// Signing in with Google for the web app, on Vercel. Google only lets a website stay signed in if a server
// asks for it, so this does that and nothing else. It keeps nothing: what Google gives to stay signed in
// goes into a cookie that only this address gets to see, and tasks go straight between browser and Drive.
//   GET      sends the browser to Google, and is where Google sends it back to
//   GET ?ready   says whether signing in has been set up
//   POST     a key for the Drive that lasts an hour
//   DELETE   signs this browser out
import { createHash, randomBytes, timingSafeEqual } from 'node:crypto';

const SCOPE = 'https://www.googleapis.com/auth/drive.appdata', YEAR = 365 * 86400;
const id = () => process.env.GOOGLE_WEB_ID?.trim(), secret = () => process.env.GOOGLE_WEB_SECRET?.trim();

const json = (body, status = 200, cookies = []) => answer(JSON.stringify(body), status, { 'Content-Type': 'application/json' }, cookies);
const go = (where, cookies = []) => answer(null, 302, { Location: where }, cookies);
function answer(body, status, headers, cookies) {
  const h = new Headers({ 'Cache-Control': 'no-store', 'Referrer-Policy': 'no-referrer', ...headers });
  cookies.forEach(c => h.append('Set-Cookie', c));
  return new Response(body, { status, headers: h });
}
/** Strict: sent only when Uphill's own page asks. Lax: also when Google sends the user back here. */
const cookie = (name, value, age, site) => `__Secure-${name}=${value}; Path=/api/google; Max-Age=${age}; HttpOnly; Secure; SameSite=${site}`;
const stay = value => cookie('uphill', value, value ? YEAR : 0, 'Strict'), way = value => cookie('uphill-way', value, value ? 600 : 0, 'Lax');
const read = (request, name) => (request.headers.get('cookie') ?? '').split(/;\s*/).find(c => c.startsWith(`__Secure-${name}=`))?.slice(name.length + 10) ?? '';
const same = (a, b) => a.length > 0 && a.length === b.length && timingSafeEqual(Buffer.from(a), Buffer.from(b));

function here(request) {
  const host = request.headers.get('x-forwarded-host') ?? request.headers.get('host') ?? new URL(request.url).host;
  return `${/^(localhost|127\.0\.0\.1)(:|$)/.test(host) ? 'http' : 'https'}://${host}/api/google`;
}

async function ask(fields) {
  const response = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST', body: new URLSearchParams({ client_id: id(), client_secret: secret(), ...fields }), signal: AbortSignal.timeout(8000),
  });
  return { ok: response.ok, ...await response.json().catch(() => ({})) };
}

export async function GET(request) {
  const query = new URL(request.url, 'https://localhost').searchParams, ready = !!id() && !!secret();
  if (query.has('ready')) return json({ ready });
  if (!ready) return go('/app/?sync=no#settings');
  if (!query.has('state') && !query.has('error')) {
    const state = randomBytes(24).toString('base64url'), verifier = randomBytes(48).toString('base64url');
    return go('https://accounts.google.com/o/oauth2/v2/auth?' + new URLSearchParams({
      client_id: id(), redirect_uri: here(request), response_type: 'code', scope: SCOPE, state,
      code_challenge: createHash('sha256').update(verifier).digest('base64url'), code_challenge_method: 'S256',
      // Together these give something that lasts, and let the user pick which account.
      access_type: 'offline', prompt: 'consent select_account',
    }), [way(`${state}.${verifier}`)]);
  }
  // Back from Google. Only an answer to a question this browser asked counts.
  const [state, verifier] = read(request, 'uphill-way').split('.');
  if (same(state ?? '', query.get('state') ?? '') && query.get('code')) try {
    const got = await ask({ grant_type: 'authorization_code', code: query.get('code'), code_verifier: verifier, redirect_uri: here(request) });
    if (got.ok && got.refresh_token && got.scope?.split(' ').includes(SCOPE)) return go('/app/?sync=yes#settings', [way(''), stay(encodeURIComponent(got.refresh_token))]);
  } catch { /* Google didn't answer */ }
  return go('/app/?sync=no#settings', [way('')]);
}

export async function POST(request) {
  const kept = read(request, 'uphill');
  if (!kept || !id() || !secret()) return json({ error: 'sign in' }, 401);
  try {
    const got = await ask({ grant_type: 'refresh_token', refresh_token: decodeURIComponent(kept) });
    // Renewed each time, so that only a year without Uphill signs anyone out.
    if (got.ok && got.access_token) return json({ token: got.access_token, seconds: got.expires_in }, 200, [stay(encodeURIComponent(got.refresh_token ?? decodeURIComponent(kept)))]);
    if (got.error === 'invalid_grant') return json({ error: 'sign in' }, 401, [stay('')]);
  } catch { /* Google didn't answer */ }
  return json({ error: 'try later' }, 503);
}

export const DELETE = () => json({}, 200, [stay('')]);
