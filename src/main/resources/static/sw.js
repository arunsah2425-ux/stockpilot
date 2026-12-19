// StockPilot service worker: app shell cached, live data always from network.
const CACHE = "stockpilot-shell-v10";
const SHELL = [
  "/", "/index.html", "/offline.html", "/dashboard.html", "/billing.html",
  "/products.html", "/customers.html", "/credit.html", "/report.html",
  "/invoice.html", "/users.html", "/database.html", "/css/style.css", "/js/common.js",
  "/manifest.webmanifest", "/icons/icon-192.png", "/icons/icon-512.png",
  "/icons/apple-touch-icon.png", "/icons/favicon-32.png",
  "/icons/favicon-16.png", "/icons/icon-maskable-512.png"
];

self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(CACHE).then((c) => c.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return; // login, billing, uploads: straight to network
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return; // QR/photo CDNs: network as usual
  if (url.pathname.startsWith("/api/") || url.pathname.startsWith("/uploads/")) {
    event.respondWith(fetch(req)); // live data, never cached
    return;
  }
  if (req.mode === "navigate") {
    // Pages: network first so login/session state is always fresh.
    event.respondWith(
      fetch(req)
        .then((res) => {
          const copy = res.clone();
          caches.open(CACHE).then((c) => c.put(req, copy));
          return res;
        })
        .catch(() => caches.match(req).then((hit) => hit || caches.match("/offline.html")))
    );
    return;
  }
  // Static assets: network first so code updates apply at once, cache as offline backup.
  event.respondWith(
    fetch(req).then((res) => {
      if (res.ok) { const copy = res.clone(); caches.open(CACHE).then((c) => c.put(req, copy)); }
      return res;
    }).catch(() => caches.match(req))
  );
});
