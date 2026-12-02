import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (data: unknown, status = 200) => new Response(JSON.stringify(data), {
  status, headers: { ...corsHeaders, "Content-Type": "application/json" },
});

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return reply({ error: "Method not allowed" }, 405);

  try {
    const url = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const serviceKey = Deno.env.get("STAFF_SERVICE_KEY");
    if (!url || !anonKey || !serviceKey) return reply({ error: "Server configuration missing" }, 500);

    const body = await req.json();
    const identifier = String(body?.identifier || body?.mobile || "").trim();
    const mobile = identifier.replace(/\D/g, "");
    const password = body?.password;
    const isMobile = /^[6-9]\d{9}$/.test(identifier);
    const isStaffCode = /^[A-Za-z0-9_-]{4,32}$/.test(identifier);
    if ((!isMobile && !isStaffCode) || typeof password !== "string" || password.length < 1 || password.length > 72) {
      return reply({ error: "Staff ID / मोबाइल नंबर या Password सही नहीं है।" }, 400);
    }

    const adminClient = createClient(url, serviceKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const lookup = isMobile
      ? await adminClient.from("staff_profiles").select("user_id,login_email,active,mobile,staff_code").eq("mobile", mobile).maybeSingle()
      : await adminClient.from("staff_profiles").select("user_id,login_email,active,mobile,staff_code").ilike("staff_code", identifier).maybeSingle();
    const profile = lookup.data;
    const profileError = lookup.error;
    if (profileError || !profile || profile.active !== true || !profile.login_email) {
      return reply({ error: "मोबाइल नंबर या Password सही नहीं है।" }, 401);
    }

    const userClient = createClient(url, anonKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data, error } = await userClient.auth.signInWithPassword({
      email: profile.login_email,
      password,
    });
    if (error || !data.session || !data.user || data.user.id !== profile.user_id) {
      return reply({ error: "मोबाइल नंबर या Password सही नहीं है।" }, 401);
    }

    return reply({
      success: true,
      session: {
        access_token: data.session.access_token,
        refresh_token: data.session.refresh_token,
      },
    });
  } catch {
    return reply({ error: "Login अभी नहीं हो सका। कृपया दोबारा प्रयास करें।" }, 500);
  }
});
