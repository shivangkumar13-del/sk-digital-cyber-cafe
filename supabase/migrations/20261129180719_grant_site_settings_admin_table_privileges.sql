-- Allow authenticated requests to reach site_settings through the Data API.
-- The existing RLS policy "Master admin full access" remains the authorization gate.
-- No anon access is granted.
grant select, insert, update on table public.site_settings to authenticated;
