import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { ...cors, "Content-Type": "application/json" } });
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "Method not allowed" }, 405);
  try {
    const auth = req.headers.get("Authorization") || "";
    if (!auth.startsWith("Bearer ")) return reply({ error: "Admin Login जरूरी है।" }, 401);
    const url = Deno.env.get("SUPABASE_URL");
    const anon = Deno.env.get("SUPABASE_ANON_KEY");
    const service = Deno.env.get("STAFF_SERVICE_KEY");
    if (!url || !anon || !service) return reply({ error: "Server configuration missing" }, 500);
    const token = auth.slice(7);
    const userClient = createClient(url, anon, {
      global: { headers: { Authorization: "Bearer " + token } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: caller, error: callerError } = await userClient.auth.getUser();
    if (callerError || !caller.user) return reply({ error: "Admin session सही नहीं है।" }, 401);
    const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: adminRow, error: adminError } = await admin.from("admin_users")
      .select("user_id").eq("user_id", caller.user.id).eq("active", true).maybeSingle();
    if (adminError) return reply({ error: "Admin permission जाँची नहीं जा सकी।" }, 500);
    if (!adminRow) return reply({ error: "केवल Active Admin Customer Profile बदल सकता है।" }, 403);

    const body = await req.json();
    if (body?.action !== "update") return reply({ error: "Invalid action" }, 400);
    const id = String(body.user_id || "");
    const fullName = String(body.full_name || "").trim().replace(/\\s+/g, " ");
    const mobile = String(body.mobile || "").replace(/\\D/g, "");
    const address = String(body.address || "").trim();
    const status = String(body.account_status || "");
    if (!uuid.test(id)) return reply({ error: "Customer ID सही नहीं है।" }, 400);
    if (fullName.length < 2 || fullName.length > 100) return reply({ error: "Customer का नाम 2–100 अक्षर का रखें।" }, 400);
    if (!/^[6-9]\\d{9}$/.test(mobile)) return reply({ error: "सही 10 अंकों का मोबाइल नंबर भरें।" }, 400);
    if (address.length > 500) return reply({ error: "पता 500 अक्षरों से छोटा रखें।" }, 400);
    if (!["Active", "Pending", "Blocked"].includes(status)) return reply({ error: "Account Status मान्य नहीं है।" }, 400);

    const { data: profile, error: profileError } = await admin.from("customer_profiles")
      .select("user_id,full_name,mobile,address,account_status,customer_login_id")
      .eq("user_id", id).maybeSingle();
    if (profileError || !profile) return reply({ error: "Customer Account नहीं मिला।" }, 404);
    const { data: duplicate, error: duplicateError } = await admin.from("customer_profiles")
      .select("user_id").eq("mobile", mobile).neq("user_id", id).limit(1).maybeSingle();
    if (duplicateError) return reply({ error: "मोबाइल नंबर की जाँच नहीं हो सकी।" }, 500);
    if (duplicate) return reply({ error: "यह मोबाइल नंबर दूसरे Customer के खाते में मौजूद है।" }, 409);

    const { data: authRecord, error: authReadError } = await admin.auth.admin.getUserById(id);
    if (authReadError || !authRecord.user) return reply({ error: "Customer Login Account नहीं मिला।" }, 404);
    const oldUser = authRecord.user;
    const email = mobile + "@skdigital.test";
    const { error: authUpdateError } = await admin.auth.admin.updateUserById(id, {
      email, email_confirm: true,
      user_metadata: {
        ...(oldUser.user_metadata || {}),
        account_type: "customer", full_name: fullName, mobile,
        customer_login_id: mobile,
      },
    });
    if (authUpdateError) return reply({ error: "Customer Login Details अपडेट नहीं हुई।", detail: authUpdateError.message }, 400);

    const { data: saved, error: saveError } = await admin.from("customer_profiles")
      .update({
        full_name: fullName, mobile, customer_login_id: mobile,
        address: address || null, account_status: status,
        updated_at: new Date().toISOString(),
      })
      .eq("user_id", id)
      .select("user_id,full_name,mobile,customer_login_id,address,account_status,created_at,created_by_staff_id")
      .maybeSingle();
    if (saveError || !saved) {
      await admin.auth.admin.updateUserById(id, {
        email: oldUser.email,
        user_metadata: oldUser.user_metadata || {},
      });
      return reply({ error: "Customer Profile सेव नहीं हुई।", detail: saveError?.message || "No row updated" }, 500);
    }
    return reply({ success: true, customer: saved });
  } catch (error) {
    return reply({ error: error instanceof Error ? error.message : "Server error" }, 500);
  }
});
