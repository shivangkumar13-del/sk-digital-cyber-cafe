# SK Digital Cyber Cafe — Implementation Roadmap

## Working rules
- Preserve all existing production data, applications, tracking tokens, chat threads, documents, staff accounts, and working features.
- Develop on `feature/customer-referral-portal`; do not deploy to production until the phase is tested.
- Keep the current no-login application submission and secure 64-character tracking-token flow working while adding optional customer accounts.
- Never expose Supabase service-role/secret keys in browser code.
- Every exposed public table must have RLS and explicit least-privilege grants. Do not rely on default Data API exposure.
- Do not treat purchased coins, promotional/referral coins, or rupees as interchangeable. No coin cash-out or cash conversion is enabled by default.

## Approved product requirements

### Customer-facing site
- Modern premium Indian tricolour design: saffron, white, green with light-blue accents; readable Hindi/English; responsive mobile and desktop.
- Header, 3D hero slider with five slides, visible Customer Login, service fees and apply links, schemes, offers, notices, tracking, contact, chat, director/operator profiles, and footer.
- Services and schemes must be editable by Admin without code.

### Customer accounts and dashboard
- Email + password login with email OTP verification; easy registration with only necessary details.
- Customer ID format: SKDC10001-style unique ID.
- Hindi and English language selection.
- Dashboard shows profile, applications, statuses, wallet balances, offers, notifications, support and referral details.
- Application options: apply, view/copy previous applications, secure document locker, and separate family-member profiles.
- Preserve token-based tracking for customers who do not create an account.
- Uploaded documents: camera/gallery/PDF, safe reuse where permitted, private storage and scoped access.
- Final files appear only after Admin approval and are delivered through secure dashboard access and configured notifications.

### Referral programme
- Each registered customer receives a unique referral code.
- New customers may enter a referral code during registration.
- Default reward trigger: referred customer submits their first application and Admin verifies it.
- Admin controls reward amount, programme enable/disable, and terms.
- One qualifying reward per new customer; prevent self-referrals, duplicate rewards, and code tampering.
- Referral reward is promotional/free coin credit, separately ledgered from purchased coins and cash.
- Customer and Admin can view referral status/history.

### Wallet and payments
- Maintain separate purchased-coin and promotional/free-coin balances and immutable transaction history.
- Referral/festival/registration/offer bonuses are promotional coins.
- No assumption that coins are cash-equivalent, transferable, or withdrawable.
- Real payments and any bank payout process must use a compliant payment/payout provider, authoritative server-side verification, audit records and appropriate KYC/controls. Never credit a wallet from a payment screenshot alone.

### Admin and Staff
- Admin controls customers, staff, applications, Pending/Done work, services, fees, schemes, offers, notices, sliders, themes, reports, wallet ledgers and payout requests.
- Staff accounts remain Admin-controlled; assigned work must appear in Staff dashboard.
- Assignment alerts are in-dashboard immediately; WhatsApp and email alerts require configured Business/API and email integrations.
- Staff dashboard includes profile/photo, assigned work, deadlines, commission, document upload, chat, attendance and performance.

## Delivery phases
1. **Repository and backend audit** — preserve existing flows, inspect RLS, functions, storage and deployment configuration.
2. **Customer identity foundation** — customer Auth, verified-email flow, profile, unique customer ID, referral code; keep anonymous/token tracking.
3. **Referral and coin ledger** — secure server-side reward qualification, admin settings, separate promotional and purchased balances, immutable ledger.
4. **Customer dashboard** — applications, prior copies, family profiles, document locker, notifications, support and referral history.
5. **Admin controls** — customer/referral management, reward settings, reports and audit history.
6. **Homepage and design alignment** — apply approved Indian premium design and Admin-editable content.
7. **QA and release** — RLS tests, authorization tests, mobile checks, regression checks, Supabase advisors, then controlled deployment.

