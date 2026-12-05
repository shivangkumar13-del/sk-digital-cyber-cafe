import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const URL = Deno.env.get("SUPABASE_URL")!;
const SERVICE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const ANON = Deno.env.get("SUPABASE_ANON_KEY")!;
const admin = createClient(URL, SERVICE);
const BUCKET = "application-documents";
const PUBLIC_SITE = "https://skdigi.pages.dev";
const MAX = 5 * 1024 * 1024;
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, x-client-info, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });

async function digest(token: string) {
  const bytes = new TextEncoder().encode(token);
  const hash = await crypto.subtle.digest("SHA-256", bytes);
  return [...new Uint8Array(hash)].map(x => x.toString(16).padStart(2, "0")).join("");
}
function tokenValid(t: string) { return /^[0-9a-f]{64}$/.test(t); }
function mimeFrom(bytes: Uint8Array): string | null {
  if (bytes.length >= 5 && bytes[0] === 0x25 && bytes[1] === 0x50 && bytes[2] === 0x44 && bytes[3] === 0x46 && bytes[4] === 0x2d) return "application/pdf";
  if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return "image/jpeg";
  if (bytes.length >= 8 && bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47 && bytes[4] === 0x0d && bytes[5] === 0x0a && bytes[6] === 0x1a && bytes[7] === 0x0a) return "image/png";
  return null;
}
async function authUser(req: Request) {
  const h = req.headers.get("Authorization") || "";
  if (!h.startsWith("Bearer ")) return null;
  const client = createClient(URL, ANON, { global: { headers: { Authorization: h } } });
  const { data, error } = await client.auth.getUser();
  return error ? null : data.user;
}
async function staffOrAdmin(req: Request) {
  const user = await authUser(req);
  if (!user) return { user: null, role: null as string | null };
  const [{ data: staff }, { data: adminRow }] = await Promise.all([
    admin.from("staff_profiles").select("user_id").eq("user_id", user.id).eq("active", true).maybeSingle(),
    admin.from("admin_users").select("user_id").eq("user_id", user.id).eq("active", true).maybeSingle(),
  ]);
  return { user, role: adminRow ? "admin" : staff ? "staff" : null };
}
async function getLink(token: string) {
  if (!tokenValid(token)) return null;
  const hash = await digest(token);
  const { data } = await admin.from("staff_document_intake_links")
    .select("id,application_id,assignment_id,staff_user_id,requested_documents,status,expires_at,admin_note")
    .eq("token_hash", hash).maybeSingle();
  return data;
}
async function limited(scope: string, key: string, limit: number, seconds: number) {
  const { data, error } = await admin.rpc("consume_api_rate_limit", {
    p_scope: scope, p_key: key, p_limit: limit, p_window_seconds: seconds,
  });
  if (error) throw error;
  return data === true;
}
async function uploadedTypes(applicationId: string) {
  const { data, error } = await admin.from("application_documents")
    .select("document_type,created_at")
    .eq("application_id", applicationId)
    .in("uploader_role", ["customer", "guest"])
    .in("status", ["Submitted", "Approved"])
    .order("created_at", { ascending: false });
  if (error) throw error;
  return new Set((data || []).map((d: any) => String(d.document_type)));
}
async function info(token: string) {
  const link = await getLink(token);
  if (!link) return reply({ error: "यह लिंक सही नहीं है। Staff से नया लिंक माँगें।" }, 404);
  if (new Date(link.expires_at).getTime() < Date.now() && link.status !== "Approved") {
    await admin.from("staff_document_intake_links").update({ status: "Expired", updated_at: new Date().toISOString() }).eq("id", link.id);
    return reply({ error: "यह दस्तावेज़ लिंक समाप्त हो गया है। कृपया Staff से नया लिंक माँगें।" }, 410);
  }
  const { data: app, error } = await admin.from("applications")
    .select("applicant_name,service,application_number,status")
    .eq("id", link.application_id).single();
  if (error || !app) return reply({ error: "आवेदन उपलब्ध नहीं है।" }, 404);
  const uploaded = await uploadedTypes(link.application_id);
  const docs = (link.requested_documents as string[]).map(name => ({ name, uploaded: uploaded.has(name) }));
  return reply({ success: true, customer: app.applicant_name, service: app.service, application_number: app.application_number, status: link.status, documents: docs, final_ready: link.status === "Approved", admin_note: link.admin_note || "" });
}

