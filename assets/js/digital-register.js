(function () {
  "use strict";
  const state = window.__skDigitalRegisterState = {
    applications: [], specialApplications: [], requests: [],
    customers: new Map(), assignments: new Map(), staff: new Map(),
    specialStaff: new Map(), documents: [], filteredRows: []
  };
  const $ = id => document.getElementById(id);
  const esc = value => String(value == null ? "" : value).replace(/[&<>"']/g, ch => ({
    "&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"
  }[ch]));
  const dateLabel = value => {
    if (!value) return "—";
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? "—" : date.toLocaleDateString("hi-IN");
  };
  const customerFor = userId => state.customers.get(userId) || {};
  const staffFor = userId => state.staff.get(userId) || state.specialStaff.get(userId) || null;

  function buildRows() {
    const rows = [];
    state.applications.forEach(a => {
      const c = customerFor(a.customer_user_id);
      const assignment = state.assignments.get(a.id);
      const staff = assignment ? state.staff.get(assignment.staff_user_id) : null;
      rows.push({
        kind: "application", id: a.id, date: a.created_at,
        number: a.application_number || ("APP-" + String(a.id).slice(0, 8).toUpperCase()),
        name: a.applicant_name || c.full_name || "—", mobile: a.mobile || c.mobile || "—",
        customerUserId: a.customer_user_id, customerId: c.customer_number || "लिंक नहीं",
        service: a.service || "—", status: a.status || "Pending",
        team: staff ? (staff.staff_name || staff.staff_code || "Team") : "—",
        details: a.message || ""
      });
    });
    state.specialApplications.forEach(a => {
      const c = customerFor(a.customer_user_id);
      const staff = state.specialStaff.get(a.special_staff_user_id);
      rows.push({
        kind: "special", id: a.id, date: a.created_at,
        number: "SHRAM-" + String(a.id).slice(0, 8).toUpperCase(),
        name: a.applicant_name || "—", mobile: a.applicant_mobile || "—",
        customerUserId: a.customer_user_id, customerId: c.customer_number || "लिंक नहीं",
        service: a.scheme_name || "श्रम विभाग सेवा", status: a.status || "Pending",
        team: staff ? (staff.full_name || staff.special_staff_code || "Special Staff") : "—",
        details: [a.applicant_address, a.staff_note, JSON.stringify(a.applicant_details || {})].join(" ")
      });
    });
    state.requests.forEach(r => {
      const c = customerFor(r.customer_user_id);
      const staff = state.staff.get(r.assigned_staff_id);
      rows.push({
        kind: "request", id: r.id, date: r.created_at,
        number: r.request_number || "—",
        name: r.full_name || "—", mobile: r.mobile || "—",
        customerUserId: r.customer_user_id, customerId: c.customer_number || "लिंक नहीं",
        service: r.service_name || (r.request_type === "complaint" ? "शिकायत" : "काम का अनुरोध"),
        status: r.status || "New",
        team: staff ? (staff.staff_name || staff.staff_code || "Team") : "—",
        details: r.details || "",
        requestType: r.request_type
      });
    });
    return rows.sort((a, b) => new Date(b.date || 0) - new Date(a.date || 0));
  }

  async function loadDigitalRegister() {
    const host = $("digitalRegisterRows");
    if (!host) return;
    host.innerHTML = '<tr><td colspan="9">डिजिटल रजिस्टर लोड हो रहा है...</td></tr>';
    if (typeof currentAdmin === "undefined" || !currentAdmin) {
      host.innerHTML = '<tr><td colspan="9">पहले Admin Login करें।</td></tr>';
      return;
    }
    const results = await Promise.all([
      db.from("applications").select("id,application_number,applicant_name,mobile,service,status,created_at,customer_user_id,message").order("created_at", {ascending:false}).limit(3000),
      db.from("customer_profiles").select("user_id,customer_number,full_name,mobile").limit(3000),
      db.from("work_assignments").select("id,application_id,staff_user_id,status,updated_at,approved_at,created_at").order("updated_at", {ascending:false}).limit(3000),
      db.from("staff_profiles").select("user_id,staff_name,staff_code").limit(1000),
      db.from("application_documents").select("id,application_id,file_name,document_type,uploader_role,status,created_at").order("created_at", {ascending:false}).limit(5000),
      db.from("special_staff_applications").select("id,special_staff_user_id,applicant_name,applicant_mobile,applicant_address,scheme_name,applicant_details,staff_note,status,created_at,customer_user_id").order("created_at", {ascending:false}).limit(2000),
      db.from("special_staff_profiles").select("user_id,full_name,special_staff_code").limit(500),
      db.from("public_service_requests").select("id,request_number,request_type,full_name,mobile,service_name,details,status,created_at,customer_user_id,assigned_staff_id").order("created_at", {ascending:false}).limit(2000)
    ]);
    const error = results.find(result => result.error)?.error;
    if (error) {
      host.innerHTML = '<tr><td colspan="9">रजिस्टर लोड नहीं हुआ: ' + esc(error.message) + '</td></tr>';
      return;
    }
    state.applications = results[0].data || [];
    state.customers = new Map((results[1].data || []).map(x => [x.user_id, x]));
    state.assignments = new Map();
    (results[2].data || []).forEach(x => {
      if (!state.assignments.has(x.application_id)) state.assignments.set(x.application_id, x);
    });
    state.staff = new Map((results[3].data || []).map(x => [x.user_id, x]));
    state.documents = results[4].data || [];
    state.specialApplications = results[5].data || [];
    state.specialStaff = new Map((results[6].data || []).map(x => [x.user_id, x]));
    state.requests = results[7].data || [];

    const rows = buildRows();
    $("regTotal").textContent = rows.length;
    $("regPending").textContent = rows.filter(x => !["Done", "Rejected", "Closed", "Converted"].includes(x.status)).length;
    $("regDone").textContent = rows.filter(x => x.status === "Done").length;
    $("regLinked").textContent = rows.filter(x => x.customerUserId && state.customers.has(x.customerUserId)).length;

    const select = $("digitalRegisterStatus");
    if (select) {
      const previous = select.value;
      const statuses = [...new Set(rows.map(x => x.status).filter(Boolean))].sort();
      select.innerHTML = '<option value="">सभी स्थिति</option>' + statuses.map(x => '<option value="' + esc(x) + '">' + esc(x) + '</option>').join("");
      if (statuses.includes(previous)) select.value = previous;
    }
    filterDigitalRegister();
  }

  function filterDigitalRegister() {
    const host = $("digitalRegisterRows");
    if (!host) return;
    const term = ($("digitalRegisterSearch")?.value || "").trim().toLowerCase();
    const status = $("digitalRegisterStatus")?.value || "";
    const rows = buildRows().filter(row => {
      const haystack = [row.number,row.name,row.mobile,row.customerId,row.service,row.status,row.team,row.details].join(" ").toLowerCase();
      return (!term || haystack.includes(term)) && (!status || row.status === status);
    });
    state.filteredRows = rows;
    host.innerHTML = rows.map(row => {
      const type = row.kind === "special" ? "श्रम आवेदन" : row.kind === "request" ? (row.requestType === "complaint" ? "शिकायत" : "अनुरोध") : "आवेदन";
      const receipt = row.status === "Done" && row.kind !== "request"
        ? '<button class="green" data-id="' + esc(row.id) + '" data-kind="' + esc(row.kind) + '" onclick="printDigitalReceipt(this.dataset.id,this.dataset.kind)">🖨️ Final Receipt</button>'
        : '<span class="small">' + (row.kind === "request" ? "Request Queue" : "काम पूरा होने पर") + '</span>';
      return '<tr><td>' + esc(dateLabel(row.date)) + '</td><td><b>' + esc(row.number) + '</b><br><small>' + esc(type) + '</small></td><td>' + esc(row.name) + '</td><td>' + esc(row.mobile) + '</td><td>' + esc(row.customerId) + '</td><td>' + esc(row.service) + '</td><td>' + esc(row.status) + '</td><td>' + esc(row.team) + '</td><td>' + receipt + '</td></tr>';
    }).join("") || '<tr><td colspan="9">इस खोज में कोई रिकॉर्ड नहीं मिला।</td></tr>';
  }

  function exportDigitalRegister() {
    const rows = state.filteredRows.length || buildRows().length ? state.filteredRows : buildRows();
    const quote = value => '"' + String(value == null ? "" : value).replace(/"/g, '""') + '"';
    const data = [["तारीख","रिकॉर्ड प्रकार","आवेदन / Request संख्या","ग्राहक नाम","मोबाइल","Customer ID","सेवा / काम","स्थिति","टीम सदस्य"]];
    rows.forEach(row => {
      const type = row.kind === "special" ? "श्रम आवेदन" : row.kind === "request" ? (row.requestType === "complaint" ? "शिकायत" : "अनुरोध") : "आवेदन";
      data.push([dateLabel(row.date),type,row.number,row.name,row.mobile,row.customerId,row.service,row.status,row.team]);
    });
    const csv = "\uFEFF" + data.map(row => row.map(quote).join(",")).join("\r\n");
    const url = URL.createObjectURL(new Blob([csv], {type:"text/csv;charset=utf-8;"}));
    const link = document.createElement("a");
    link.href = url;
    link.download = "SK-Digital-Customer-Work-Register.csv";
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  }

  function printDigitalReceipt(id, kind) {
    kind = kind || "application";
    const isSpecial = kind === "special";
    const row = (isSpecial ? state.specialApplications : state.applications).find(x => x.id === id);
    if (!row || row.status !== "Done") {
      alert("Final Receipt केवल काम पूरा (Done) होने के बाद निकलेगी।");
      return;
    }
    const customerId = row.customer_user_id;
    const customer = customerFor(customerId);
    const name = row.applicant_name || customer.full_name || "—";
    const mobile = row.mobile || row.applicant_mobile || customer.mobile || "—";
    const service = isSpecial ? (row.scheme_name || "श्रम विभाग सेवा") : (row.service || "—");
    const number = isSpecial ? ("SHRAM-" + String(row.id).slice(0,8).toUpperCase()) : (row.application_number || "—");
    const staff = isSpecial ? state.specialStaff.get(row.special_staff_user_id) : (state.assignments.get(row.id) ? state.staff.get(state.assignments.get(row.id).staff_user_id) : null);
    const team = staff ? (staff.full_name || staff.staff_name || staff.special_staff_code || staff.staff_code || "SK Digital Team") : "SK Digital Team";
    let files = [];
    if (isSpecial) {
      const docs = row.applicant_details && Array.isArray(row.applicant_details.documents) ? row.applicant_details.documents : [];
      files = docs.map(doc => doc.file_name || doc.name || doc.document_type || "Document");
    } else {
      files = state.documents.filter(doc => doc.application_id === row.id).map(doc => doc.file_name || doc.document_type || "Document");
    }
    const receiptNo = "SKD-RCP-" + String(number).replace(/[^a-zA-Z0-9-]/g, "");
    const win = window.open("", "_blank", "width=820,height=900");
    if (!win) {
      alert("रसीद प्रिंट करने के लिए Popup की अनुमति दें।");
      return;
    }
    const fileHtml = files.length ? files.map(file => "<li>" + esc(file) + "</li>").join("") : "<li>पोर्टल पर कोई दस्तावेज़ संलग्न नहीं</li>";
    const html = '<!doctype html><html lang="hi"><head><meta charset="utf-8"><title>SK Digital - Final Receipt</title><style>*{box-sizing:border-box}body{font-family:Arial,sans-serif;color:#183654;margin:0;padding:28px;background:#fff}.paper{max-width:760px;margin:auto;border:2px solid #28649b;border-radius:14px;padding:28px}.top{text-align:center;border-bottom:2px solid #d8e8f8;padding-bottom:16px}.top h1{margin:0;color:#174f87;font-size:25px}.top p{margin:6px 0;color:#53718e}.tag{display:inline-block;background:#e8f5ed;color:#17643c;border:1px solid #b9dfc7;border-radius:20px;padding:6px 14px;font-weight:bold;margin-top:8px}.meta{display:flex;justify-content:space-between;gap:10px;flex-wrap:wrap;margin:18px 0}.grid{display:grid;grid-template-columns:1fr 1fr;gap:12px}.cell{padding:12px;background:#f6f9fd;border:1px solid #e0eaf4;border-radius:8px}.cell small{display:block;color:#607890;margin-bottom:4px}.cell b{font-size:15px;overflow-wrap:anywhere}.files{margin-top:16px;padding:12px;background:#f8fbff;border:1px solid #e0eaf4;border-radius:8px}.note{margin-top:22px;padding-top:14px;border-top:1px dashed #9fb6ce;font-size:12px;line-height:1.6;color:#50677f}.sign{display:flex;justify-content:space-between;margin-top:35px;font-size:13px}.print{margin:18px auto;display:block;padding:10px 20px;background:#1763a6;color:white;border:0;border-radius:8px;font-weight:bold}@media print{body{padding:0}.paper{border:1px solid #28649b}.print{display:none}}</style></head><body><main class="paper"><header class="top"><h1>SK DIGITAL CYBER CAFE</h1><p>Customer Service & Application Assistance Center</p><h2>कार्य पूर्णता पावती</h2><span class="tag">काम पूरा · Completed</span></header><div class="meta"><b>रसीद संख्या: ' + esc(receiptNo) + '</b><b>रसीद दिनांक: ' + esc(new Date().toLocaleDateString("hi-IN")) + '</b></div><div class="grid"><div class="cell"><small>ग्राहक का नाम</small><b>' + esc(name) + '</b></div><div class="cell"><small>मोबाइल नंबर</small><b>' + esc(mobile) + '</b></div><div class="cell"><small>Customer ID</small><b>' + esc(customer.customer_number || "—") + '</b></div><div class="cell"><small>आवेदन संख्या</small><b>' + esc(number) + '</b></div><div class="cell"><small>सेवा / कार्य</small><b>' + esc(service) + '</b></div><div class="cell"><small>आवेदन दिनांक</small><b>' + esc(dateLabel(row.created_at)) + '</b></div><div class="cell"><small>कार्य की स्थिति</small><b>Completed / Done</b></div><div class="cell"><small>कार्य करने वाला टीम सदस्य</small><b>' + esc(team) + '</b></div></div><section class="files"><b>पोर्टल पर दर्ज दस्तावेज़</b><ul>' + fileHtml + '</ul></section><div class="note">यह पावती SK Digital Cyber Cafe द्वारा अपने पोर्टल में दर्ज कार्य पूर्णता का रिकॉर्ड है। यह किसी सरकारी विभाग द्वारा जारी रसीद, प्रमाणपत्र या स्वीकृति नहीं है। सरकारी आवेदन/प्रमाणपत्र की वैधता संबंधित सरकारी विभाग के रिकॉर्ड से ही सुनिश्चित होगी।</div><div class="sign"><span>ग्राहक प्रति</span><span>SK Digital Cyber Cafe<br>अधिकृत हस्ताक्षर</span></div></main><button class="print" onclick="window.print()">Print / Save PDF</button></body></html>';
    win.document.write(html);
    win.document.close();
  }

  window.loadDigitalRegister = loadDigitalRegister;
  window.filterDigitalRegister = filterDigitalRegister;
  window.exportDigitalRegister = exportDigitalRegister;
  window.printDigitalReceipt = printDigitalReceipt;
})();