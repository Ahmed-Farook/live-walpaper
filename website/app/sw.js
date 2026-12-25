// Keeps the web app working without internet. tools/web-version.sh writes a new version here whenever a
// file below has changed; that is what makes browsers fetch them again.
const VERSION = '0cdf40e35e', FILES = [
  '/app/', '/app/app.css', '/app/app.js', '/app/store.js', '/app/sync.js', '/app/calendar.js', '/app/quick.js', '/app/manifest.webmanifest', '/app/icon-180.png', '/app/icon-192.png', '/app/icon-512.png',
  '/assets/scene.js', '/assets/icon.png',
];
addEventListener('install', e => e.waitUntil(caches.open('uphill-' + VERSION)
  .then(c => c.addAll(FILES.map(f => new Request(f, { cache: 'reload' })))).then(() => skipWaiting())));
addEventListener('activate', e => e.waitUntil(caches.keys()
  .then(keys => Promise.all(keys.filter(k => k.startsWith('uphill-') && k !== 'uphill-' + VERSION).map(k => caches.delete(k)))).then(() => clients.claim())));
addEventListener('fetch', e => {
  const url = new URL(e.request.url), path = url.pathname === '/app' || url.pathname === '/app/index.html' ? '/app/' : url.pathname;
  if (e.request.method !== 'GET' || url.origin !== location.origin || !FILES.includes(path)) return;
  e.respondWith(caches.match(path, { cacheName: 'uphill-' + VERSION }).then(hit => hit ?? fetch(e.request)));
});
