# SK Digital Final Upgrade — Implementation Plan

Status: In progress on isolated branch `sk-digital-final-upgrade`.
Baseline: `sk-digital-3.0-phase1` at `ed957cd7de443e8dad5362c4dfbe4255d86ac6d8`.
Production policy: do not deploy to the live website/Worker or merge into `main` until the upgrade passes validation and the owner explicitly approves release.

## Owner-approved scope

### Customer
- Unified searchable catalogue targeting 300+ verified schemes and services.
- Partial Hindi/English search, transliteration/aliases, typo-tolerant suggestions, related search terms.
- Popular services below search, ordered by actual application usage, with admin pin/priority override.
- Scheme/service details: eligibility, benefits, document checklist, fees, availability, official source and application route.
- Allow an application to be created before all documents are uploaded; mark required documents pending and allow later submission. Never imply that a government portal accepts incomplete applications if it does not.
- Family member profiles and eligibility discovery, with consent and privacy controls.
- Application tracking, multi-stage receiving/acknowledgement history, interim receipts and final certificate/document history.
- Customer-facing receipt must show exactly: Government Fee + one combined **Platform Fee (SK Digital charges included)** + Total. Do not expose separate staff/platform splits or internal compensation on the customer receipt.
- Downloadable/printable PDF receipt and WhatsApp share.
- Document locker, complaint centre, appointment requests, new-service request, Hindi/English language support, renewal reminders.

### Staff
- Separate staff dashboard with task inbox, customer creation (only as authorized), assigned applications, document intake, pending-document reminders, customer chat, digital register and one-click application PDF.
- Upload and timestamp each receiving/interim document/final file as a distinct immutable history entry.
- Staff may see only their own assigned work and the staff compensation amount/earning status explicitly authorized by Admin; never expose the internal Platform Fee composition or platform revenue.
- Staff can submit expense claims for Admin review where enabled; no automatic wallet/coin/bonus/commission credits.
- Staff performance, daily work summary, feedback and correction requests.
- No cross-staff data access beyond assigned/authorized scope.

### Special Staff
- Separate Shram/UPBOCW-only workspace.
- New registration, renewal, correction, labour scheme applications, worker documents and customer history.
- Send applications to Admin and work only on Admin assignments.
- Track card issue date, renewal due date and reminders.
- Separate pending document intake queue for non-Shram applications; do not allow Special Staff to process unrelated services.

### Admin
- Full catalogue, aliases, categories, document checklists, official links, availability and fee management.
- Pin/popularity controls and verified service publishing.
- One fee configuration per service with:
  - Government Fee (pass-through amount where applicable).
  - Customer-facing combined Platform Fee (all SK Digital charges bundled into one line).
  - Internal Platform Fee allocation fields, including staff compensation/share, Admin's own service-work income, and SK Digital retained platform revenue.
  - Effective dates, service/staff assignment overrides, approval rules and change history.
- Only Admin can view/edit the internal Platform Fee split, set staff compensation and approve staff expense/payment entries. Staff must not see platform revenue or other staff's financial data.
- Customer receipts show Government Fee, combined Platform Fee and Total only. Staff/platform split remains in the Admin-only ledger and reports.
- Admin financial dashboard must separately report gross collections, government-fee pass-through, combined Platform Fee collected, staff payable/paid, Admin's own work income, retained platform revenue, operating expenses and net balance. Avoid double-counting any allocation.
- Preserve the fee snapshot on each application/receipt. New fee settings apply only to new applications; historical receipts and ledger entries remain immutable. Corrections require an auditable adjustment entry, not rewriting old records.
- Never add GST by default. Show/collect GST only if SK Digital is registered and the charge is legally applicable; obtain CA confirmation for the final tax/accounting treatment.
- Manage staff roles/permissions, assignments, approvals, complaints, documents, application stages, reminders and all reports.
- Activity history for important create/update/approve/reject/upload/fee-change actions.
- Backup, restore verification and security review.

## Application lifecycle model
One application number must contain a chronological event/document timeline:
1. Application created/submitted.
2. Initial receiving/acknowledgement (zero or one).
3. Any number of interim receiving/status documents.
4. Correction/re-submission events where applicable.
5. Final outcome: final certificate/document, rejection, or closure.
Each entry records actor, role, timestamp, document type, visibility, notes and storage reference. Preserve previous entries; do not overwrite history. Support fast one-day completion and multi-day workflows without assuming a fixed number of receipts.

