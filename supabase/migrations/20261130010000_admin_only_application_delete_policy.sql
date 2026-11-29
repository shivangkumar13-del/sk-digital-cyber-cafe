-- Allow application deletion only for authenticated active administrators.
-- Child application_documents and work_assignments rows cascade as already defined;
-- customer locker and referral references are retained with their source ID nulled.
drop policy if exists "Active admins can delete applications" on public.applications;
create policy "Active admins can delete applications"
on public.applications
for delete
to authenticated
using (public.is_active_admin());
