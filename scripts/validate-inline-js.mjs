import fs from "node:fs";
import vm from "node:vm";

const files = [
  "admin.html",
  "staff-dashboard.html",
  "special-staff-dashboard.html",
  "customer.html",
  "customer-account.html",
  "index.html"
];

let checked = 0;
let failures = 0;
for (const file of files) {
  const html = fs.readFileSync(file, "utf8");
  const re = /<script\b([^>]*)>([\s\S]*?)<\/script>/gi;
  let match;
  let index = 0;
  while ((match = re.exec(html))) {
    const attrs = match[1] || "";
    const code = match[2] || "";
    if (/\bsrc\s*=/.test(attrs) || !code.trim()) continue;
    index++;
    try {
      new vm.Script(code, { filename: file + "#inline-script-" + index });
      checked++;
    } catch (error) {
      failures++;
      console.error("Syntax error in " + file + " inline script " + index + ":");
      console.error(error.stack || error.message);
    }
  }
}

const customerAccount = fs.readFileSync("customer-account.html", "utf8");
const staffHtml = fs.readFileSync("staff-dashboard.html", "utf8");
const adminHtml = fs.readFileSync("admin.html", "utf8");
const feeSecurityMigration = fs.readFileSync(
  "supabase/migrations/20261205175500_protect_internal_fee_allocations.sql",
  "utf8"
);

if (/from\(['"]application_fee_snapshots['"]\)\.select\([^)]*(staff_compensation|admin_work_income|platform_retained)/s.test(customerAccount)) {
  failures++;
  console.error("Customer account must not select internal fee allocation columns.");
}
if (/from\(['"]application_fee_snapshots['"]\)\.select\([^)]*(staff_compensation|admin_work_income|platform_retained)/s.test(staffHtml)) {
  failures++;
  console.error("Staff dashboard must not select internal fee allocation columns.");
}
if (!staffHtml.includes(".eq('staff_user_id',currentUser.id)")) {
  failures++;
  console.error("Staff fee query must be scoped to the signed-in staff user.");
}
if (!adminHtml.includes("admin_get_application_fee_snapshot")) {
  failures++;
  console.error("Admin fee editor must load internal allocations through the Admin-only RPC.");
}
const publicFeeGrant = feeSecurityMigration.match(
  /grant select \(([\s\S]*?)\) on public\.application_fee_snapshots to authenticated;/
);
if (
  !feeSecurityMigration.includes("revoke all on public.application_fee_snapshots from anon, authenticated") ||
  !publicFeeGrant ||
  /(staff_compensation|admin_work_income|platform_retained)/.test(publicFeeGrant?.[1] || "") ||
  !feeSecurityMigration.includes("if not public.is_active_admin()") ||
  !feeSecurityMigration.includes("admin_get_application_fee_snapshot")
) {
  failures++;
  console.error("Fee allocation privacy migration is missing a required access-control guard.");
}

console.log("Checked " + checked + " inline JavaScript blocks.");
if (failures) process.exit(1);