async function createIntake(req: Request, body: any) {
  const { user, role } = await staffOrAdmin(req);
  if (!user || !role) return reply({ error: "Active Staff Login जरूरी है।" }, 401);
  const name = String(body.name || "").trim();
  const mobile = String(body.mobile || "").replace(/\D/g, "");
  const service = String(body.service || "").trim();
  const address = String(body.address || "").trim();
  const note = String(body.note || "").trim();
  if (name.length < 2 || name.length > 100 || !/^[6-9][0-9]{9}$/.test(mobile) || service.length < 2 || service.length > 120 || address.length > 500 || note.length > 1000)
    return reply({ error: "ग्राहक का नाम, सही 10 अंकों का मोबाइल और आवेदन का नाम भरें।" }, 400);
  if (role !== "staff") return reply({ error: "केवल Active Staff यह लिंक बना सकते हैं।" }, 403);

  // Staff enters the exact documents requested; no automatic defaults/catalogue.
  const docsInput = Array.isArray(body.documents) ? body.documents : [];
  let docs = [...new Set(docsInput.map((x: unknown) => String(x).trim()).filter((x: string) => x.length > 0))];
  if (docs.length > 30 || docs.some((x: string) => x.length > 120))
    return reply({ error: "अधिकतम 30 दस्तावेज़ नाम लिखें (हर नाम 120 अक्षर तक)।" }, 400);


  const token = [...crypto.getRandomValues(new Uint8Array(32))].map(x => x.toString(16).padStart(2, "0")).join("");
  const tokenHash = await digest(token);
  const { data: app, error: appError } = await admin.from("applications").insert({
    applicant_name: name, mobile, service, address: address || null,
    message: note || "Customer documents requested through secure link",
    status: "Pending Documents", staff_user_id: user.id, customer_user_id: null,
  }).select("id,application_number").single();
  if (appError || !app) return reply({ error: "आवेदन नहीं बन पाया: " + (appError?.message || "Unknown error") }, 500);

  // Route staff-created intake from the active Admin to avoid a prohibited self-send inbox item.
  const { data: activeAdmin } = await admin.from("admin_users")
    .select("user_id").eq("active", true).order("created_at", { ascending: true }).limit(1).maybeSingle();
  const assignmentBy = activeAdmin?.user_id || user.id;
  const { data: assignment, error: assignmentError } = await admin.from("work_assignments").insert({
    application_id: app.id, staff_user_id: user.id, assigned_by: assignmentBy,
    instructions: "ग्राहक से दस्तावेज़ प्राप्त करें, जाँचें और Admin को अंतिम समीक्षा के लिए भेजें।",
    status: "Assigned", scheme_title: service,
  }).select("id").single();
  if (assignmentError || !assignment) {
    await admin.from("applications").delete().eq("id", app.id);
    return reply({ error: "Staff कार्य रिकॉर्ड नहीं बन पाया: " + (assignmentError?.message || "Unknown error") }, 500);
  }

  const { error: linkError } = await admin.from("staff_document_intake_links").insert({
    application_id: app.id, assignment_id: assignment.id, staff_user_id: user.id,
    token_hash: tokenHash, requested_documents: docs,
    expires_at: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString(),
  });
  if (linkError) {
    await admin.from("work_assignments").delete().eq("id", assignment.id);
    await admin.from("applications").delete().eq("id", app.id);
    return reply({ error: "सुरक्षित लिंक नहीं बन पाया: " + linkError.message }, 500);
  }
  const link = PUBLIC_SITE + "/customer-document-upload.html?token=" + token;
  return reply({ success: true, application_number: app.application_number, application_id: app.id, assignment_id: assignment.id, link, documents: docs, expires_in_days: 7 });
}
 
