// نسخة بسيطة: أي فتح للبرنامج بيجيب آخر نسخة من النت، والكاش للطوارئ بس.
const C = 'attendance-v10';
const CORE = ['./', './index.html', './manifest.webmanifest', './icon-192.png', './icon-512.png', './vendor/leaflet.js', './vendor/leaflet.css'];

self.addEventListener('install', e => {
  self.skipWaiting();
  e.waitUntil(caches.open(C).then(c => c.addAll(CORE)).catch(() => {}));
});

self.addEventListener('activate', e => e.waitUntil(
  caches.keys()
    .then(ks => Promise.all(ks.filter(k => k !== C).map(k => caches.delete(k))))
    .then(() => self.clients.claim())
));

self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET') return;
  let vu;try{vu=new URL(req.url)}catch(err){return}
  if (vu.pathname.indexOf('version.json') >= 0) return;   // ملف النسخة للشبكة دايمًا — الكاش بيقفل التحديث
  const isDoc = req.mode === 'navigate' || (req.headers.get('accept') || '').indexOf('text/html') >= 0;
  if (isDoc) {
    e.respondWith(
      fetch(req)
        .then(r => { const cp = r.clone(); caches.open(C).then(c => c.put('./index.html', cp)); return r; })
        .catch(() => caches.match('./index.html').then(h => h || caches.match('./')))
    );
    return;
  }
  e.respondWith(caches.match(req, { ignoreSearch: true }).then(hit => hit || fetch(req)));
});
