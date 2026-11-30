import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const URL = Deno.env.get("SUPABASE_URL")!;
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const db = createClient(URL, SERVICE_KEY, { auth: { persistSession: false } });
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json"
};
const reply = (data: unknown, status = 200) => new Response(JSON.stringify(data), { status, headers: cors });
const hash = async (value: string) => {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(bytes)).map(x => x.toString(16).padStart(2, "0")).join("");
};
const clean = (v: unknown, max: number) => String(v ?? "").trim().slice(0, max);

async function allowRequest(scope: string, key: string, limit: number, windowSeconds: number) {
  const { data, error } = await db.rpc("consume_api_rate_limit", {
    p_scope: scope, p_key: key, p_limit: limit, p_window_seconds: windowSeconds
  });
  if (error) throw error;
  return data === true;
}


Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "POST only" }, 405);
  if (!URL || !SERVICE_KEY) return reply({ error: "Server configuration missing", hasUrl: !!URL, hasServiceKey: !!SERVICE_KEY }, 500);
  try {
    const body = await req.json();
    const action = clean(body.action, 20);
    const token = clean(body.token, 100);
    if (!/^[a-f0-9]{64}$/i.test(token)) return reply({ error: "गलत Chat Access Code" }, 401);
    const tokenHash = await hash(token);

    if (action === "start") {
      const name = clean(body.name, 100);
      const mobile = clean(body.mobile, 10);
      if (name.length < 2) return reply({ error: "अपना सही नाम लिखें।" }, 400);
      if (!(await allowRequest("chat_start", await hash(mobile), 5, 3600))) {
        return reply({ error: "इस मोबाइल से बहुत अधिक चैट शुरू हुई हैं। कृपया एक घंटे बाद प्रयास करें।" }, 429);
      }
      if (!/^[6-9][0-9]{9}$/.test(mobile)) return reply({ error: "सही 10 अंकों का मोबाइल नंबर लिखें।" }, 400);
      const since = new Date(Date.now() - 60 * 60 * 1000).toISOString();
      const { count } = await db.from("customer_chat_threads").select("id", { count: "exact", head: true }).eq("customer_mobile", mobile).gte("created_at", since);
      if ((count || 0) >= 5) return reply({ error: "इस मोबाइल से अभी बहुत अधिक चैट शुरू हुई हैं। कृपया कुछ समय बाद प्रयास करें।" }, 429);
      const { data, error } = await db.from("customer_chat_threads").insert({
        customer_name: name, customer_mobile: mobile, token_hash: tokenHash
      }).select("id,customer_name,customer_mobile,status,created_at").single();
      if (error) throw error;
      return reply({ success: true, thread: data, messages: [] });
    }

    const { data: thread, error: threadError } = await db.from("customer_chat_threads")
      .select("id,customer_name,customer_mobile,status,created_at")
      .eq("token_hash", tokenHash).maybeSingle();
    if (threadError) throw threadError;
    if (!thread) return reply({ error: "Chat Access Code नहीं मिला। सही Code डालें।" }, 404);

    if (action === "read") {
      if (!(await allowRequest("chat_read", await hash(thread.id), 120, 60))) {
        return reply({ error: "बहुत तेज़ी से चैट refresh हो रही है। एक मिनट बाद प्रयास करें।" }, 429);
      }
      const { data, error } = await db.from("customer_chat_messages")
        .select("id,sender_role,sender_name,message,created_at")
        .eq("thread_id", thread.id).order("created_at", { ascending: true }).limit(200);
      if (error) throw error;
      return reply({ success: true, thread, messages: data || [] });
    }

    if (action === "send") {
      if (thread.status !== "Open") return reply({ error: "यह चैट बंद कर दी गई है।" }, 403);
      if (!(await allowRequest("chat_send", await hash(thread.id), 8, 60))) {
        return reply({ error: "आपने बहुत जल्दी संदेश भेजे हैं। एक मिनट बाद प्रयास करें।" }, 429);
      }
      const message = clean(body.message, 4000);
      if (!message) return reply({ error: "संदेश खाली नहीं हो सकता।" }, 400);
      const since = new Date(Date.now() - 60 * 1000).toISOString();
      const { count } = await db.from("customer_chat_messages").select("id", { count: "exact", head: true })
        .eq("thread_id", thread.id).eq("sender_role", "customer").gte("created_at", since);
      if ((count || 0) >= 8) return reply({ error: "आपने जल्दी-जल्दी कई संदेश भेजे हैं। एक मिनट बाद प्रयास करें।" }, 429);
      const { error } = await db.from("customer_chat_messages").insert({
        thread_id: thread.id, sender_role: "customer", sender_name: thread.customer_name, message
      });
      if (error) throw error;
      return reply({ success: true });
    }
    return reply({ error: "Invalid action" }, 400);
  } catch (error) {
    console.error("customer-chat request failed", error);
    return reply({ error: error instanceof Error ? error.message : "Server error" }, 500);
  }
});