## Catalog quality rules
- 300+ is a target, not a reason to invent entries. Publish only entries with verified official source, current availability, eligibility, documents and application route.
- Distinguish active, temporarily closed, information-only and unavailable services.
- Avoid duplicate services and duplicate scheme/service names.
- Government fee is separate from the combined Platform Fee. Never add GST unless registration and applicable tax rules require it.
- Each service can have its own fee and document checklist; customer may start a request without uploading documents, but mark missing mandatory documents and explain that the official portal may require them before final submission.

## Initial technical audit (2026-12-05)
- Native Android phase-1 branch exists and has successful validation/build runs; source SHA above.
- Supabase project is active and healthy. Current public schema includes applications, work_assignments, application_documents, services, public_schemes, staff_profiles, special_staff_profiles and supporting tables; RLS is enabled on inspected public tables.
- Current live catalogue snapshot: 28 service rows, 16 public scheme rows, 4 application-required-document rows. This is not yet 300+.
- Current application table had 1 row and application_documents had 0 rows at audit time; never infer that this means all historical files are absent from other tables/buckets.
- Migration history shows earlier staff fee/commission foundations were later removed as part of the December 3 removal of coin, referral, bonus, payment and commission systems. Do not revive the old coin/reward wallet system. Design the new combined Platform Fee and Admin-only allocation ledger as a distinct money-accounting feature, separate from customer wallet/coins.
- Security advisor reports SECURITY DEFINER functions callable by anon/authenticated and leaked-password protection disabled, plus informational RLS-without-policy findings on three tables. Review each function's intended access before changing grants or function security; do not blanket-revoke. Check whether the three no-policy tables are intentionally inaccessible.
- Existing native and web workflows must remain functional; preserve the light Royal Blue/White/Green visual direction.

## Delivery gates
1. Snapshot and verify recoverable code/database/storage backups.
2. Map existing web/native screens, database tables, RLS, storage buckets, Edge Functions and workflows.
3. Design additive schema/migrations and backward-compatible APIs.
4. Implement catalogue/search and customer application lifecycle.
5. Implement separate Staff/Special Staff/Admin workflows and the combined Platform Fee receipt + Admin-only allocation ledger.
6. Add reports, reminders, complaints, family eligibility, appointments and document locker.
7. Run Android build, web checks, SQL/RLS checks, Edge Function checks and regression tests for every role.
8. Verify on device with owner; only then publish release. Keep website public. Do not change repository visibility without explicit approval.

## Safety constraints
- Do not expose Supabase service-role/secret keys in web or APK.
- Do not delete customer records, applications or storage objects as cleanup.
- Do not make production schema or live deployments until backup/rollback plan is verified.
- Do not enable paid AI, messaging, SMS or other paid services without explicit cost approval.
- Existing encrypted database and code backups must be verified restorable before any production migration or destructive operation.


## 2026-12-05 incremental implementation update

- Admin now has an application-specific fee editor. It loads the fee snapshot by application number and can change Government Fee, combined Platform Fee and the Admin-only internal allocation before any payment is recorded. A reason is mandatory. Once a payment/receipt exists, the RPC rejects fee changes. The adjustment is append-audited, and any pending staff payable for that application is refreshed.
- Customer document uploads and copies into the Document Locker now display an explicit consent confirmation. The confirmation must be recorded in the append-only `customer_document_consents` table before the file action proceeds. The consent log stores the customer, purpose, document name, notice version and timestamp.
- Privacy Policy now describes private storage buckets, time-limited signed access, customer permission, document minimisation and Masked Aadhaar guidance. Terms now describe the separate Government Fee and combined Platform Fee; the previous statement that all center service help was free has been corrected.
- Verified live storage configuration during audit: `application-documents` and `customer-document-locker` are both private. Their configured upload limits are 15 MB and 5 MB respectively, with PDF/JPEG/PNG/WEBP and PDF/JPEG/PNG allowed respectively.
- Android debug validation workflow now uploads the generated installable debug APK as a 14-day GitHub Actions artifact. This is a test/debug APK, not a signed production release.
- Latest web syntax checks have passed on earlier commits. Re-run and confirm the current head after the latest migration/workflow changes.
- Production migrations remain unapplied. A paid Supabase development branch was intentionally not created to avoid recurring cost. Therefore SQL/RLS runtime tests remain an open release gate.
- Security advisor warnings remain for existing SECURITY DEFINER RPCs and disabled leaked-password protection. Review each RPC's intended public/customer/admin access and enable password protection only after validating compatibility; do not blanket-revoke grants.
