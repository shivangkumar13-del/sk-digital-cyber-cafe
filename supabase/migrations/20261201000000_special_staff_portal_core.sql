create table if not exists public.special_staff_profiles (
 user_id uuid primary key references auth.users(id) on delete cascade,
 special_staff_code text not null unique,
 full_name text not null,
 mobile text not null,
 active boolean not null default true,
 created_at timestamptz not null default now(),
 created_by uuid references auth.users(id)
);
create index if not exists special_staff_profiles_mobile_idx on public.special_staff_profiles(mobile);
create table if not exists public.special_staff_applications (
 id uuid primary key default gen_random_uuid(),
 special_staff_user_id uuid not null references public.special_staff_profiles(user_id) on delete cascade,
 source_type text not null check (source_type in ('self_application','pending_documents','staff_to_admin','admin_assigned')),
 service_category text not null default 'general',
 applicant_name text not null,
 applicant_mobile text not null,
 applicant_address text not null default '',
 scheme_name text not null,
 applicant_details jsonb not null default '{}'::jsonb,
 staff_note text not null default '',
 status text not null default 'Pending Documents',
 created_at timestamptz not null default now(),
 submitted_at timestamptz,
 started_at timestamptz,
 completed_at timestamptz,
 renewal_due_at timestamptz,
 updated_at timestamptz not null default now(),
 assigned_by uuid references auth.users(id),
 constraint special_staff_applicant_name_check check (char_length(trim(applicant_name)) between 2 and 120),
 constraint special_staff_applicant_mobile_check check (applicant_mobile ~ '^[0-9+() -]{7,20}$'),
 constraint special_staff_scheme_name_check check (char_length(trim(scheme_name)) between 2 and 180)
);
create index if not exists special_staff_applications_owner_created_idx on public.special_staff_applications(special_staff_user_id, created_at desc);
create index if not exists special_staff_applications_renewal_idx on public.special_staff_applications(special_staff_user_id, renewal_due_at) where renewal_due_at is not null;
create table if not exists public.special_staff_application_updates (
 id uuid primary key default gen_random_uuid(),
 application_id uuid not null references public.special_staff_applications(id) on delete cascade,
 message text not null,
 status text,
 created_by uuid not null references auth.users(id),
 created_at timestamptz not null default now()
);
create index if not exists special_staff_updates_application_idx on public.special_staff_application_updates(application_id, created_at);
alter table public.special_staff_profiles enable row level security;
alter table public.special_staff_applications enable row level security;
alter table public.special_staff_application_updates enable row level security;
grant select on public.special_staff_profiles to authenticated;
grant select, insert, update on public.special_staff_applications to authenticated;
grant select, insert on public.special_staff_application_updates to authenticated;
drop policy if exists "special staff profile own or admin read" on public.special_staff_profiles;
create policy "special staff profile own or admin read" on public.special_staff_profiles for select to authenticated using (user_id=(select auth.uid()) or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true));
drop policy if exists "special staff applications owner or admin read" on public.special_staff_applications;
create policy "special staff applications owner or admin read" on public.special_staff_applications for select to authenticated using (special_staff_user_id=(select auth.uid()) or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true));
drop policy if exists "special staff create own applications" on public.special_staff_applications;
create policy "special staff create own applications" on public.special_staff_applications for insert to authenticated with check (special_staff_user_id=(select auth.uid()) and source_type in ('self_application','pending_documents','staff_to_admin') and status in ('Pending Documents','Submitted to Admin') and exists(select 1 from public.special_staff_profiles p where p.user_id=(select auth.uid()) and p.active=true));
drop policy if exists "special staff submit own pending applications" on public.special_staff_applications;
create policy "special staff submit own pending applications" on public.special_staff_applications for update to authenticated using (special_staff_user_id=(select auth.uid()) and status='Pending Documents' and source_type in ('self_application','pending_documents','staff_to_admin')) with check (special_staff_user_id=(select auth.uid()) and status in ('Pending Documents','Submitted to Admin') and source_type in ('self_application','pending_documents','staff_to_admin'));
drop policy if exists "admin manage special staff applications" on public.special_staff_applications;
create policy "admin manage special staff applications" on public.special_staff_applications for all to authenticated using (exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)) with check (exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true));
drop policy if exists "special staff read own application updates" on public.special_staff_application_updates;
create policy "special staff read own application updates" on public.special_staff_application_updates for select to authenticated using (exists(select 1 from public.special_staff_applications x where x.id=application_id and x.special_staff_user_id=(select auth.uid())) or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true));
drop policy if exists "admin create application updates" on public.special_staff_application_updates;
create policy "admin create application updates" on public.special_staff_application_updates for insert to authenticated with check (exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true));
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types) values('special-staff-documents','special-staff-documents',false,15728640,array['image/jpeg','image/png','image/webp','application/pdf']) on conflict(id) do update set public=false,file_size_limit=15728640,allowed_mime_types=array['image/jpeg','image/png','image/webp','application/pdf'];
drop policy if exists "special staff upload own documents" on storage.objects;
create policy "special staff upload own documents" on storage.objects for insert to authenticated with check(bucket_id='special-staff-documents' and (storage.foldername(name))[1]=(select auth.uid())::text and exists(select 1 from public.special_staff_profiles p where p.user_id=(select auth.uid()) and p.active=true));
drop policy if exists "special staff read own docs or admin" on storage.objects;
create policy "special staff read own docs or admin" on storage.objects for select to authenticated using(bucket_id='special-staff-documents' and ((storage.foldername(name))[1]=(select auth.uid())::text or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)));
drop policy if exists "admin delete special staff documents" on storage.objects;
create policy "admin delete special staff documents" on storage.objects for delete to authenticated using(bucket_id='special-staff-documents' and exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true));