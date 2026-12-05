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
console.log("Checked " + checked + " inline JavaScript blocks.");
if (failures) process.exit(1);
