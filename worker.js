const SUPABASE_URL = "https://vbanawzfmubiezizuntg.supabase.co";
const SUPABASE_PUBLISHABLE_KEY = "sb_publishable_MB4tOykr7to-2joVAgiiEg_WhZjI0B9";
const ALLOWED_ORIGINS = new Set([
  "https://skdigi.pages.dev",
  "https://sk-digital-cyber-cafe.shivangkumar13.workers.dev"
]);

function json(data, status, origin) {
  const headers = new Headers({
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff"
  });
  if (origin && ALLOWED_ORIGINS.has(origin)) {
    headers.set("Access-Control-Allow-Origin", origin);
    headers.set("Access-Control-Allow-Methods", "POST, OPTIONS");
    headers.set("Access-Control-Allow-Headers", "Authorization, Content-Type");
    headers.set("Vary", "Origin");
  }
  return new Response(JSON.stringify(data), { status, headers });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname !== "/api/visitor") {
      const assetResponse = await env.ASSETS.fetch(request);
      if ((url.pathname === "/" || url.pathname === "/index.html") &&
          assetResponse.ok &&
          (assetResponse.headers.get("content-type") || "").includes("text/html")) {
        return new HTMLRewriter().on("body", {
          element(element) {
            element.append(
              '<a class="sk-native-app-download" href="/app-download.html" aria-label="SK Digital Android App डाउनलोड करें">📲 ऐप डाउनलोड करें</a><style>.sk-native-app-download{position:fixed;left:50%;bottom:14px;transform:translateX(-50%);z-index:9997;display:flex;align-items:center;justify-content:center;min-height:48px;padding:11px 22px;border:2px solid #fff;border-radius:999px;background:linear-gradient(110deg,#087e59,#1746a2);color:#fff;text-decoration:none;font:900 15px/1.2 system-ui,sans-serif;white-space:nowrap;box-shadow:0 5px 0 #0b326c,0 10px 25px #071b4c55;transition:filter .2s,transform .2s}.sk-native-app-download:hover{filter:brightness(1.12);transform:translateX(-50%) translateY(-2px)}@media(max-width:480px){.sk-native-app-download{bottom:10px;min-height:44px;padding:10px 18px;font-size:14px}}</style>',
              { html: true }
            );
          }
        }).transform(assetResponse);
      }
      return assetResponse;
    }

    const origin = request.headers.get("Origin") || "";
    if (!ALLOWED_ORIGINS.has(origin)) {
      return json({ ok: false, error: "Origin not allowed" }, 403, "");
    }

    if (request.method === "OPTIONS") {
      return json({ ok: true }, 200, origin);
    }
    if (request.method !== "POST") {
      return json({ ok: false, error: "Method not allowed" }, 405, origin);
    }
    const contentType = request.headers.get("Content-Type") || "";
    if (!contentType.toLowerCase().includes("application/json")) {
      return json({ ok: false, error: "JSON required" }, 415, origin);
    }

    let body;
    try {
      const raw = await request.text();
      if (new TextEncoder().encode(raw).byteLength > 2048) {
        return json({ ok: false, error: "Request too large" }, 413, origin);
      }
      body = JSON.parse(raw);
    } catch {
      return json({ ok: false, error: "Invalid request" }, 400, origin);
    }

    const sessionId = String(body?.session_id || "");
    const pagePath = String(body?.page_path || "/");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(sessionId) ||
        !pagePath.startsWith("/") || pagePath.length > 200 || /[\r\n]/.test(pagePath)) {
      return json({ ok: false, error: "Invalid visitor data" }, 400, origin);
    }

    const incomingAuth = request.headers.get("Authorization") || "";
    if (incomingAuth && (!/^Bearer\s+\S{20,8192}$/i.test(incomingAuth))) {
      return json({ ok: false, error: "Invalid authorization" }, 401, origin);
    }

    const cf = request.cf || {};
    const headers = {
      "apikey": SUPABASE_PUBLISHABLE_KEY,
      "Authorization": incomingAuth || "Bearer " + SUPABASE_PUBLISHABLE_KEY,
      "Content-Type": "application/json",
      "cf-connecting-ip": request.headers.get("CF-Connecting-IP") || "",
      "cf-ipcountry": String(cf.country || ""),
      "cf-region": String(cf.region || ""),
      "x-geo-region-code": String(cf.regionCode || ""),
      "cf-ipcity": String(cf.city || ""),
      "x-geo-timezone": String(cf.timezone || ""),
      "user-agent": request.headers.get("User-Agent") || ""
    };

    try {
      const upstream = await fetch(SUPABASE_URL + "/rest/v1/rpc/record_site_visit", {
        method: "POST",
        headers,
        body: JSON.stringify({ p_session_id: sessionId, p_page_path: pagePath })
      });
      if (!upstream.ok) {
        return json({ ok: false, error: "Visitor record could not be saved" }, 502, origin);
      }
      return json({ ok: true }, 200, origin);
    } catch {
      return json({ ok: false, error: "Visitor service unavailable" }, 502, origin);
    }
  }
};
