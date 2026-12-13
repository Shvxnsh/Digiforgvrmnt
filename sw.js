const cacheName = "personal-locker-v2";
const paths = ["./","./index.html","./app.css","./app.js","./vault.js","./manifest.webmanifest",
  "./assets/icon-192.png","./assets/icon-512.png","./assets/metropolis_regular.otf",
  "./assets/metropolis_semi_bold.otf","./assets/metropolis_bold.otf",
  "./assets/brand_mark_white.png", "./assets/india_emblem_dark.png", "./assets/india_emblem_white.png",
  "./assets/issuer_aadhaar.png", "./assets/issuer_income_tax.png", "./assets/issuer_maharashtra_transport.png",
  "./assets/popular_pan.png", "./assets/popular_uan.png", "./assets/promo_umang.png",
  "./assets/ref_abha.png", "./assets/ref_activity.png", "./assets/ref_credential.png",
  "./assets/ref_fund.png", "./assets/ref_nominee.png", "./assets/state_andaman.png",
  "./assets/state_arunachal.png", "./assets/state_assam.png", "./assets/state_bihar.png",
  "./assets/utility_auth.png", "./assets/utility_consent.png", "./assets/utility_drive.png",
  "./assets/utility_scan.png", "./assets/utility_umang.png"];
const urls = paths.map(path => new URL(path,self.registration.scope).href);
self.addEventListener("install", event => {
  event.waitUntil(caches.open(cacheName)
    .then(cache => cache.addAll(urls.map(url => new Request(url, {cache:"reload"}))))
    .then(() => self.skipWaiting()));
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
