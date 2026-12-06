import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (data: unknown, status = 200) => new Response(JSON.stringify(data), {
  status, headers: { ...corsHeaders, "Content-Type": "application/json" },
});
const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
function makeStaffCode() {
  const bytes = crypto.getRandomValues(new Uint8Array(8));
  return "SKS" + Array.from(bytes, b => alphabet[b % alphabet.length]).join("");
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return reply({ error: "Method not allowed" }, 405);

  let adminClient: ReturnType<typeof createClient> | null = null;
  let createdUserId: string | null = null;
  let uploadedPath: string | null = null;

  try {
    const authHeader = req.headers.get("Authorization");
    if (!authHeader?.startsWith("Bearer ")) return reply({ error: "Admin Login जरूरी है।" }, 401);
    const url = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const serviceKey = Deno.env.get("STAFF_SERVICE_KEY");
    if (!url || !anonKey || !serviceKey) return reply({ error: "Server configuration missing" }, 500);

    const token = authHeader.slice(7);
    const userClient = createClient(url, anonKey, {
      global: { headers: { Authorization: "Bearer " + token } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: authData, error: authError } = await userClient.auth.getUser();
    if (authError || !authData.user) return reply({ error: "Admin session सही नहीं है।" }, 401);

    adminClient = createClient(url, serviceKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: admin, error: adminError } = await adminClient.from("admin_users")
      .select("user_id").eq("user_id", authData.user.id).eq("active", true).maybeSingle();
    if (adminError) return reply({ error: "Admin permission जाँची नहीं जा सकी।" }, 500);
    if (!admin) return reply({ error: "केवल Active Admin Staff ID बना या बदल सकता है।" }, 403);

    const body = await req.json();
    const action = body?.action;
    const password = body?.password;

    if (action === "list") {
      const { data: staff, error: staffError } = await adminClient.from("staff_profiles")
        .select("user_id,staff_name,staff_code,login_email,active,mobile,permissions,photo_path,created_at")
        .order("created_at", { ascending: false })
        .limit(100);
      if (staffError) return reply({ error: "Team Directory लोड नहीं हुई: " + staffError.message }, 500);
      return reply({ success: true, staff: staff || [] });
    }

    if (action === "get_photo_urls") {
      const ids = Array.isArray(body?.staff_user_ids)
        ? body.staff_user_ids.filter((id: unknown) => typeof id === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)).slice(0, 200)
        : [];
      if (!ids.length) return reply({ success: true, photos: {} });
      const { data: profiles, error: profilesError } = await adminClient.from("staff_profiles")
        .select("user_id,photo_path").in("user_id", ids);
      if (profilesError) return reply({ error: "Staff Photos लोड नहीं हो सकीं।" }, 500);
      const photos: Record<string, string> = {};
      for (const profile of profiles || []) {
        if (!profile.photo_path || !profile.photo_path.startsWith(profile.user_id + "/")) continue;
        const { data: signed, error: signError } = await adminClient.storage.from("staff-avatars")
          .createSignedUrl(profile.photo_path, 3600);
        if (!signError && signed?.signedUrl) photos[profile.user_id] = signed.signedUrl;
      }
      return reply({ success: true, photos });
    }

    if (action === "update_photo") {
      const staffUserId = String(body?.staff_user_id || "");
      const photoBase64 = String(body?.photo_base64 || "");
      const photoMime = String(body?.photo_mime || "");
      if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(staffUserId)) {
        return reply({ error: "Valid Staff ID required" }, 400);
      }
      if (!["image/jpeg", "image/png", "image/webp"].includes(photoMime)) {
        return reply({ error: "JPG, PNG या WEBP फोटो ही स्वीकार है।" }, 400);
      }
      if (!/^[A-Za-z0-9+/]+={0,2}$/.test(photoBase64) || photoBase64.length > 2800000) {
        return reply({ error: "फोटो खाली, गलत या 2 MB से बड़ी है।" }, 400);
      }
      const { data: profile, error: profileError } = await adminClient.from("staff_profiles")
        .select("user_id,photo_path").eq("user_id", staffUserId).maybeSingle();
      if (profileError || !profile) return reply({ error: "Staff account नहीं मिला।" }, 404);
      const bytes = Uint8Array.from(atob(photoBase64), c => c.charCodeAt(0));
      if (bytes.byteLength > 2 * 1024 * 1024) return reply({ error: "फोटो 2 MB से छोटी रखें।" }, 400);
      const extension = photoMime === "image/jpeg" ? "jpg" : photoMime === "image/png" ? "png" : "webp";
      const newPath = staffUserId + "/profile-" + crypto.randomUUID() + "." + extension;
      const { error: uploadError } = await adminClient.storage.from("staff-avatars").upload(newPath, bytes, {
        contentType: photoMime, cacheControl: "3600", upsert: false,
      });
      if (uploadError) return reply({ error: "नई फोटो Upload नहीं हुई: " + uploadError.message }, 400);
      const { error: saveError } = await adminClient.from("staff_profiles")
        .update({ photo_path: newPath }).eq("user_id", staffUserId);
      if (saveError) {
        await adminClient.storage.from("staff-avatars").remove([newPath]);
        return reply({ error: "Staff Profile में फोटो सेव नहीं हुई: " + saveError.message }, 500);
      }
      if (profile.photo_path && profile.photo_path.startsWith(staffUserId + "/")) {
        await adminClient.storage.from("staff-avatars").remove([profile.photo_path]);
      }
      return reply({ success: true, action: "update_photo" });
    }

    if (action === "toggle") {
      const staffUserId = String(body?.staff_user_id || "");
      const active = body?.active === true;
      if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(staffUserId)) {
        return reply({ error: "Valid Staff ID required" }, 400);
      }
      const { data: profile, error: profileError } = await adminClient.from("staff_profiles")
        .select("user_id").eq("user_id", staffUserId).maybeSingle();
      if (profileError || !profile) return reply({ error: "Staff account नहीं मिला।" }, 404);
      const { error: updateError } = await adminClient.from("staff_profiles")
        .update({ active }).eq("user_id", staffUserId);
      if (updateError) return reply({ error: "Staff की स्थिति अपडेट नहीं हुई।" }, 400);
      return reply({ success: true, action: "toggle", active });
    }

    if (action === "reset") {
      if (typeof password !== "string" || password.length < 8 || password.length > 72) {
        return reply({ error: "Password 8 से 72 अक्षरों का होना चाहिए।" }, 400);
      }
      const staffUserId = String(body?.staff_user_id || "");
      if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(staffUserId)) {
        return reply({ error: "Valid Staff ID required" }, 400);
      }
      const { data: profile, error: profileError } = await adminClient.from("staff_profiles")
        .select("user_id").eq("user_id", staffUserId).maybeSingle();
      if (profileError || !profile) return reply({ error: "Staff account नहीं मिला।" }, 404);
      const { data: oldUser, error: oldUserError } = await adminClient.auth.admin.getUserById(staffUserId);
      if (oldUserError || !oldUser.user) return reply({ error: "Staff Auth Account नहीं मिला।" }, 404);
      const { error: updateError } = await adminClient.auth.admin.updateUserById(staffUserId, {
        password,
        user_metadata: { ...(oldUser.user.user_metadata || {}), must_change_password: true },
        app_metadata: { ...(oldUser.user.app_metadata || {}), must_change_password: true },
      });
      if (updateError) return reply({ error: "Password अपडेट नहीं हुआ।" }, 400);
      return reply({ success: true, action: "reset", must_change_password: true });
    }

    if (action !== "create") return reply({ error: "Invalid action" }, 400);
    if (typeof password !== "string" || password.length < 8 || password.length > 72) {
      return reply({ error: "Password 8 से 72 अक्षरों का होना चाहिए।" }, 400);
    }
    const fullName = String(body?.full_name || "").trim().replace(/\s+/g, " ");
    const mobile = String(body?.mobile || "").replace(/\D/g, "");
    const photoBase64 = String(body?.photo_base64 || "");
    const photoMime = String(body?.photo_mime || "");
    if (fullName.length < 2 || fullName.length > 100) return reply({ error: "Staff का पूरा नाम सही भरें।" }, 400);
    if (!/^[6-9]\d{9}$/.test(mobile)) return reply({ error: "सही 10 अंकों का भारतीय मोबाइल नंबर भरें।" }, 400);
    const hasPhoto = Boolean(photoBase64 || photoMime);
    if (hasPhoto && !["image/jpeg", "image/png", "image/webp"].includes(photoMime)) return reply({ error: "JPG, PNG या WEBP फोटो ही स्वीकार है।" }, 400);
    if (hasPhoto && (!/^[A-Za-z0-9+/]+={0,2}$/.test(photoBase64) || photoBase64.length > 2800000)) {
      return reply({ error: "फोटो गलत या 2 MB से बड़ी है।" }, 400);
    }

    const { data: duplicate, error: duplicateError } = await adminClient.from("staff_profiles")
      .select("user_id").eq("mobile", mobile).limit(1).maybeSingle();
    if (duplicateError) return reply({ error: "मोबाइल नंबर की जाँच नहीं हो सकी।" }, 500);
    if (duplicate) return reply({ error: "इस मोबाइल नंबर पर Staff Account पहले से मौजूद है।" }, 409);

    const extension = photoMime === "image/jpeg" ? "jpg" : photoMime === "image/png" ? "png" : "webp";
    const bytes = hasPhoto ? Uint8Array.from(atob(photoBase64), c => c.charCodeAt(0)) : new Uint8Array();
    if (bytes.byteLength > 2 * 1024 * 1024) return reply({ error: "फोटो 2 MB से छोटी रखें।" }, 400);

    let staffCode = "";
    let loginEmail = "";
    let user: { id: string } | null = null;
    for (let attempt = 0; attempt < 5; attempt++) {
      staffCode = makeStaffCode();
      loginEmail = staffCode.toLowerCase() + "@skdigital.test";
      const { data, error } = await adminClient.auth.admin.createUser({
        email: loginEmail,
        password,
        email_confirm: true,
        user_metadata: { account_type: "staff", full_name: fullName, mobile, staff_code: staffCode, must_change_password: true },
      });
      if (!error && data.user) { user = data.user; break; }
      if (!String(error?.message || "").toLowerCase().includes("already")) {
        return reply({ error: error?.message || "Staff Login Account नहीं बन सका।" }, 400);
      }
    }
    if (!user) return reply({ error: "Unique Staff ID नहीं बन पाई। दोबारा प्रयास करें।" }, 500);
    createdUserId = user.id;
    if (hasPhoto) {
      uploadedPath = user.id + "/profile." + extension;
      const { error: uploadError } = await adminClient.storage.from("staff-avatars").upload(uploadedPath, bytes, {
        contentType: photoMime, cacheControl: "3600", upsert: false,
      });
      if (uploadError) throw new Error("Staff Photo सेव नहीं हुई: " + uploadError.message);
    }

    const { error: metadataError } = await adminClient.auth.admin.updateUserById(user.id, {
      user_metadata: {
        account_type: "staff", full_name: fullName, mobile, staff_code: staffCode,
        ...(uploadedPath ? { staff_photo_path: uploadedPath } : {}), must_change_password: true,
      },
    });
    if (metadataError) throw new Error("Staff Photo Profile में सेव नहीं हुई: " + metadataError.message);

    const { error: profileError } = await adminClient.from("staff_profiles").insert({
      user_id: user.id, staff_name: fullName, staff_code: staffCode, active: true,
      login_email: loginEmail, mobile, photo_path: uploadedPath,
      permissions: { applications: true, customers: true, services: true, daily_summary: true },
    });
    if (profileError) throw new Error("Staff Profile नहीं बनी: " + profileError.message);

    return reply({ success: true, staff_id: staffCode, mobile, full_name: fullName });
  } catch (error) {
    if (adminClient && uploadedPath) await adminClient.storage.from("staff-avatars").remove([uploadedPath]);
    if (adminClient && createdUserId) await adminClient.auth.admin.deleteUser(createdUserId);
    return reply({ error: error instanceof Error ? error.message : "Server error" }, 500);
  }
});
