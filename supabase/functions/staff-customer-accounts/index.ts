import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (data: unknown, status = 200) => new Response(JSON.stringify(data), {
  status, headers: { ...corsHeaders, "Content-Type": "application/json" },
});

function makeLoginId() {
  const bytes = crypto.getRandomValues(new Uint8Array(8));
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  return "SKC" + Array.from(bytes, b => alphabet[b % alphabet.length]).join("");
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return reply({ error: "Method not allowed" }, 405);

  try {
    const authHeader = req.headers.get("Authorization");
    if (!authHeader?.startsWith("Bearer ")) return reply({ error: "Staff login जरूरी है।" }, 401);

    const url = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const serviceKey = Deno.env.get("STAFF_SERVICE_KEY");
    if (!url || !anonKey || !serviceKey) return reply({ error: "Server configuration missing" }, 500);

    const token = authHeader.slice(7);
    const userClient = createClient(url, anonKey, {
      global: { headers: { Authorization: `Bearer ${token}` } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: userData, error: userError } = await userClient.auth.getUser();
    if (userError || !userData.user) return reply({ error: "Login session सही नहीं है।" }, 401);

    const adminClient = createClient(url, serviceKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const [staffResult, adminResult] = await Promise.all([
      adminClient.from("staff_profiles").select("user_id").eq("user_id", userData.user.id).eq("active", true).maybeSingle(),
      adminClient.from("admin_users").select("user_id").eq("user_id", userData.user.id).eq("active", true).maybeSingle(),
    ]);
    if (staffResult.error || adminResult.error) return reply({ error: "Staff permission जाँच नहीं हो सकी।" }, 500);
    if (!staffResult.data && !adminResult.data) return reply({ error: "केवल Active Staff या Admin यह काम कर सकते हैं।" }, 403);

    const body = await req.json();
    const action = body?.action;
    const mobile = String(body?.mobile || "").replace(/\D/g, "");
    const password = body?.password;
    if (!/^[6-9]\d{9}$/.test(mobile)) return reply({ error: "सही 10 अंकों का मोबाइल नंबर भरें।" }, 400);
    if (typeof password !== "string" || password.length < 8 || password.length > 72) {
      return reply({ error: "Password 8 से 72 अक्षरों का होना चाहिए।" }, 400);
    }

    if (action === "reset") {
      const { data: profile, error: profileError } = await adminClient.from("customer_profiles")
        .select("user_id,customer_login_id,full_name,created_by_staff_id").eq("mobile", mobile).maybeSingle();
      if (profileError) return reply({ error: "इस मोबाइल नंबर पर एक से अधिक Customer रिकॉर्ड हैं या जाँच में समस्या है। Admin से संपर्क करें।" }, 409);
      if (!profile) return reply({ error: "इस मोबाइल नंबर से कोई Customer Account नहीं मिला।" }, 404);
      if (!adminResult.data && profile.created_by_staff_id !== userData.user.id) {
        return reply({ error: "Staff केवल अपने द्वारा बनाए गए Customer का Password Reset कर सकता है।" }, 403);
      }

      let loginId = mobile;
      const { data: authRecord, error: authReadError } = await adminClient.auth.admin.getUserById(profile.user_id);
      if (authReadError || !authRecord.user) return reply({ error: "Customer Account नहीं मिला।" }, 404);
      const updatePayload: Record<string, unknown> = {
        password,
        email: `${mobile}@skdigital.test`,
        email_confirm: true,
        user_metadata: {
          ...(authRecord.user.user_metadata || {}), account_type: "customer",
          full_name: profile.full_name, mobile, customer_login_id: loginId,
        },
      };
      const { error: updateError } = await adminClient.auth.admin.updateUserById(profile.user_id, updatePayload);
      if (updateError) return reply({ error: "Password Reset नहीं हुआ।", detail: updateError.message }, 500);
      const { error: idError } = await adminClient.from("customer_profiles")
        .update({ customer_login_id: loginId }).eq("user_id", profile.user_id);
      if (idError) return reply({ error: "Password Reset हुआ, लेकिन Login ID सेव नहीं हुई। Admin से संपर्क करें।" }, 500);
      return reply({ success: true, action: "reset", login_id: loginId, full_name: profile.full_name, mobile });
    }

    if (action !== "create") return reply({ error: "Invalid action" }, 400);
    if (!staffResult.data && !adminResult.data) return reply({ error: "केवल Active Admin या Staff नई Customer ID बना सकते हैं।" }, 403);
    const fullName = String(body?.full_name || "").trim();
    const address = String(body?.address || "").trim();
    if (fullName.length < 2 || fullName.length > 100) return reply({ error: "Customer का पूरा नाम भरें।" }, 400);
    if (address.length > 500) return reply({ error: "पता 500 अक्षरों से छोटा रखें।" }, 400);

    const chatThreadId = typeof body?.chat_thread_id === "string" ? body.chat_thread_id : "";
    let referralThread: any = null;
    if (chatThreadId) {
      const { data: requestThread, error: requestError } = await adminClient.from("customer_chat_threads")
        .select("id,customer_user_id,customer_name,customer_mobile,referred_customer_name,referred_customer_mobile,created_customer_user_id,assigned_staff_id,status")
        .eq("id", chatThreadId).maybeSingle();
      if (requestError || !requestThread) return reply({ error: "Customer की Chat ID Request नहीं मिली।" }, 404);
      if (!requestThread.customer_user_id || !requestThread.referred_customer_name || !requestThread.referred_customer_mobile) {
        return reply({ error: "यह Chat नई Customer ID Request नहीं है।" }, 400);
      }
      const { data: referrerProfile, error: referrerError } = await adminClient.from("customer_profiles")
        .select("account_status,first_login_at").eq("user_id", requestThread.customer_user_id).maybeSingle();
      if (referrerError || !referrerProfile || referrerProfile.account_status !== "Active" || !referrerProfile.first_login_at) {
        return reply({ error: "Referral भेजने वाला Customer Account Active नहीं है।" }, 403);
      }
      if (requestThread.created_customer_user_id) return reply({ error: "इस Chat Request पर Customer Account पहले ही बनाया जा चुका है।" }, 409);
      if (requestThread.status !== "Open") return reply({ error: "यह Chat Request बंद है।" }, 409);
      if (requestThread.assigned_staff_id && requestThread.assigned_staff_id !== userData.user.id && !adminResult.data) {
        return reply({ error: "यह Request किसी दूसरे Staff को Assign है।" }, 403);
      }
      if (requestThread.referred_customer_mobile !== mobile || requestThread.referred_customer_name.trim().toLowerCase() !== fullName.toLowerCase()) {
        return reply({ error: "Customer का नाम/मोबाइल Chat Request से मेल नहीं खाता।" }, 400);
      }
      if (requestThread.customer_user_id === userData.user.id) return reply({ error: "Self referral की अनुमति नहीं है।" }, 400);
      referralThread = requestThread;
    }

    const { data: existing, error: existingError } = await adminClient.from("customer_profiles")
      .select("user_id,customer_login_id,full_name").eq("mobile", mobile).maybeSingle();
    if (existingError) return reply({ error: "मोबाइल नंबर की जाँच नहीं हो सकी; संभव है यह नंबर एक से अधिक खातों में हो।" }, 409);
    if (existing) return reply({ error: "इस मोबाइल नंबर पर Customer Account पहले से मौजूद है। Duplicate ID नहीं बनाई जाएगी। Admin से मौजूदा Customer की जाँच करवाएँ।" }, 409);

    // Create the login now, but keep the profile Pending until Admin approval.
    const loginId = mobile;
    const email = `${mobile}@skdigital.test`;
    const { data: authData, error: authCreateError } = await adminClient.auth.admin.createUser({
      email,
      email_confirm: true,
      password,
      user_metadata: {
        account_type: "customer",
        full_name: fullName,
        mobile,
        customer_login_id: loginId,
        ...(staffResult.data ? { created_by_staff_id: userData.user.id } : { created_by_admin_id: userData.user.id }),
      },
    });
    if (authCreateError || !authData.user) {
      return reply({ error: "Customer Login ID नहीं बन पाई।", detail: authCreateError?.message }, 500);
    }
    const authUser = authData.user;

    const { data: savedProfile, error: saveError } = await adminClient.from("customer_profiles")
      .update({
        customer_login_id: loginId,
        full_name: fullName,
        mobile,
        address: address || null,
        created_by_staff_id: staffResult.data ? userData.user.id : null,
        account_status: adminResult.data ? "Active" : "Pending",
      })
      .eq("user_id", authUser.id)
      .select("customer_number,customer_login_id,full_name,account_status")
      .single();
    if (saveError || !savedProfile) {
      await adminClient.auth.admin.deleteUser(authUser.id);
      return reply({ error: "Customer Profile सेव नहीं हुई।", detail: saveError?.message }, 500);
    }

    let referralRewardEligible = false;
    if (referralThread) {
      {
        const { data: linkedProfile, error: linkError } = await adminClient.from("customer_profiles")
          .update({ referred_by_user_id: referralThread.customer_user_id, referral_code_applied_at: new Date().toISOString() })
          .eq("user_id", authUser.id).is("referred_by_user_id", null)
          .select("user_id").maybeSingle();
        if (linkError) return reply({ error: "Referrer link सुरक्षित नहीं हो पाया।", detail: linkError.message }, 500);
        if (linkedProfile) {
          const { error: referralError } = await adminClient.from("customer_referrals").insert({
            referrer_user_id: referralThread.customer_user_id,
            referred_user_id: authUser.id,
            referral_code: "CUSTOMER_CHAT",
            status: "pending",
            reward_coins: 20
          });
          if (referralError) return reply({ error: "Referral record सेव नहीं हुआ।", detail: referralError.message }, 500);
          referralRewardEligible = true;
        }
      }
      const { error: requestUpdateError } = await adminClient.from("customer_chat_threads")
        .update({ created_customer_user_id: authUser.id, updated_at: new Date().toISOString() })
        .eq("id", referralThread.id).is("created_customer_user_id", null);
      if (requestUpdateError) return reply({ error: "Customer बन गया, लेकिन Chat Request अपडेट नहीं हुई।", detail: requestUpdateError.message }, 500);
    }

    return reply({
      success: true, action: "create", login_id: savedProfile.customer_login_id,
      customer_number: savedProfile.customer_number, full_name: savedProfile.full_name, mobile,
      reused_existing_account: false,
      account_status: savedProfile.account_status,
      approval_message: adminResult.data ? "Admin द्वारा बनाई गई Customer ID तुरंत Active है।" : "Customer ID Admin Approval Pending है। Admin के Approve करने के बाद ही Login चालू होगा।",
      referral_reward_eligible: referralRewardEligible,
      referral_message: referralRewardEligible
        ? "Admin Approval के बाद Customer पहली Login करेगा तो Referrer को ₹20 Bonus Coins मिलेंगे।"
        : (referralThread ? "मौजूदा Customer Account मिला; Referral Reward नहीं दिया जाएगा।" : null),
    });
  } catch (error) {
    return reply({ error: error instanceof Error ? error.message : "Unexpected server error" }, 500);
  }
});