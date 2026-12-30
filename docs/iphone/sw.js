const CACHE = "qingye-scan-app-140-1",
  PREFIX = "qingye-scan-app-";
const app = [
  "./",
  "./index.html",
  "./app.js",
  "./recognize.js",
  "./style.css",
  "./app.webmanifest",
  "./icon-180.png",
  "./icon-192.png",
  "./icon-512.png",
];
self.addEventListener("install", (e) =>
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(app))),
);
self.addEventListener("activate", (e) =>
  e.waitUntil(
    (async () => {
      for (const key of await caches.keys())
        if (key.startsWith(PREFIX) && key !== CACHE) await caches.delete(key);
      await self.clients.claim();
    })(),
  ),
);
self.addEventListener("fetch", (e) => {
  const url = e.request.url,
    base = self.registration.scope;
  if (e.request.method !== "GET" || !url.startsWith(base)) return;
  const model = url.startsWith(base + "ocr/");
  if (!model && !app.some((item) => new URL(item, base).href === url)) return;
  e.respondWith(
    (async () => {
      const c = await caches.open(CACHE),
        hit = await c.match(e.request);
      if (hit) return hit;
      const response = await fetch(e.request);
      if (model && response.ok)
        await c.put(e.request, response.clone()).catch(() => {});
      return response;
    })(),
  );
});
