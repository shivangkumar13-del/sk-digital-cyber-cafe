const CACHE_NAME = "sk-digital-pwa-v1";
const APP_SHELL = ["/", "/assets/pwa-icon.svg"];
const APP_DOWNLOAD_UI = '<a class="sk-native-app-download" href="/app-download.html" aria-label="SK Digital Android App डाउनलोड करें">📲 ऐप डाउनलोड करें</a><style>.sk-native-app-download{position:fixed;left:50%;bottom:14px;transform:translateX(-50%);z-index:9997;display:flex;align-items:center;justify-content:center;min-height:48px;padding:11px 22px;border:2px solid #fff;border-radius:999px;background:linear-gradient(110deg,#087e59,#1746a2);color:#fff;text-decoration:none;font:900 15px/1.2 system-ui,sans-serif;white-space:nowrap;box-shadow:0 5px 0 #0b326c,0 10px 25px #071b4c55;transition:filter .2s,transform .2s}.sk-native-app-download:hover{filter:brightness(1.12);transform:translateX(-50%) translateY(-2px)}@media(max-width:480px){.sk-native-app-download{bottom:10px;min-height:44px;padding:10px 18px;font-size:14px}}</style>';
async function addAppDownloadLink(response) {
  if (!response || !response.ok || !(response.headers.get("content-type") || "").includes("text/html")) return response;
  const html = await response.text();
  if (html.includes("sk-native-app-download") || !html.includes("</body>")) {
    return new Response(html, { status: response.status, statusText: response.statusText, headers: response.headers });
  }
  const headers = new Headers(response.headers);
  headers.delete("content-length");
  headers.delete("content-encoding");
  headers.delete("etag");
  return new Response(html.replace("</body>", APP_DOWNLOAD_UI + "</body>"), {
    status: response.status, statusText: response.statusText, headers
  });
}
self.addEventListener("install", event => {
  event.waitUntil(caches.open(CACHE_NAME).then(cache => cache.addAll(APP_SHELL)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys.filter(key => key.startsWith("sk-digital-pwa-") && key !== CACHE_NAME).map(key => caches.delete(key)))).then(() => self.clients.claim()));
});
self.addEventListener("fetch", event => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== self.location.origin) return;
  // Never cache account pages, private customer/staff/admin data, or API responses.
  if ((url.pathname === "/" || url.pathname === "/index.html") && request.mode === "navigate") {
    event.respondWith((async () => {
      try {
        const response = await fetch(request);
        if (response.ok && url.pathname === "/") {
          const cache = await caches.open(CACHE_NAME);
          await cache.put("/", response.clone());
        }
        return await addAppDownloadLink(response);
      } catch {
        return await addAppDownloadLink((await caches.match("/")) || Response.error());
      }
    })());
    return;
  }
  if (url.pathname === "/assets/pwa-icon.svg") {
    event.respondWith(caches.match(request).then(cached => cached || fetch(request)));
  }
});
