-- Allow signed-in users to reach the services table API for CRUD operations.
-- Row-level security remains enabled and the existing Master admin full access
-- policy (is_active_admin()) continues to restrict writes to active admins only.
grant select, insert, update, delete on table public.services to authenticated;
