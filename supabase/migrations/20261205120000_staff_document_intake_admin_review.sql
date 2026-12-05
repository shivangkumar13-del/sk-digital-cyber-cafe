begin;
grant update on public.staff_document_intake_links to authenticated;
drop policy if exists "admins review staff document intake links" on public.staff_document_intake_links;
create policy "admins review staff document intake links"
on public.staff_document_intake_links for update to authenticated
using (public.is_active_admin())
with check (public.is_active_admin());
commit;