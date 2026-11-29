-- Enforce that DELETE is restricted to active admins even when another
-- permissive ALL policy also applies to staff.
drop policy if exists "Only active admins can delete applications" on public.applications;
create policy "Only active admins can delete applications"
on public.applications
as restrictive
for delete
to authenticated
using (public.is_active_admin());
