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
- Payment receipt with government fee and SK Digital service fee separately itemized; downloadable/printable PDF and WhatsApp share.
- Document locker, complaint centre, appointment requests, new-service request, Hindi/English language support, renewal reminders.

### Staff
- Separate staff dashboard with task inbox, customer creation (only as authorized), assigned applications, document intake, pending-document reminders, customer chat, digital register and one-click application PDF.
- Upload and timestamp each receiving/interim document/final file as a distinct immutable history entry.
- Record customer payments, expenses and commission claims; admin approval required before commission/payment credit.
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
- Separate government fee and SK Digital service fee; customer-facing receipt and auditable ledger.
- Manage staff roles/permissions, assignments, approvals, complaints, documents, application stages, reminders and all reports.
- Activity history for important create/update/approve/reject/upload actions.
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
- Government fee is separate from SK Digital fee. Never add GST unless registration and applicable tax rules require it.
- Each service can have its own fee and document checklist; customer may start a request without uploading documents, but mark missing mandatory documents and explain that the official portal may require them before final submission.

## Initial technical audit (2026-12-05)
- Native Android phase-1 branch exists and has successful validation/build runs; source SHA above.
- Supabase public tables include applications, work_assignments, application_documents, services, public_schemes, application_required_documents, staff_profiles, special_staff_profiles and supporting tables.
- Current live catalogue snapshot: 28 service rows, 16 public scheme rows, 4 application-required-document rows. This is not yet 300+.
- Current application table had 1 row and application_documents had 0 rows at audit time; never infer that this means all historical files are absent from other tables/buckets.
- Supabase security advisor reports warnings, including SECURITY DEFINER RPCs callable by anon/authenticated and leaked-password protection disabled. Review each function's intended access before changing grants or function security; do not blanket-revoke.
- Existing native and web workflows must remain functional; preserve the light Royal Blue/White/Green visual direction.

## Delivery gates
1. Snapshot and verify recoverable code/database/storage backups.
2. Map existing web/native screens, database tables, RLS, storage buckets, Edge Functions and workflows.
3. Design additive schema/migrations and backward-compatible APIs.
4. Implement catalogue/search and customer application lifecycle.
5. Implement separate Staff/Special Staff/Admin workflows and fee/receipt/commission ledger.
6. Add reports, reminders, complaints, family eligibility, appointments and document locker.
7. Run Android build, web checks, SQL/RLS checks, Edge Function checks and regression tests for every role.
8. Verify on device with owner; only then publish release. Keep website public. Do not change repository visibility without explicit approval.

## Safety constraints
- Do not expose Supabase service-role/secret keys in web or APK.
- Do not delete customer records, applications or storage objects as cleanup.
- Do not make production schema or live deployments until backup/rollback plan is verified.
- Do not enable paid AI, messaging, SMS or other paid services without explicit cost approval.
