# SK Digital — Native Shared Backend Contract

Status: Step 2 baseline; reviewed against the live Supabase project on 2026-12-05.
Target branch: `four-app-shared-system`.
Scope: additive contract documentation only. No production schema, auth settings, data, Edge Functions, website deployment, or repository visibility changed.

## 1. Shared project

- Supabase project: `vbanawzfmubiezizuntg` (ap-south-1, PostgreSQL 17; active/healthy).
- All four native applications use this one project and the same Customer ID identity.
- Android clients may contain only the project URL and a publishable/legacy anon key. Never embed `service_role`, `STAFF_SERVICE_KEY`, or any secret key.

## 2. Trusted role resolution

A user's role must be derived from trusted database records after validating the Supabase Auth session; never trust `user_metadata.account_type`, a client-supplied role, or a hidden navigation tab as authorization.

| App | Trusted record | Access rule |
|---|---|---|
| Member | `customer_profiles.user_id = auth.uid()` | Own profile, own applications/documents/chat/wallet only |
| Staff | `staff_profiles.user_id = auth.uid()` and `active = true` | Own profile plus explicitly assigned work and permitted customer workflows |
| Special Staff | `special_staff_profiles.user_id = auth.uid()` and active status | Shram-only assignments and allowed document intake |
| Admin | `admin_users.user_id = auth.uid()` and `active = true` | Owner/admin operations; privileged actions must be server checked and audited |

If an account matches multiple role records, the app must fail closed and request Admin review rather than guessing which role to use.

## 3. Existing backend resources confirmed

Core tables present with RLS enabled include:
- Identity/roles: `customer_profiles`, `staff_profiles`, `special_staff_profiles`, `admin_users`, `customers`.
- Catalogue: `public_schemes`, `services`, `application_required_documents`, `site_settings`.
- Work: `applications`, `work_assignments`, `special_staff_applications`, `special_staff_application_updates`, `work_inbox_items`, `application_stages`, `application_stage_events`.
- Files: `application_documents`, `customer_document_locker`, `application_document_requests`, `application_document_request_uploads`, `special_staff_application_documents`.
- Communication: `customer_chat_threads`, `customer_chat_messages`, `staff_chat_messages`, `chat_messages`, `user_notifications`.
- Finance/audit: `application_fee_snapshots`, `application_fee_payments`, `service_fee_settings`, `staff_fee_payables`, `admin_fee_audit_logs`, `application_fee_adjustment_audit`, `staff_fee_payable_audit`, `admin_activity_logs`, `api_rate_limits`.

Active Edge Functions include `staff-mobile-login`, `staff-customer-accounts`, `admin-staff-accounts`, `admin-special-staff-accounts`, `create-demo-accounts`, `staff-document-intake`, `customer-documents`, and `customer-chat`. Native clients should call existing server workflows rather than recreate privileged business rules.

## 4. Authentication contract

- Member login uses the existing Customer identity/login flow; preserve existing customer IDs and password credentials.
- Staff login may use `staff-mobile-login` with Staff ID/mobile and password. It currently returns access and refresh tokens after server-side profile/active checks and rate limits. Native implementation must persist and refresh sessions securely; do not store passwords.
- Admin and Special Staff authentication must validate the active trusted role record after Auth session validation. Do not grant access based on a client-provided role name.
- Staff account creation, password resets, demo account creation, and privileged account changes remain server-side Admin workflows.
- A successful Auth login alone is not enough: fetch the trusted role record and reject inactive/missing profiles.

## 5. Data and lifecycle contract

- Member: read active catalogue; create/track own applications; view own stage timeline, permitted final files, wallet/receipts and chat.
- Staff: list only assigned work; submit permitted progress/documents; customer onboarding through the existing Edge Function; no direct wallet balance mutation.
- Special Staff: only Shram-scoped work and intake permitted by its profile/assignment.
- Admin: central assignment, account approval, fee/payment review, catalogue management, and final approvals through existing privileged server functions.
- Every application mutation must preserve the existing status/stage history and audit events.
- Document bytes stay in private Storage. App requests a narrowly scoped, short-lived signed URL only after server authorization; never make document buckets public.
- Payment status and balances are server authoritative. No client-side wallet credit/debit or payment success based only on a client callback.
- Chat and notifications must be scoped to the authenticated user/thread/assignment.

## 6. Security review gates before native feature rollout

The live Supabase Security Advisor currently reports:
- 5 anonymous-callable SECURITY DEFINER functions,
- 21 authenticated-callable SECURITY DEFINER functions,
- leaked-password protection disabled.

These are review findings, not automatic proof of exploitability. Some anonymous functions support token-protected public tracking/intake. Inspect each function body and callers before changing grants or policies. Do not mass-revoke or replace functions. Keep RLS enabled and validate ownership/assignment checks. Enable leaked-password protection only after confirming the existing customer/staff password and recovery UX will remain usable.

## 7. Native client implementation sequence

1. Add shared configuration and Supabase client module with URL/key supplied only through CI/local environment configuration.
2. Implement secure session persistence/refresh and login screens per role, reusing existing identity rules.
3. Resolve trusted role from database; route to role-specific home only after validation.
4. Add read-only live catalogue and profile calls first; test RLS with real test accounts.
5. Add applications, assignments, documents, chat and finance workflows one at a time with server authorization and audit coverage.
6. Build all four APK variants and run role-isolation tests before considering any release.

## 8. Non-goals / release guardrails

- This contract does not change live Supabase data or security policies.
- Do not deploy web/Worker or merge to `main` during native development.
- Do not label the current Compose starter APKs as production-ready; authentication, backend calls, and role workflows still need implementation and acceptance tests.
- Signed release APKs require protected signing credentials and a separate verified release process.
