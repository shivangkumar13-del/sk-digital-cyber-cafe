-- A previous FOR ALL policy also allowed active staff to DELETE their own
-- applications. Keep staff read/create/update access, but reserve DELETE for admins.
drop policy if exists "Staff own applications" on public.applications;
drop policy if exists "Staff view own applications" on public.applications;
drop policy if exists "Staff insert own applications" on public.applications;
drop policy if exists "Staff update own applications" on public.applications;
drop policy if exists "Active admins can insert applications" on public.applications;

create policy "Staff view own applications"
on public.applications
for select to authenticated
using (
  staff_user_id = (select auth.uid())
  and exists (
    select 1 from public.staff_profiles sp
    where sp.user_id = (select auth.uid()) and sp.active = true
  )
);

create policy "Staff insert own applications"
on public.applications
for insert to authenticated
with check (
  staff_user_id = (select auth.uid())
  and exists (
    select 1 from public.staff_profiles sp
    where sp.user_id = (select auth.uid()) and sp.active = true
  )
);

create policy "Staff update own applications"
on public.applications
for update to authenticated
using (
  staff_user_id = (select auth.uid())
  and exists (
    select 1 from public.staff_profiles sp
    where sp.user_id = (select auth.uid()) and sp.active = true
  )
)
with check (
  staff_user_id = (select auth.uid())
  and exists (
    select 1 from public.staff_profiles sp
    where sp.user_id = (select auth.uid()) and sp.active = true
  )
);

create policy "Active admins can insert applications"
on public.applications
for insert to authenticated
with check (public.is_active_admin());
