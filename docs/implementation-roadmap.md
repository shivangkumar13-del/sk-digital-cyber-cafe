# SK Digital Cyber Cafe — Current Product & Release Plan

Last reviewed: 2026-12-04

## Product principles
- Public website remains available at https://skdigi.pages.dev/.
- Use a bright Light Theme with Royal Blue, White, light Green and readable Hindi/English text.
- Keep layouts mobile-first, compact, clear and consistent across Customer, Admin, Staff and Special Staff pages.
- Customer-facing service information and required documents should be visible before login; application submission and private records require the appropriate account.
- Walk-in shop customers must also receive a Customer ID so their work is recorded in the same portal.
- Keep the customer workflow free and simple.

## Customer portal
- Customer registration/login, Customer ID, profile and account status.
- Application history, status tracking, re-application and secure final-file access.
- Private Document Locker for customer-selected files.
- Admin-approved final documents available in the Customer Account for at least 90 days, so a lost hard copy can be downloaded again.
- Family-member profiles where needed for applications.
- Customer support chat and a separate work/complaint request flow with Request Number and private Tracking Token.
- Never expose passwords, OTPs or private document URLs in public pages.

## Walk-in customer and digital register
- Staff creates a Customer ID for a customer who visits the shop.
- Applications and uploaded documents are linked to that Customer ID.
- Admin Digital Register shows date, application number, customer name, mobile, Customer ID, service, status, assigned team member and receipt.
- Register supports search/filter, CSV export and print/PDF.
- Completed work can produce a clearly labelled SK Digital work-completion receipt; it must not be presented as a government-issued receipt or certificate.
- Include all relevant application sources, including Special Staff / Labour Department work, in the consolidated register.

## Admin workspace
- Manage customers, staff and Special Staff accounts; Admin controls staff profile photos and account activation.
- Manage applications, work assignments, required documents, final-file approvals, services, fees, schemes, notices and team profiles.
- Show pending work, new complaints, submitted documents and overdue assignments.
- Customer Chat Inbox and work/complaint request queue with assignment and status controls.
- Live Visitors & Login Monitor: Guest, Customer, Staff, Special Staff and Admin; online/offline state, login time, last active, page, IP address, approximate city/region/country and device/browser.
- Never display user passwords in monitoring screens.
- Keep an Admin activity trail for important record changes.

## Staff workspace
- Staff accounts are created and controlled by Admin.
- Staff can create Customer IDs, link applications, handle customer chat, view assigned work and upload supporting documents.
- Staff-submitted completion documents remain pending until Admin review and approval.
- Staff must not make private documents visible to customers or change Admin-only approval fields.

## Special Staff workspace
- Special Staff access is created and controlled by Admin.
- Scope is limited to Labour Department / Shram services.
- Support new Shram Card, renewal, scheme applications, corrections and document updates.
- Maintain pending document requests, Admin submission/status updates and one-year renewal reminders after completed work.

## Documents, privacy and retention
- Keep application and customer document buckets private.
- Use short-lived signed URLs and owner/role-scoped Storage access.
- Final approved documents remain available in the Customer Account for at least 90 days unless a lawful, security or customer-request exception applies.
- Visitor/Login activity records are retained for 30 days and cleaned by a scheduled database job.
- Privacy Policy must accurately describe the information collected, approximate location, device/browser data and retention periods.

## Backup and recovery
- Daily GitHub source backup artifact: 90-day retention.
- Encrypted Supabase backup includes database schema/data, roles, Auth schema, Storage metadata and downloaded Storage files; artifact retention: 90 days.
- Uptime workflow checks the Pages website and Worker endpoint.
- One-Click Restore is restricted to commits at or after the approved safe baseline. Do not test restore against production because it changes live code.

## Security and release gates
- Never expose Supabase service-role/secret keys in browser code.
- Enable and maintain RLS on all exposed tables; private Storage buckets require scoped policies.
- Review every SECURITY DEFINER function for a fixed search_path, input validation, ownership/admin checks and least-privilege EXECUTE grants.
- Preserve token-based tracking only when tokens are high-entropy or strongly rate-limited.
- Test Customer, Admin, Staff and Special Staff login, applications, assignments, document upload/download, chat, complaint requests and mobile navigation.
- Re-run Supabase security/performance/health checks after database changes.
- Deploy only after static checks and role-based regression tests pass.

## Current audit snapshot — 2026-12-04
- Supabase project is ACTIVE_HEALTHY on PostgreSQL 17.
- All public tables have RLS enabled.
- No public financial tables, views or functions remain in the live database.
- Customer Support, complaint requests, Digital Register, Visitor/Login Monitor and private document flows are present in the codebase.
- Daily source backup and encrypted Supabase backup artifacts were successfully created on 2026-12-03 and are retained for 90 days.
- A daily 30-day visitor-session cleanup job is active.
- Supabase currently reports warnings for public/authenticated SECURITY DEFINER function execution, overlapping permissive RLS policies and disabled leaked-password protection. These must be reviewed without breaking public token tracking or Admin-guarded workflows.
- Browser end-to-end tests for each real role remain a release gate; successful deployment alone does not prove every authenticated flow works.