async function addDocuments(req: Request, body: any) {
  const { user, role } = await staffOrAdmin(req);
  if (!user || !role) return reply({ error: "Staff Login जरूरी है।" }, 401);
  const linkId = String(body.link_id || "");
  const { data: link, error } = await admin.from("staff_document_intake_links")
    .select("id,application_id,assignment_id,staff_user_id,requested_documents,status")
    .eq("id", linkId).maybeSingle();
  if (error || !link) return reply({ error: "दस्तावेज़ अनुरोध नहीं मिला।" }, 404);
  if (role === "staff" && link.staff_user_id !== user.id) return reply({ error: "यह आवेदन आपके खाते का नहीं है।" }, 403);
  if (["Approved", "Closed"].includes(link.status)) return reply({ error: "स्वीकृत या बंद आवेदन में नए दस्तावेज़ नहीं माँगे जा सकते।" }, 409);
  const incoming = Array.isArray(body.documents) ? body.documents : [];
  const additions = [...new Set(incoming.map((x: unknown) => String(x).trim()).filter((x: string) => x.length > 0))];
  if (!additions.length || additions.length > 30 || additions.some((x: string) => x.length > 120))
    return reply({ error: "नए दस्तावेज़ों के नाम लिखें (अधिकतम 30, हर नाम 120 अक्षर तक)।" }, 400);
  const existing = Array.isArray(link.requested_documents) ? link.requested_documents as string[] : [];
  const merged = [...new Set([...existing, ...additions])];
  if (merged.length > 50) return reply({ error: "इस आवेदन में अधिकतम 50 दस्तावेज़ माँगे जा सकते हैं।" }, 400);
  const now = new Date().toISOString();
  const [{ error: lErr }, { error: aErr }, { error: wErr }] = await Promise.all([
    admin.from("staff_document_intake_links").update({ requested_documents: merged, status: "Awaiting Documents", updated_at: now }).eq("id", link.id),
    admin.from("applications").update({ status: "Pending Documents" }).eq("id", link.application_id),
    admin.from("work_assignments").update({ status: "Assigned", updated_at: now }).eq("id", link.assignment_id),
  ]);
  if (lErr || aErr || wErr) return reply({ error: "नया दस्तावेज़ अनुरोध सेव नहीं हुआ: " + [lErr,aErr,wErr].filter(Boolean).map((e:any)=>e.message).join("; ") }, 500);
  return reply({ success: true, added: additions, documents: merged, message: "नए दस्तावेज़ ग्राहक के उसी लिंक पर जोड़ दिए गए हैं।" });
}

async function upload(req: Request, form: FormData) {
  const token = String(form.get("token") || "");
  const link = await getLink(token);
  if (!link) return reply({ error: "लिंक अमान्य है।" }, 404);
  if (link.status === "Closed" || link.status === "Approved" || link.status === "Submitted for Review" || new Date(link.expires_at).getTime() < Date.now())
    return reply({ error: "इस लिंक पर अब दस्तावेज़ स्वीकार नहीं किए जा रहे हैं।" }, 403);
  const file = form.get("file");
  const type = String(form.get("document_type") || "").trim();
  if (!(file instanceof File) || !type || !(link.requested_documents as string[]).includes(type))
    return reply({ error: "दस्तावेज़ का नाम या फाइल सही नहीं है।" }, 400);
  if (file.size <= 0 || file.size > MAX) return reply({ error: "फाइल खाली है या 5 MB से बड़ी है।" }, 400);
  const bytes = new Uint8Array(await file.arrayBuffer());
  const mime = mimeFrom(bytes);
  if (!mime || mime !== file.type) return reply({ error: "केवल असली PDF, JPG या PNG फाइल अपलोड करें।" }, 400);
  if (!(await limited("staff_document_intake_upload", link.id, 30, 3600)))
    return reply({ error: "इस लिंक पर एक घंटे में अधिकतम 30 अपलोड हो सकते हैं।" }, 429);

  const safeName = file.name.replace(/[^a-zA-Z0-9._-]/g, "_").slice(-90) || "document";
  const path = `${link.application_id}/customer-intake/${crypto.randomUUID()}-${safeName}`;
  const { error: storageError } = await admin.storage.from(BUCKET).upload(path, bytes, { contentType: mime, upsert: false });
  if (storageError) return reply({ error: "फाइल सुरक्षित नहीं हुई: " + storageError.message }, 500);
  const { error: rowError } = await admin.from("application_documents").insert({
    application_id: link.application_id, assignment_id: link.assignment_id,
    uploaded_by: null, uploader_role: "guest", file_name: file.name, file_path: path,
    mime_type: mime, file_size: file.size, document_type: type, notes: "Secure staff-generated customer upload link",
    status: "Submitted", visible_to_customer: false,
  });
  if (rowError) {
    await admin.storage.from(BUCKET).remove([path]);
    return reply({ error: "दस्तावेज़ रिकॉर्ड सेव नहीं हुआ: " + rowError.message }, 500);
  }
  const uploaded = await uploadedTypes(link.application_id);
  const allDone = (link.requested_documents as string[]).every(x => uploaded.has(x));
  await admin.from("staff_document_intake_links").update({
    status: allDone ? "Documents Received" : "Awaiting Documents",
    updated_at: new Date().toISOString(),
  }).eq("id", link.id);
  return reply({ success: true, message: "दस्तावेज़ सफलतापूर्वक जमा हो गया।", document_type: type, all_documents_received: allDone });
}

