import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL")!;
const SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const supabase = createClient(SUPABASE_URL, SERVICE_ROLE_KEY);

const BUCKET = "application-documents";
const MAX_FILE_SIZE = 5 * 1024 * 1024;
const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function jsonResponse(data: unknown, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

async function allowDocumentUpload(key: string) {
  const { data, error } = await supabase.rpc("consume_api_rate_limit", {
    p_scope: "customer_document_upload",
    p_key: key,
    p_limit: 15,
    p_window_seconds: 3600,
  });
  if (error) throw error;
  return data === true;
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return jsonResponse({ error: "केवल POST अनुरोध मान्य है" }, 405);

  try {
    if (!SUPABASE_URL || !SERVICE_ROLE_KEY) return jsonResponse({ error: "Server configuration missing" }, 500);

    const authHeader = req.headers.get("Authorization") || "";
    const accessToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7) : "";
    if (!accessToken) return jsonResponse({ error: "Customer Login जरूरी है। दोबारा Login करें।" }, 401);

    const { data: authData, error: authError } = await supabase.auth.getUser(accessToken);
    const user = authData?.user;
    if (authError || !user) return jsonResponse({ error: "Login session अमान्य या समाप्त है। दोबारा Login करें।" }, 401);

    const form = await req.formData();
    const applicationId = String(form.get("application_id") || "").trim();
    const file = form.get("file");
    const documentType = String(form.get("document_type") || "Customer Document").trim();
    const notes = String(form.get("notes") || "").trim();

    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(applicationId)) {
      return jsonResponse({ error: "Application ID सही नहीं है।" }, 400);
    }
    if (!(file instanceof File)) return jsonResponse({ error: "कृपया दस्तावेज़ चुनें।" }, 400);
    if (!["application/pdf", "image/jpeg", "image/png"].includes(file.type)) {
      return jsonResponse({ error: "केवल PDF, JPG और PNG फ़ाइल मान्य हैं।" }, 400);
    }
    if (file.size <= 0 || file.size > MAX_FILE_SIZE) {
      return jsonResponse({ error: "File खाली है या 5 MB से बड़ी है।" }, 400);
    }
    if (!documentType || documentType.length > 80) return jsonResponse({ error: "Document Type सही नहीं है।" }, 400);
    if (notes.length > 500) return jsonResponse({ error: "Notes अधिकतम 500 अक्षर के हो सकते हैं।" }, 400);

    const { data: application, error: appError } = await supabase
      .from("applications")
      .select("id, application_number, status, customer_user_id")
      .eq("id", applicationId)
      .eq("customer_user_id", user.id)
      .maybeSingle();

    if (appError) return jsonResponse({ error: "Application जाँच नहीं हो पाई: " + appError.message }, 500);
    if (!application) return jsonResponse({ error: "यह आवेदन आपके Customer Account से नहीं मिला। कृपया उसी खाते से Login करें जिससे आवेदन जमा किया था।" }, 404);
    if (String(application.status).toLowerCase() === "rejected") return jsonResponse({ error: "यह Application Reject हो चुकी है।" }, 403);

    if (!(await allowDocumentUpload(user.id + ":" + application.id))) {
      return jsonResponse({ error: "इस आवेदन से एक घंटे में अधिकतम 15 दस्तावेज़ जमा किए जा सकते हैं।" }, 429);
    }

    const safeFileName = file.name.replace(/[^a-zA-Z0-9._-]/g, "_").slice(-100) || "document";
    const filePath = `${application.id}/customer/${crypto.randomUUID()}-${safeFileName}`;

    const { error: uploadError } = await supabase.storage.from(BUCKET).upload(filePath, file, {
      contentType: file.type,
      upsert: false,
    });
    if (uploadError) return jsonResponse({ error: "दस्तावेज़ Storage में अपलोड नहीं हुआ: " + uploadError.message }, 500);

    const { data: document, error: insertError } = await supabase
      .from("application_documents")
      .insert({
        application_id: application.id,
        assignment_id: null,
        uploaded_by: user.id,
        uploader_role: "customer",
        file_name: file.name,
        file_path: filePath,
        mime_type: file.type,
        file_size: file.size,
        document_type: documentType,
        notes: notes || null,
        status: "Submitted",
        visible_to_customer: false,
      })
      .select("id")
      .single();

    if (insertError) {
      await supabase.storage.from(BUCKET).remove([filePath]);
      return jsonResponse({ error: "Document रिकॉर्ड सेव नहीं हुआ: " + insertError.message }, 500);
    }

    return jsonResponse({
      success: true,
      message: "दस्तावेज़ सफलतापूर्वक जमा हो गया।",
      document_id: document.id,
      application_number: application.application_number,
    });
  } catch (error) {
    console.error("Customer document upload error:", error);
    return jsonResponse({ error: error instanceof Error ? error.message : "Server Error. कृपया दोबारा प्रयास करें।" }, 500);
  }
});
