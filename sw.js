const cacheName = "personal-locker-v1";
const paths = ["./","./index.html","./app.css","./app.js","./vault.js","./manifest.webmanifest",
  "./assets/icon-192.png","./assets/icon-512.png","./assets/metropolis_regular.otf",
  "./assets/metropolis_semi_bold.otf","./assets/metropolis_bold.otf"];
const urls = paths.map(path => new URL(path,self.registration.scope).href);
self.addEventListener("install", event => {
  event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(urls)));
});
self.addEventListener("activate", event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys
    .filter(key => key.startsWith("personal-locker-") && key !== cacheName).map(key => caches.delete(key))))
    .then(() => self.clients.claim()));
});
self.addEventListener("fetch", event => {
  if (event.request.method !== "GET" || !urls.includes(event.request.url)) return;
  event.respondWith(caches.open(cacheName).then(async cache =>
    await cache.match(event.request) || fetch(event.request)));
});