## Current audit snapshot (2026-11-29)
- Supabase project `vbanawzfmubiezizuntg` is `ACTIVE_HEALTHY`, PostgreSQL 17.
- Existing tables include applications, admin_users, staff_profiles, services, site_settings, payment settings/records, work assignments, application documents, customer chat, staff chat, and staff/customer work records.
- Existing customer application page currently supports no-login application submission and secure token-based tracking; the portal chooser says customers do not need an account. The new account portal must be additive, not a replacement.
- Existing active Edge Functions include `customer-chat`, `customer-documents`, and `approve-staff-request`.
- Security advisor currently reports one RLS-enabled table without policies (`chat_test`), several callable SECURITY DEFINER functions, and leaked-password protection disabled. Review these separately; do not change existing token RPC permissions blindly because some may be intentionally public and token-validated.
- No production data reset or destructive change is authorized.

## Work completed on feature/customer-referral-portal (2026-11-29)
- Added additive Supabase migration for customer profiles, SKDC customer numbers, unique referral codes, family profiles, referral records, referral programme settings, and separate purchased/promotional coin ledger.
- Added database-generated customer profiles only for Auth signups explicitly marked `account_type=customer`; invited Staff/Admin users are intentionally excluded.
- Added own-profile/family/referral/ledger RLS, own-application read access, a balance view, one-time referral-code application RPC, and Admin-only referral verification/reward RPC.
- Added `customer-account.html` with email/password registration/login, signup email OTP entry, customer ID, referral code, coin balances, application history, family profiles and referral history.
- Added homepage and application-portal links to Customer Login.
- Added Admin `Referrals & Coins` tab with reward settings and explicit Verify & Reward action.
- Verification confirmed five new tables, customer profile trigger, scoped trigger condition, referral balance view and referral settings row.
- Not deployed to production. Email OTP delivery still depends on Supabase Auth email template configuration; password + a second OTP on every login needs a separately configured MFA/email delivery flow. Existing token-only applications remain supported.
- Security advisor still flags pre-existing public token RPCs, other SECURITY DEFINER RPCs, `chat_test` without policies, and disabled leaked-password protection. These require a separate careful review; public token RPCs were not revoked because they support the existing anonymous tracking workflow.

## Customer Document Locker and account-linked re-application (2026-11-29)
- Created a private Supabase Storage bucket `customer-document-locker` (PDF/JPEG/PNG, maximum 5 MiB per file).
- Created `customer_document_locker` with owner-only RLS, metadata validation, per-customer storage folder policies for upload/read/delete, and Admin read access.
- Added Customer Dashboard UI for camera/gallery/PDF upload, private signed download, delete, and copy from previously customer-visible application documents into the Locker.
- Added a "फिर से Apply करें" action to each account-linked application; it opens the existing application portal with the previous service preselected, without putting personal data in the URL.
- Updated `submit_direct_application` so a signed-in user with a row in `customer_profiles` gets `customer_user_id=auth.uid()`. Anonymous token-based applications remain unlinked and keep their existing secure tracking-token flow; staff/admin are not linked as customers.
- Verified: locker table exists with RLS enabled; three table policies and three Storage object policies exist; bucket is private with 5 MiB limit; application-document customer-read policy only returns customer-visible files for their own applications.
- Security advisor still reports pre-existing issues: `chat_test` has RLS without policies, several existing SECURITY DEFINER RPCs are executable by anon/authenticated (including intentionally public tracking/submission functions and admin-guarded RPCs), and leaked-password protection is disabled. These are not silently changed because revoking existing token RPC access could break anonymous application tracking.
- Not yet merged or deployed to the live site. End-to-end upload/download, Auth OTP delivery, and customer/staff/admin role testing still require browser testing.

- Added secure linking of older anonymous/token-tracked applications to a Customer Account. Customer must provide the original 64-character secret tracking token and the mobile number on their profile must match the application mobile; the database stores only the token hash. The RPC is executable by authenticated users only, not anon.
- Added an Application Copy print/save-as-PDF receipt and a one-click re-apply action using the previous service. Personal details are not placed in the URL.
- Tightened EXECUTE privileges for referral-code application and Admin referral reward RPCs: authenticated only, anon denied. Admin reward RPC still checks active Admin inside the function.
- Verified privilege checks: anonymous cannot link old applications or apply referral codes; authenticated sessions can invoke the customer RPCs; token hash and mobile match are enforced.

