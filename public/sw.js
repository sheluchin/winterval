// Offline support. The app registers this file as sw.js?v=<build>, the hash
// `bb release` writes into index.html, so this file itself never changes:
// V names the cache and the ?v= asset URLs, and a new build's URL makes the
// browser install the new worker.
//  - Page loads (any ./?tab=… URL): network first, so a new build shows on the
//    first launch after a deploy; offline, or no answer within NAV_WAIT_MS, the
//    cached app shell, which reads ?tab= itself.
//  - ?v=-stamped assets: cache first; a new build has new URLs.
//  - Everything else: from the cache, refreshed in the background.
const V = new URL(location).searchParams.get("v") || "dev";
const CACHE = "winterval-" + V;
const SHELL = ["./", "index.html", `style.css?v=${V}`, `js/main.js?v=${V}`, "manifest.webmanifest",
               "icons/icon-192.png", "icons/icon-512.png", "icons/icon-maskable-512.png"];
const NAV_WAIT_MS = 3000;

self.addEventListener("install", e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL)));
  self.skipWaiting();
});

self.addEventListener("activate", e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k)))));
  self.clients.claim();
});

const shell = c => c.match("index.html").then(r => r || c.match("./"));

async function page(e) {
  const c = await caches.open(CACHE);
  const net = fetch(e.request);
  // A redirected response can't answer a navigation; keep only the plain page.
  e.waitUntil(net.then(r => r.ok && !r.redirected && c.put("index.html", r.clone())).catch(() => {}));
  const slow = new Promise(ok => setTimeout(ok, NAV_WAIT_MS)).then(() => shell(c));
  try {
    // Flaky gym Wi-Fi: after NAV_WAIT_MS take the cached shell if there is one.
    return await Promise.race([net, slow.then(r => r || net)]);
  } catch {
    return (await shell(c)) || Response.error();
  }
}

async function asset(e) {
  const c = await caches.open(CACHE);
  const hit = await c.match(e.request);
  if (hit) return hit;
  return fetchAndKeep(e, c);
}

async function other(e) {
  const c = await caches.open(CACHE);
  const hit = await c.match(e.request);
  const net = fetchAndKeep(e, c);
  if (hit) { net.catch(() => {}); return hit; }
  return net;
}

function fetchAndKeep(e, c) {
  const net = fetch(e.request);
  e.waitUntil(net.then(r => r.ok && c.put(e.request, r.clone())).catch(() => {}));
  return net;
}

self.addEventListener("fetch", e => {
  if (e.request.method !== "GET") return;
  const url = new URL(e.request.url);
  if (url.origin !== location.origin) return;
  if (e.request.mode === "navigate") e.respondWith(page(e));
  else if (url.searchParams.has("v")) e.respondWith(asset(e));
  else e.respondWith(other(e));
});
