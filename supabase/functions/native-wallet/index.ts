import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const URL = Deno.env.get("SUPABASE_URL") ?? "";
const ANON = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const SERVICE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? Deno.env.get("STAFF_SERVICE_KEY") ?? "";
const db = createClient(URL, SERVICE, { auth: { persistSession: false, autoRefreshToken: false } });
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, x-client-info, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { ...cors, "Content-Type": "application/json" } });
const isUuid = (value: string) => /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value);

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "POST only" }, 405);
  if (!URL || !ANON || !SERVICE) return reply({ error: "Server configuration missing" }, 500);

  try {
    const authorization = req.headers.get("Authorization") || "";
    if (!authorization.startsWith("Bearer ")) return reply({ error: "Login जरूरी है।" }, 401);

    const userClient = createClient(URL, ANON, {
      global: { headers: { Authorization: authorization } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: auth, error: authError } = await userClient.auth.getUser();
    if (authError || !auth.user) return reply({ error: "Login session अमान्य है।" }, 401);
    const uid = auth.user.id;

    const [adminResult, staffResult, customerResult, specialResult] = await Promise.all([
      db.from("admin_users").select("user_id").eq("user_id", uid).eq("active", true).maybeSingle(),
      db.from("staff_profiles").select("user_id").eq("user_id", uid).eq("active", true).maybeSingle(),
      db.from("customer_profiles").select("user_id,account_status").eq("user_id", uid).maybeSingle(),
      db.from("special_staff_profiles").select("user_id,active").eq("user_id", uid).eq("active", true).maybeSingle(),
    ]);
    if (adminResult.error || staffResult.error || customerResult.error || specialResult.error) {
      return reply({ error: "Account permission जाँची नहीं जा सकी।" }, 500);
    }
    const admin = Boolean(adminResult.data);
    const staff = Boolean(staffResult.data);
    const activeCustomer = customerResult.data?.account_status?.toLowerCase() === "active";
    const specialStaff = Boolean(specialResult.data);
    if (!admin && !staff && !activeCustomer && !specialStaff) {
      return reply({ error: "Active SK Digital account जरूरी है।" }, 403);
    }

    const body = await req.json();
    const action = String(body?.action || "");

    if (action === "summary") {
      const target = admin && body.user_id ? String(body.user_id) : uid;
      if (!isUuid(target)) return reply({ error: "Wallet Account ID सही नहीं है।" }, 400);
      if (target !== uid && !admin) return reply({ error: "अनुमति नहीं है।" }, 403);

      if (target !== uid) {
        const { data: targetCustomer, error: targetError } = await db.from("customer_profiles")
          .select("user_id").eq("user_id", target).maybeSingle();
        if (targetError) return reply({ error: "Customer Account जाँचा नहीं जा सका।" }, 500);
        if (!targetCustomer) return reply({ error: "Customer नहीं मिला।" }, 404);
      }

      const [walletResult, txResult, requestResult, referralResult] = await Promise.all([
        db.from("wallet_accounts").select("balance,updated_at").eq("user_id", target).maybeSingle(),
        db.from("wallet_transactions")
          .select("id,amount,direction,category,reference,note,created_at")
          .eq("user_id", target).order("created_at", { ascending: false }).limit(50),
        admin
          ? db.from("staff_finance_requests")
              .select("id,staff_user_id,entry_type,amount,note,status,admin_note,created_at")
              .eq("status", "pending").order("created_at", { ascending: true }).limit(100)
          : staff
            ? db.from("staff_finance_requests")
                .select("id,entry_type,amount,note,status,admin_note,created_at")
                .eq("staff_user_id", uid).order("created_at", { ascending: false }).limit(50)
            : Promise.resolve({ data: [], error: null } as any),
        db.from("customer_referrals")
          .select("id,referred_user_id,referral_code,reward_coins,status,bonus_awarded_at,created_at")
          .eq("referrer_user_id", target).order("created_at", { ascending: false }).limit(100),
      ]);
      if (walletResult.error || txResult.error || requestResult.error || referralResult.error) {
        return reply({ error: "Wallet data लोड नहीं हुआ।" }, 500);
      }
      return reply({
        success: true,
        balance: walletResult.data?.balance ?? 0,
        transactions: txResult.data ?? [],
        finance_requests: requestResult.data ?? [],
        referrals: referralResult.data ?? [],
      });
    }

    if (action === "staff_request") {
      if (!staff) return reply({ error: "केवल Active Staff खर्च/कमीशन अनुरोध भेज सकता है।" }, 403);
      const type = String(body.request_type || "");
      const amount = Number(body.amount);
      const note = String(body.details || "").trim();
      if (!["expense", "commission"].includes(type) || !Number.isFinite(amount) ||
          amount <= 0 || amount > 1000000 || note.length < 2 || note.length > 1000) {
        return reply({ error: "राशि, अनुरोध प्रकार या विवरण सही नहीं है।" }, 400);
      }
      const { data, error } = await db.from("staff_finance_requests")
        .insert({ staff_user_id: uid, entry_type: type, amount, note })
        .select("id,status,entry_type,amount,note,created_at").single();
      if (error) return reply({ error: "Finance अनुरोध सेव नहीं हुआ।", detail: error.message }, 500);
      return reply({ success: true, request: data, message: "अनुरोध Admin Approval के लिए भेज दिया गया।" });
    }

    if (action === "admin_credit") {
      if (!admin) return reply({ error: "केवल Active Admin Wallet में राशि जोड़ सकता है।" }, 403);
      const target = String(body.user_id || "");
      const amount = Number(body.amount);
      const reason = String(body.reason || "Admin Wallet Recharge").trim().slice(0, 160);
      if (!isUuid(target) || !Number.isFinite(amount) || amount <= 0 || amount > 1000000) {
        return reply({ error: "Customer या राशि सही नहीं है।" }, 400);
      }
      const { data: profile, error: profileError } = await db.from("customer_profiles")
        .select("user_id,account_status").eq("user_id", target).maybeSingle();
      if (profileError) return reply({ error: "Customer जाँचा नहीं जा सका।" }, 500);
      if (!profile || profile.account_status?.toLowerCase() !== "active") {
        return reply({ error: "केवल Active Customer का Wallet Recharge किया जा सकता है।" }, 404);
      }
      const { data: next, error: creditError } = await db.rpc("apply_wallet_credit", {
        p_user_id: target, p_amount: amount, p_reason: reason, p_reference_id: null, p_created_by: uid,
      });
      if (creditError) return reply({ error: creditError.message || "Wallet Recharge विफल हुआ।" }, 409);
      return reply({ success: true, balance: next });
    }

    if (action === "admin_review_finance") {
      if (!admin) return reply({ error: "केवल Active Admin अनुरोध जाँच सकता है।" }, 403);
      const id = String(body.request_id || "");
      const decision = String(body.decision || "");
      if (!isUuid(id) || !["approve", "reject"].includes(decision)) {
        return reply({ error: "Review विवरण सही नहीं हैं।" }, 400);
      }
      const { data, error } = await db.rpc("review_staff_finance_request", {
        p_request_id: id, p_decision: decision, p_admin_user_id: uid,
      });
      if (error) return reply({ error: error.message || "Finance request review विफल" }, 409);
      return reply(data);
    }

    return reply({ error: "अमान्य action" }, 400);
  } catch (error) {
    return reply({ error: error instanceof Error ? error.message : "Server error" }, 500);
  }
});