- Added Customer Bank / UPI payout details and payment request flow. Customers can save UPI or NEFT/IMPS bank details, submit a manual payout request, and see request status plus Admin transaction reference. Customer bank details and requests are protected by RLS: customers see only their own records; active Admin can review; Staff has no table access.
- Added Admin Customer Payouts panel with masked bank account numbers, reveal-on-demand, Approve / Reject / Mark Paid actions, and mandatory real transaction reference before marking Paid. The site does not execute bank/UPI transfers automatically; Admin must send payment separately through their bank/provider.
- Verified both payout tables have RLS enabled and authenticated-only table privileges; anon has no SELECT/INSERT access. Existing Purchased and Promotional Coins remain separate and are not cash-withdrawable.
- Browser end-to-end tests and actual bank/UPI transfer integration remain pending. Payout request is a manual Admin workflow, not an automatic wallet cash-out or payment-provider integration.

- Added Customer Coin Transaction History (last 100 entries), showing Purchased vs Free / Promotional credits and debits with reason and timestamp. Existing `customer_coin_balances` is a `security_invoker=true` view over the customer profile and coin ledger, so balances remain derived from the ledger rather than a separately editable total.
- Added Admin Customer Coin Wallet controls: search/select a Customer, inspect Purchased and Promotional balances separately, grant only Promotional Coins with a reason, and review recent coin ledger entries. Granting is an authenticated SECURITY DEFINER RPC that checks active Admin, validates amount/reason/customer, and uses an idempotency request UUID. Direct authenticated writes to the coin ledger are revoked; Customer/Admin reads remain constrained by the existing owner/Admin RLS policy.
- Verified the balance view uses `security_invoker=true`; anon cannot read the coin ledger or call the Admin grant RPC; authenticated users can read the ledger under RLS but cannot insert directly; authenticated can invoke the guarded Admin RPC. No existing customer or coin ledger rows were present during verification.
- Purchased Coins are not manually granted by this Admin panel. A real payment-verification workflow/provider is still required before Purchased Coin credit can be safely enabled. Promotional Coins are not cash-equivalent and cannot be withdrawn.
- Coin-wallet migration source is committed at `supabase/migrations/20261129183000_customer_coin_wallet_history_and_admin_grants.sql`. The live Supabase SQL was applied and verified directly; this repository migration file documents the same change for future environment setup.
- The Supabase Security Advisor flags the new Admin coin-grant RPC because authenticated sessions can invoke SECURITY DEFINER functions. This is intentional for the Admin UI: the function checks `auth.uid()` and `is_active_admin()` internally before any grant, and anon EXECUTE is revoked. The broader pre-existing SECURITY DEFINER and Auth leaked-password warnings still need a separate review.
- No live Customer accounts or coin ledger rows existed at verification time, so no existing wallet balances or customer records were changed. Browser testing remains pending.
- Added indexes for the new coin-ledger creator reference and payout-request payment-method / processor foreign keys. Re-ran Supabase performance advisors: these new foreign-key warnings no longer appear; remaining notices concern other pre-existing tables/policies and unused indexes.

