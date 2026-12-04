# Android app parity with the live website

Source of truth: website files on `main`; implementation target: `sk-digital-3.0-phase1`.
Production website and `main` are not modified by this work.

## Customer dashboard
- [ ] Login/account creation and ID request
- [ ] Family profiles
- [ ] Staff chat and chat refresh/send
- [ ] Applications: new application, old application linking, application history, status tracking
- [ ] Scheme/service discovery and searchable scheme list
- [ ] Required-document checklist before submit; upload PDF/photo/camera for every required item
- [ ] Secure document locker (upload/open/delete)
- [ ] Final documents and refresh
- [ ] Re-requested documents
- [ ] New service/work request
- [ ] Complaint centre
- [ ] Wallet, coin balance and transactions
- [ ] Notifications and profile
- [ ] Print/save application record

## Staff dashboard
- [ ] Assigned customer applications and task status
- [ ] Guest/customer requests
- [ ] Customer ID creation and WhatsApp handoff
- [ ] Customer list and own-created IDs
- [ ] Customer password reset
- [ ] Customer support inbox and replies
- [ ] Admin direct chat and notifications
- [ ] Final document upload
- [ ] Work inbox: receive/send, acknowledge, start, complete, reject
- [ ] Work/application reports and printable receipts
- [ ] Profile and photo

## Special Staff dashboard
- [ ] Overview and work summary
- [ ] New Shram card application
- [ ] Shram card renewal
- [ ] Labour scheme application
- [ ] Shram card correction/document update
- [ ] Application list and customer document viewing
- [ ] Save pending / submit to Admin
- [ ] Document requests and reminders
- [ ] Work inbox
- [ ] Profile and password

## Admin dashboard
- [ ] Control room and reports
- [ ] Applications: all/pending/done/rejected and detail
- [ ] Digital customer/work register, CSV/Excel export, print/PDF
- [ ] Team tasks, assignment, reassignment, history
- [ ] Team login creation, directory, activate/deactivate, reset password, profile photos
- [ ] Customer management and Customer ID approval
- [ ] Application documents and combined application/document PDF
- [ ] Services management
- [ ] Homepage slider and public scheme management
- [ ] Homepage notice/announcement
- [ ] Service Desk management and Shram applications/assignments
- [ ] Staff scheme proposal review
- [ ] Customer chat inbox and team chat
- [ ] Website/general settings and service fee
- [ ] Admin activity log
- [ ] Website health monitor
- [ ] Live visitors/login monitor
- [ ] App installation monitor
- [ ] Work/complaint requests

## Implementation rules
- Native Jetpack Compose screens; no WebView-only shortcut.
- Reuse the existing Supabase project and authenticated role-specific access.
- Never expose service-role credentials in the app.
- Do not silently grant permissions: Admin-only operations remain Admin-only.
- A visible action is not complete until its backend operation, loading/error/empty states and refresh are implemented.
- Do not ship a release until the Android build succeeds and each role's critical flows are tested.
