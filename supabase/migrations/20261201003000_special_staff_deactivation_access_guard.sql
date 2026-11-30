drop policy if exists "special staff applications owner or admin read" on public.special_staff_applications;
create policy "special staff applications owner or admin read" on public.special_staff_applications for select to authenticated
using (
  (special_staff_user_id=(select auth.uid()) and exists(select 1 from public.special_staff_profiles p where p.user_id=(select auth.uid()) and p.active=true))
  or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)
);
drop policy if exists "special staff submit own pending applications" on public.special_staff_applications;
create policy "special staff submit own pending applications" on public.special_staff_applications for update to authenticated
using (
  special_staff_user_id=(select auth.uid()) and status='Pending Documents'
  and source_type in ('self_application','pending_documents','staff_to_admin')
  and exists(select 1 from public.special_staff_profiles p where p.user_id=(select auth.uid()) and p.active=true)
)
with check (
  special_staff_user_id=(select auth.uid()) and status in ('Pending Documents','Submitted to Admin')
  and source_type in ('self_application','pending_documents','staff_to_admin')
  and exists(select 1 from public.special_staff_profiles p where p.user_id=(select auth.uid()) and p.active=true)
);
drop policy if exists "special staff read own application updates" on public.special_staff_application_updates;
create policy "special staff read own application updates" on public.special_staff_application_updates for select to authenticated
using (
  (exists(select 1 from public.special_staff_applications x join public.special_staff_profiles p on p.user_id=x.special_staff_user_id where x.id=application_id and x.special_staff_user_id=(select auth.uid()) and p.active=true))
  or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)
);
drop policy if exists "special staff read own docs or admin" on storage.objects;
create policy "special staff read own docs or admin" on storage.objects for select to authenticated
using (
 bucket_id='special-staff-documents' and (
   ((storage.foldername(name))[1]=(select auth.uid())::text and exists(select 1 from public.special_staff_profiles p where p.user_id=(select auth.uid()) and p.active=true))
   or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)
 )
);