- Added Customer Purchased Coin purchase workflow. Customers can view Admin-configured active UPI/Bank payment details, submit paid amount + requested Coins + UTR/transaction reference, and track Pending / Approved / Rejected requests. The purchase button stays disabled until an active payment destination is configured.
- Added Admin Purchased Coin Verification panel. Admin must independently match the UTR and exact amount against bank/UPI records, then enter the verified amount and approved Coin quantity. Approval is a single transaction: it locks the request, checks the amount, writes one Purchased Coin ledger credit with a unique request reference, and marks the request approved. Duplicate processing is rejected. Rejection requires an Admin reason.
- Purchase request table has RLS: Customers can create only their own Pending requests and read only their own history; they cannot update/delete or approve. Active Admin can view all requests and only the guarded Admin RPCs can approve/reject. Anon cannot read purchase requests or execute the Admin RPCs.
- Customer payment destinations are readable only by authenticated users and only when active; Admin retains separate insert/update/delete policies. Payment settings are not exposed to anonymous users.
- This is manual UPI/Bank verification, not an automated payment gateway. Customer-supplied UTR is not trusted by itself; Admin must confirm settlement in the bank/UPI account. No fixed ₹-to-Coin conversion rate was invented: Admin confirms the final Coin quantity when approving. No Coins are credited on request submission or screenshot upload.
- Added migrations `20261129174259_customer_coin_purchase_requests_and_manual_verification.sql` and `20261129174551_payment_settings_customer_read_policy_cleanup.sql`. Supabase migration history confirms both were applied.
- Static JavaScript syntax checks passed for the updated Customer Account and Admin HTML. Browser end-to-end payment submission and approval remain untested because a real Customer/Admin login and real payment reference are required.
- Added an index on the Admin verifier foreign key for coin purchase requests after the Supabase performance advisor identified it; the supporting migration is committed as `20261129174754_customer_coin_purchase_verified_by_index.sql`.
- At final verification time there were no active customer payment destinations configured in `payment_settings`. Customer purchase submission is intentionally disabled until Admin saves a valid UPI ID or bank destination in Admin → Settings; no payment details were invented or seeded.

- Expanded Admin → Website Settings → Payment Settings to configure both UPI and Bank Transfer (NEFT/IMPS). Admin can save UPI ID + optional QR path, or bank name, account holder, account number and IFSC; input validation prevents incomplete/invalid destinations. The settings page loads existing UPI and BANK rows and reports active methods.
- Customer payment requests already read active UPI/Bank destinations; this Admin form now configures the same `payment_settings` rows so the customer purchase button can become enabled after a valid destination is saved. Empty/invalid methods are saved inactive rather than displayed.
- Updated Admin HTML JavaScript syntax check passed; Customer Account syntax check also passed. Duplicate Admin element IDs check passed.
- Live Worker site was inspected and still serves the older deployed Admin Settings UI. The new UPI/Bank setup exists on the feature branch only; PR #6 remains unmerged and no deployment was performed.
- No real UPI ID, QR, bank account or IFSC was entered because those are private business payment details that only the owner can provide through the Admin Settings page.
- Cloudflare Preview build initially failed because wrangler.toml lacked the required [previews] block. Added an empty [previews] section (static assets remain top-level), matching current Cloudflare Workers Preview configuration guidance. The next Cloudflare Preview build completed successfully for commit ed5a5746fdf2612dfb7881b5b836703abb7424be.
- Preview URL: https://feature-customer-referral-portal-sk-digital-cyber-cafe.officelinepro-3.workers.dev/
- Read-only browser smoke test: homepage, Admin login route, Staff login route, Customer services route and Customer Account route all returned HTTP 200 / loaded with no obvious 404 or asset errors. Homepage customer login and service links are visible; Customer Account shows Purchased Coin purchase/history, referral and payout sections. Direct /staff.html redirects to /staff and is a Staff Login page.
- Admin sections are behind Admin authentication, so browser smoke test confirmed only the Admin login shell. No Admin login was attempted; referral/coin/purchase verification and UPI/Bank Settings after login remain untested in browser.
- Important test isolation note: the static preview frontend is configured with the same Supabase project as the app. Do not submit dummy registrations, payments, UTRs, payout details or test records on this Preview; authenticated end-to-end tests must use owner-approved real test data or a separate staging Supabase project.
- Current Supabase verification: purchase requests = 0; purchase ledger credits = 0; active customer payment destinations = 0. RLS is enabled; anon cannot read purchase requests or execute Admin approval; authenticated customers cannot update purchase requests. The Admin approval RPC is callable by authenticated role but checks active Admin inside the SECURITY DEFINER function.
- Supabase advisors still report pre-existing SECURITY DEFINER/RLS/performance warnings (including anonymous token-based application/tracking RPCs and disabled leaked-password protection) plus the isolated public.chat_test table with RLS and no policies. Do not remove token-based public application/tracking RPCs without redesigning the anonymous customer flow.
