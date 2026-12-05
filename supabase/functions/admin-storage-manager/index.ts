import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } });

const ALLOWED_BUCKETS = [
  "application-documents",
  "application-document-requests",
  "customer-document-locker",
  "customer-coin-payment-slips",
  "special-staff-documents",
  "staff-avatars",
];

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return reply({ error: "Method not allowed" }, 405);
  try {
    const auth = req.headers.get("Authorization") || "";
    if (!auth.startsWith("Bearer ")) return reply({ error: "Admin Login जरूरी है।" }, 401);
    const url = Deno.env.get("SUPABASE_URL");
    const anon = Deno.env.get("SUPABASE_ANON_KEY");
    const service = Deno.env.get("STAFF_SERVICE_KEY");
    if (!url || !anon || !service) return reply({ error: "Server configuration missing" }, 500);
    const token = auth.slice(7);
    const userClient = createClient(url, anon, { global: { headers: { Authorization: "Bearer " + token } }, auth: { persistSession: false, autoRefreshToken: false } });
    const { data: authData, error: authError } = await userClient.auth.getUser();
    if (authError || !authData.user) return reply({ error: "Admin session सही नहीं है।" }, 401);
    const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: profile, error: profileError } = await admin.from("admin_users").select("user_id")
      .eq("user_id", authData.user.id).eq("active", true).maybeSingle();
    if (profileError) return reply({ error: "Admin permission जाँची नहीं जा सकी।" }, 500);
    if (!profile) return reply({ error: "केवल Active Admin Storage प्रबंधित कर सकता है।" }, 403);

    const body = await req.json();
    const action = String(body?.action || "");
    if (action === "list") {
      const bucket = String(body?.bucket || "");
      const path = String(body?.path || "").replace(/^\/+|\/+$/g, "");
      if (!ALLOWED_BUCKETS.includes(bucket)) return reply({ error: "अमान्य Storage Bucket।" }, 400);
      if (path.split("/").some((part: string) => part === "." || part === "..")) return reply({ error: "अमान्य Path।" }, 400);
      const { data, error } = await admin.storage.from(bucket).list(path, { limit: 100, offset: 0, sortBy: { column: "name", order: "asc" } });
      if (error) return reply({ error: "Storage सूची नहीं खुली: " + error.message }, 400);
      const entries = (data || []).map((item: any) => ({
        name: item.name, id: item.id || null, is_folder: !item.id && !item.metadata,
        size: Number(item.metadata?.size || 0), mime_type: item.metadata?.mimetype || "",
        updated_at: item.updated_at || item.created_at || null, path: path ? path + "/" + item.name : item.name,
      }));
      return reply({ success: true, bucket, path, entries, has_more: entries.length === 100 });
    }
    if (action === "delete") {
      const bucket = String(body?.bucket || "");
      const path = String(body?.path || "").replace(/^\/+/, "");
      if (!ALLOWED_BUCKETS.includes(bucket) || !path || path.split("/").some((part: string) => !part || part === "." || part === "..")) return reply({ error: "अमान्य Bucket या File Path।" }, 400);
      if (String(body?.confirm || "") !== bucket + "/" + path) return reply({ error: "Delete Confirmation मेल नहीं खाती।" }, 400);
      const references = [
        ["application_documents", "file_path"],
        ["customer_document_locker", "file_path"],
        ["special_staff_application_documents", "file_path"],
        ["application_document_request_uploads", "file_path"],
      ] as const;
      for (const [table, column] of references) {
        const { data, error } = await admin.from(table).select("id").eq(column, path).limit(1);
        if (!error && data && data.length) return reply({ error: "यह फाइल आवेदन/ग्राहक रिकॉर्ड से जुड़ी है। पहले संबंधित रिकॉर्ड की सुरक्षित प्रक्रिया से हटाएँ।" }, 409);
      }
      const { error } = await admin.storage.from(bucket).remove([path]);
      if (error) return reply({ error: "फाइल हटाई नहीं जा सकी: " + error.message }, 400);
      return reply({ success: true, deleted: { bucket, path } });
    }
    return reply({ error: "Invalid action" }, 400);
  } catch (error) {
    return reply({ error: error instanceof Error ? error.message : "Server error" }, 500);
  }
});
