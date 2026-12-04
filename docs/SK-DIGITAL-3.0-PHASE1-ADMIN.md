# SK DIGITAL 3.0 — Phase 1 Admin Upgrade

## Scope
This work is isolated on branch `sk-digital-3.0-phase1`. Do not merge into the production website or release an APK until Android build and role-based tests pass.

## Existing Supabase resources verified
- `services`: service catalog (name, description, active, sort_order)
- `site_settings`: key/value JSON configuration
- `public_schemes`: scheme catalog with admin-only write policy and public read of active schemes
- `admin_users`, `staff_profiles`, `special_staff_profiles`, `customer_profiles`
- `applications`, `work_assignments`, `public_service_requests`

## Access control verified
- `services`: authenticated Admin full access via `is_active_admin()`; public read only
- `site_settings`: authenticated Admin full access via `is_active_admin()`; public reads restricted to specific allowlisted keys
- `public_schemes`: authenticated Admin full access via `is_active_admin()`; public reads active rows only

The Android app must use the signed-in Admin access token for writes. Never ship a service-role key in the APK.

## Fee configuration initialized
A single `site_settings` row was added if absent:
- key: `application_service_fee`
- amount: INR 50
- enabled: true
- government fees are separate

This is configuration only. It does **not** yet charge customers or enable online payment. Do not represent payment as completed until a payment provider and verified payment-record flow are integrated.

## Phase 1 implementation checklist
- [ ] Admin service CRUD (create, edit, activate/deactivate, reorder)
- [ ] Admin scheme moderation (draft/proposal, approve, publish, reject)
- [ ] Admin settings editor with explicit allowlist; protect sensitive keys
- [ ] Application service fee editor, default ₹50, with government fees separate
- [ ] Staff and customer management actions with server-side role checks
- [ ] Activity logging for Admin mutations
- [ ] Build APK and test Admin/Staff/Special Staff/Customer roles before release

## Safety
No production website deployment, APK release, schema migration, payment capture, or RLS policy relaxation is authorized by this implementation note.
