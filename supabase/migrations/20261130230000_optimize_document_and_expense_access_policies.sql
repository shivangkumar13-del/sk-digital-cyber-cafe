-- Reduce duplicate permissive policies and index expense application lookups.
begin;
drop policy if exists "Admin manage application document requirements" on public.application_required_documents;
create policy "Admin insert application document requirements" on public.application_required_documents for insert to authenticated with check (public.is_active_admin());
create policy "Admin update application document requirements" on public.application_required_documents for update to authenticated using (public.is_active_admin()) with check (public.is_active_admin());
create policy "Admin delete application document requirements" on public.application_required_documents for delete to authenticated using (public.is_active_admin());

drop policy if exists "Staff read own application expenses" on public.staff_application_expenses;
drop policy if exists "Admin read all application expenses" on public.staff_application_expenses;
create policy "Staff and Admin read application expenses" on public.staff_application_expenses for select to authenticated
 using (public.is_active_admin() or (staff_user_id=(select auth.uid()) and exists(select 1 from public.staff_profiles sp where sp.user_id=(select auth.uid()) and sp.active=true)));
create index if not exists staff_application_expenses_application_created on public.staff_application_expenses(application_id,created_at desc);
drop index if exists public.staff_application_expenses_staff_created;
drop index if exists public.staff_application_expenses_status_created;
commit;