async function staffSubmit(req: Request, body: any) {
  const { user, role } = await staffOrAdmin(req);
  if (!user || !role) return reply({ error: "Staff Login जरूरी है।" }, 401);
  const linkId = String(body.link_id || "");
  const { data: link, error } = await admin.from("staff_document_intake_links").select("*").eq("id", linkId).maybeSingle();
  if (error || !link) return reply({ error: "दस्तावेज़ अनुरोध नहीं मिला।" }, 404);
  if (role === "staff" && link.staff_user_id !== user.id) return reply({ error: "यह आवेदन आपके खाते का नहीं है।" }, 403);
  if (link.status === "Approved" || link.status === "Closed") return reply({ error: "यह आवेदन बंद हो चुका है।" }, 409);
  const uploaded = await uploadedTypes(link.application_id);
  const missing = (link.requested_documents as string[]).filter(x => !uploaded.has(x));
  if (missing.length) return reply({ error: "अभी ये दस्तावेज़ बाकी हैं: " + missing.join(", ") }, 400);
  const note = String(body.staff_note || "").trim().slice(0, 1000);
  const now = new Date().toISOString();
  const [{ error: aErr }, { error: appErr }, { error: lErr }] = await Promise.all([
    admin.from("work_assignments").update({ status: "Submitted for Review", staff_notes: note, updated_at: now }).eq("id", link.assignment_id),
    admin.from("applications").update({ status: "Submitted for Admin Review" }).eq("id", link.application_id),
    admin.from("staff_document_intake_links").update({ status: "Submitted for Review", submitted_at: now, updated_at: now }).eq("id", link.id),
  ]);
  if (aErr || appErr || lErr) return reply({ error: "Admin को भेजने में त्रुटि: " + [aErr, appErr, lErr].filter(Boolean).map((x: any) => x.message).join("; ") }, 500);
  return reply({ success: true, message: "आवेदन Admin की जाँच के लिए भेज दिया गया।" });
}

async function finalFiles(token: string) {
  const link = await getLink(token);
  if (!link) return reply({ error: "लिंक अमान्य है।" }, 404);
  if (link.status !== "Approved") return reply({ success: true, approved: false, files: [] });
  const { data: docs, error } = await admin.from("application_documents")
    .select("file_name,file_path,mime_type,created_at")
    .eq("application_id", link.application_id).eq("document_type", "Final File")
    .eq("status", "Approved").eq("visible_to_customer", true).order("created_at", { ascending: false });
  if (error) return reply({ error: "अंतिम फाइलें नहीं खुलीं।" }, 500);
  const files = [];
  for (const d of docs || []) {
    const { data } = await admin.storage.from(BUCKET).createSignedUrl(d.file_path, 300);
    if (data?.signedUrl) files.push({ name: d.file_name, url: data.signedUrl, mime_type: d.mime_type });
  }
  return reply({ success: true, approved: true, files });
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "केवल POST मान्य है।" }, 405);
  try {
    const ct = req.headers.get("content-type") || "";
    if (ct.includes("multipart/form-data")) {
      const form = await req.formData();
      return await upload(req, form);
    }
    const body = await req.json();
    const action = String(body.action || "");
    if (action === "create") return await createIntake(req, body);
    if (action === "add_documents") return await addDocuments(req, body);
    if (action === "info") return await info(String(body.token || ""));
    if (action === "submit") return await staffSubmit(req, body);
    if (action === "final_files") return await finalFiles(String(body.token || ""));
    if (action === "return") {
      const { user, role } = await staffOrAdmin(req);
      if (!user || role !== "admin") return reply({ error: "Admin access जरूरी है।" }, 403);
      const linkId = String(body.link_id || "");
      const note = String(body.admin_note || "").trim().slice(0, 1000);
      const { data: link } = await admin.from("staff_document_intake_links").select("id,application_id,assignment_id").eq("id", linkId).maybeSingle();
      if (!link) return reply({ error: "आवेदन नहीं मिला।" }, 404);
      const now = new Date().toISOString();
      const [{ error: x }, { error: y }, { error: z }] = await Promise.all([
        admin.from("staff_document_intake_links").update({ status: "Returned for Correction", admin_note: note, reviewed_by: user.id, reviewed_at: now, updated_at: now }).eq("id", link.id),
        admin.from("work_assignments").update({ status: "Returned for Correction", admin_notes: note, updated_at: now }).eq("id", link.assignment_id),
        admin.from("applications").update({ status: "Returned for Correction" }).eq("id", link.application_id),
      ]);
      if (x || y || z) return reply({ error: [x,y,z].filter(Boolean).map((e:any)=>e.message).join("; ") }, 500);
      return reply({ success: true });
    }
    return reply({ error: "Unknown action" }, 400);
  } catch (e) {
    console.error("staff-document-intake:", e);
    return reply({ error: e instanceof Error ? e.message : "Server error" }, 500);
  }
});
