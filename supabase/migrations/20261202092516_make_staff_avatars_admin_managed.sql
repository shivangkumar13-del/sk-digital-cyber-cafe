-- Staff profile photos are managed through the Admin-only Edge Function.
-- Remove direct client uploads and avoid a hard-coded Admin user UUID.
drop policy if exists "staff avatars delete own or admin" on storage.objects;
drop policy if exists "staff avatars read own or admin" on storage.objects;
drop policy if exists "staff avatars upload own" on storage.objects;

create policy "staff avatars read own or admin"
on storage.objects for select to authenticated
using (
  bucket_id = 'staff-avatars'
  and (
    (storage.foldername(name))[1] = (select auth.uid())::text
    or (select public.is_active_admin())
  )
);

create policy "staff avatars delete own or admin"
on storage.objects for delete to authenticated
using (
  bucket_id = 'staff-avatars'
  and (
    (storage.foldername(name))[1] = (select auth.uid())::text
    or (select public.is_active_admin())
  )
);
