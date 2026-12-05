# SK Digital Cyber Cafe — Four-App Shared System

Status: approved architecture baseline (2026-12-05)
Target branch: four-app-shared-system
Production deployment: not performed by this document.

## Product decision
Build four role-specific Android applications on one shared backend:
- Member: customer self-service, scheme discovery, applications, payments, wallet, document locker, support.
- Staff: assigned work, customer onboarding, application handling, attendance, commission/expenses, support.
- Special Staff: Shram Department scope, assigned Shram applications, secure document intake, renewal reminders, Admin final approval.
- Admin: Owner command center, staff/customer management, assignment, approvals, finance, catalogue/CMS, security, audit and backup controls.

## Shared system decisions
1. One shared Supabase project/database.
2. Central authentication with server-controlled role authorization.
3. One unique Customer ID across all channels.
4. Live application and assignment synchronization.
5. Central Admin assignment with notifications and permitted self-claim.
6. Private document storage; assignment/role-scoped access, signed access, watermark and audit.
7. One central wallet with separate INR and coin ledgers; no client-side balance writes.
8. Server-side payment verification, idempotency, duplicate/fraud checks, receipt and refund workflow.
9. Central notification service; channel delivery only when configured and consented.
10. Shared secure customer/staff/admin conversations.
11. One master scheme/service catalogue.
12. Automated encrypted backups with restore validation and alerts.
13. Offline drafts/scans only; explicit user-approved sync queue. No offline payment settlement.
14. Central version/configuration management and changelog.
15. Owner Master Control; delegated least-privilege roles for Manager, Accountant and Support.

## Architecture boundaries
- Android clients never receive Supabase service-role/secret keys.
- Authorization is enforced in Postgres RLS and authenticated Edge Functions, not by hiding UI controls.
- User-editable auth metadata must never determine roles. Roles are stored in trusted server-controlled records/claims.
- Sensitive operations (wallet adjustments, refunds, fee changes, final approvals, staff payments, access grants, account deletion) require explicit permission and audit records.
- Public tracking endpoints may expose only minimal status using high-entropy token verification; never return documents or personal data to anonymous callers.
- Documents remain in private buckets; clients obtain short-lived, narrowly scoped access only after authorization.
- Payments are credited only after server-side provider verification. Repeated callbacks must be idempotent.
- Customer receipts are SK Digital service receipts, not government receipts; internal staff/admin allocations are never shown to customers.
- Android updates can notify and guide users to an approved install/update path; no claim of silent installation.

## Existing implementation discovered during initial audit
- Repository: shivangkumar13-del/sk-digital-cyber-cafe (default branch main).
- Current repository visibility: public.
- Existing web pages include customer, staff, special-staff and admin portals.
- Existing APK workflow builds four Capacitor shells that load remote Pages URLs; this is not a fully native Android UI.
- Existing package pins Capacitor 7.4.3.
- Existing Supabase project is active on ap-south-1, PostgreSQL 17.
- Existing schema already includes applications, work_assignments, customers/customer_profiles, staff_profiles, special_staff_profiles, public_schemes, services, application_documents, customer_document_locker, chats, notifications, fee/payment-related tables and audit tables.
- Existing migrations contain substantial prior hardening and workflow logic; preserve and extend rather than recreate.
- Existing GitHub workflows include daily source backup, encrypted Supabase backup, restore workflow, Pages/Worker deployment and APK builds. Backup workflow configuration must be validated from run history before relying on it.

## Build sequence
### Phase 1 — Read-only audit and baseline
Inspect every portal's auth/data flow, SQL migrations, RLS policies, Edge Functions, Storage bucket policies, GitHub Actions and current production health. Record exact gaps. Do not run restore, reset, destructive SQL or production deploy as part of audit.

### Phase 2 — Shared backend contract
Define trusted roles, customer identity mapping, application lifecycle, assignment lifecycle, document metadata/access, wallet/payment ledger, notification events, chat threads, catalogue contract and audit events. Add additive migrations only after policy review.

### Phase 3 — Security and backend services
Resolve security findings after inspecting each affected function and its callers. Verify RLS ownership and assignment boundaries, Edge Function auth, signed document access, rate limits, idempotent payment webhooks and audit coverage. Run database advisors and integration tests.

### Phase 4 — Native Android foundation
Create a Kotlin/Jetpack Compose Android project with shared design system, shared API/auth/data modules and four app entry points/flavors with the existing package IDs. Implement session handling, secure token storage, navigation, connectivity/offline draft queue, remote config and update notices. Keep existing Capacitor releases available until native builds pass acceptance tests.

### Phase 5 — Role applications
Implement Member, Staff, Special Staff and Admin experiences against the shared backend contract. Do not duplicate business rules in each client.

### Phase 6 — Integration and acceptance
Test role isolation, one Customer ID, live sync, assignment, final approval, document privacy, payment idempotency, receipts, notifications, chat, backup restore, offline conflict handling, Android install/upgrade and desktop/mobile web compatibility.

### Phase 7 — Controlled release
Build signed APKs using existing protected signing secrets, verify signatures and package IDs, publish candidate artifacts, test on physical devices, then deploy web/backend changes in small reversible releases. Production migration and release must have a verified backup and rollback plan.

## Initial audit findings requiring review
- Supabase advisor reports five anonymous-callable SECURITY DEFINER functions, 21 authenticated-callable SECURITY DEFINER functions, 25 multiple-permissive-policy findings, and leaked-password protection disabled. These are review findings, not proof each function is exploitable. Inspect function bodies and intended token-based public workflows before changing grants or policies.
- Current public repository contains app source and workflows. Repository privacy is a separate owner decision and is not changed here.
- Current APK build workflow uses Capacitor with remote server URLs; native Compose implementation remains to be built.
