import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS" };
const reply = (data: unknown, status = 200) => new Response(JSON.stringify(data), { status, headers: { ...cors, "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "Method not allowed" }, 405);
  try {
    const auth = req.headers.get("Authorization") || "";
    if (!auth.startsWith("Bearer ")) return reply({ error: "Login जरूरी है।" }, 401);
    const url = Deno.env.get("SUPABASE_URL");
    const anon = Deno.env.get("SUPABASE_ANON_KEY");
    const service = Deno.env.get("STAFF_SERVICE_KEY");
    if (!url || !anon || !service) return reply({ error: "Server configuration missing" }, 500);
    const token = auth.slice(7);
    const userClient = createClient(url, anon, { global: { headers: { Authorization: "Bearer " + token } }, auth: { persistSession: false, autoRefreshToken: false } });
    const { data: authData, error: authError } = await userClient.auth.getUser();
    if (authError || !authData.user) return reply({ error: "Login session सही नहीं है।" }, 401);
    const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
    const id = authData.user.id;
    const checks = await Promise.all([
      admin.from("admin_users").select("user_id").eq("user_id", id).eq("active", true).maybeSingle(),
      admin.from("staff_profiles").select("user_id").eq("user_id", id).eq("active", true).maybeSingle(),
      admin.from("special_staff_profiles").select("user_id").eq("user_id", id).eq("active", true).maybeSingle(),
    ]);
    if (checks.some(x => x.error)) return reply({ error: "Account स्थिति जाँची नहीं जा सकी।" }, 500);
    if (!checks.some(x => x.data)) return reply({ error: "केवल Active Account Password Change पूरा कर सकता है।" }, 403);
    const { data: current, error: getError } = await admin.auth.admin.getUserById(id);
    if (getError || !current.user) return reply({ error: "Auth Account नहीं मिला।" }, 404);
    const { error: updateError } = await admin.auth.admin.updateUserById(id, {
      user_metadata: { ...(current.user.user_metadata || {}), must_change_password: false },
      app_metadata: { ...(current.user.app_metadata || {}), must_change_password: false },
    });
    if (updateError) return reply({ error: "Password Change Flag हट नहीं पाया।" }, 500);
    return reply({ success: true, must_change_password: false });
  } catch (error) {
    return reply({ error: error instanceof Error ? error.message : "Server error" }, 500);
  }
});
