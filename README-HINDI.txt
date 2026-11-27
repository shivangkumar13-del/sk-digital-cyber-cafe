SK DIGITAL CYBER CAFE — SETUP NOTES

Files:
- index.html: customer portal + admin login UI
- config.js: paste Supabase Project URL, Publishable/anon key, and Admin email
- app.js: Supabase client, application submission, admin list/status/document download
- supabase-setup.sql: database, private storage bucket, and RLS policies

IMPORTANT SECURITY:
1. Never put a Supabase secret/service_role key in this website.
2. In supabase-setup.sql replace ADMIN_EMAIL in all 3 places with your exact admin email before running SQL.
3. Run SQL in Supabase Dashboard > SQL Editor.
4. Create the admin user in Supabase Dashboard > Authentication > Users > Add user. Use your own password; do not share it.
5. In config.js replace:
   SUPABASE_URL with your project URL
   SUPABASE_ANON_KEY with your publishable key (or legacy anon key)
   ADMIN_EMAIL with the same admin email
6. Upload index.html, config.js, app.js as the static site files to Cloudflare Pages/Workers static assets and deploy.
7. Test with dummy data first. Customer tracking is intentionally not enabled in this starter.
8. Public anonymous submission/upload is rate-limited only by basic validation and file size/type. For a public production portal, add CAPTCHA/rate limiting and review storage abuse controls before accepting real customer documents.

The frontend must be served over HTTPS. Keep the storage bucket private.
