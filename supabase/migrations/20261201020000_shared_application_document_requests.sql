begin;

alter table public.special_staff_applications
  add column if not exists customer_user_id uuid references auth.users(id) on delete set null;

create index if not exists special_staff_applications_customer_user_idx
  on public.special_staff_applications(customer_user_id, created_at desc)
  where customer_user_id is not null;

create table if not exists public.application_document_requests (
  id uuid primary key default gen_random_uuid(),
  application_id uuid references public.applications(id) on delete cascade,
  special_staff_application_id uuid references public.special_staff_applications(id) on delete cascade,
  customer_user_id uuid not null references auth.users(id) on delete cascade,
  requested_document text not null check (char_length(trim(requested_document)) between 2 and 120),
  request_note text not null default '' check (char_length(request_note) <= 1000),
  status text not null default 'Requested' check (status in ('Requested','Uploaded','Approved','Rejected','Closed')),
  requested_by uuid not null references auth.users(id),
  requested_by_role text not null check (requested_by_role in ('admin','staff','special_staff')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  latest_upload_at timestamptz,
  constraint application_document_requests_one_parent
    check ((application_id is not null)::int + (special_staff_application_id is not null)::int = 1)
);

create index if not exists application_document_requests_customer_created_idx on public.application_document_requests(customer_user_id, created_at desc);
create index if not exists application_document_requests_application_idx on public.application_document_requests(application_id, created_at desc) where application_id is not null;
create index if not exists application_document_requests_special_application_idx on public.application_document_requests(special_staff_application_id, created_at desc) where special_staff_application_id is not null;

create table if not exists public.application_document_request_uploads (
  id uuid primary key default gen_random_uuid(),
  request_id uuid not null references public.application_document_requests(id) on delete cascade,
  uploaded_by uuid not null references auth.users(id),
  file_name text not null check (char_length(trim(file_name)) between 1 and 180),
  file_path text not null unique,
  mime_type text not null check (mime_type in ('application/pdf','image/jpeg','image/png')),
  file_size bigint not null check (file_size > 0 and file_size <= 5242880),
  created_at timestamptz not null default now()
);
create index if not exists application_document_request_uploads_request_created_idx on public.application_document_request_uploads(request_id, created_at desc);

create or replace function public.guard_application_document_request_owner()
returns trigger language plpgsql security definer set search_path = '' as $$
declare linked_customer uuid;
begin
  if new.application_id is not null then
    select a.customer_user_id into linked_customer from public.applications a where a.id = new.application_id;
  else
    select a.customer_user_id into linked_customer from public.special_staff_applications a where a.id = new.special_staff_application_id;
  end if;
  if linked_customer is null or linked_customer is distinct from new.customer_user_id then
    raise exception 'Application must be linked to the selected Customer Account before requesting documents';
  end if;
  return new;
end;
$$;
drop trigger if exists trg_guard_application_document_request_owner on public.application_document_requests;
create trigger trg_guard_application_document_request_owner before insert or update of application_id, special_staff_application_id, customer_user_id on public.application_document_requests for each row execute function public.guard_application_document_request_owner();

create or replace function public.mark_document_request_uploaded()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  update public.application_document_requests set status='Uploaded', latest_upload_at=new.created_at, updated_at=now()
  where id=new.request_id and status not in ('Approved','Closed');
  return new;
end;
$$;
drop trigger if exists trg_mark_document_request_uploaded on public.application_document_request_uploads;
create trigger trg_mark_document_request_uploaded after insert on public.application_document_request_uploads for each row execute function public.mark_document_request_uploaded();

alter table public.application_document_requests enable row level security;
alter table public.application_document_request_uploads enable row level security;
grant select, insert, update on public.application_document_requests to authenticated;
grant select, insert on public.application_document_request_uploads to authenticated;

drop policy if exists "document requests read by linked participants" on public.application_document_requests;
create policy "document requests read by linked participants" on public.application_document_requests for select to authenticated using (
  customer_user_id=(select auth.uid())
  or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)
  or (application_id is not null and exists(select 1 from public.work_assignments wa join public.staff_profiles sp on sp.user_id=wa.staff_user_id and sp.active=true where wa.application_id=application_document_requests.application_id and wa.staff_user_id=(select auth.uid())))
  or (special_staff_application_id is not null and exists(select 1 from public.special_staff_applications sa join public.special_staff_profiles sp on sp.user_id=sa.special_staff_user_id and sp.active=true where sa.id=application_document_requests.special_staff_application_id and sa.special_staff_user_id=(select auth.uid())))
);
drop policy if exists "admin or assigned team create document requests" on public.application_document_requests;
create policy "admin or assigned team create document requests" on public.application_document_requests for insert to authenticated with check (
  requested_by=(select auth.uid()) and (
    (requested_by_role='admin' and exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true))
    or (requested_by_role='staff' and application_id is not null and exists(select 1 from public.work_assignments wa join public.staff_profiles sp on sp.user_id=wa.staff_user_id and sp.active=true where wa.application_id=application_document_requests.application_id and wa.staff_user_id=(select auth.uid())))
    or (requested_by_role='special_staff' and special_staff_application_id is not null and exists(select 1 from public.special_staff_applications sa join public.special_staff_profiles sp on sp.user_id=sa.special_staff_user_id and sp.active=true where sa.id=application_document_requests.special_staff_application_id and sa.special_staff_user_id=(select auth.uid())))
  )
);
drop policy if exists "admins manage document requests" on public.application_document_requests;
create policy "admins manage document requests" on public.application_document_requests for update to authenticated using (exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)) with check (exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true));

drop policy if exists "participants read request uploads" on public.application_document_request_uploads;
create policy "participants read request uploads" on public.application_document_request_uploads for select to authenticated using (exists(
  select 1 from public.application_document_requests r where r.id=application_document_request_uploads.request_id and (
    r.customer_user_id=(select auth.uid())
    or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)
    or (r.application_id is not null and exists(select 1 from public.work_assignments wa join public.staff_profiles sp on sp.user_id=wa.staff_user_id and sp.active=true where wa.application_id=r.application_id and wa.staff_user_id=(select auth.uid())))
    or (r.special_staff_application_id is not null and exists(select 1 from public.special_staff_applications sa join public.special_staff_profiles sp on sp.user_id=sa.special_staff_user_id and sp.active=true where sa.id=r.special_staff_application_id and sa.special_staff_user_id=(select auth.uid())))
  )
));
drop policy if exists "customer uploads own requested documents" on public.application_document_request_uploads;
create policy "customer uploads own requested documents" on public.application_document_request_uploads for insert to authenticated with check (
  uploaded_by=(select auth.uid()) and exists(select 1 from public.application_document_requests r where r.id=application_document_request_uploads.request_id and r.customer_user_id=(select auth.uid()) and r.status in ('Requested','Uploaded','Rejected') and split_part(application_document_request_uploads.file_path,'/',1)=r.id::text and split_part(application_document_request_uploads.file_path,'/',2)=(select auth.uid())::text)
);

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types) values('application-document-requests','application-document-requests',false,5242880,array['application/pdf','image/jpeg','image/png']) on conflict(id) do update set public=false,file_size_limit=5242880,allowed_mime_types=array['application/pdf','image/jpeg','image/png'];
drop policy if exists "document request files customer upload" on storage.objects;
create policy "document request files customer upload" on storage.objects for insert to authenticated with check (
  bucket_id='application-document-requests' and split_part(name,'/',2)=(select auth.uid())::text and exists(select 1 from public.application_document_requests r where r.id::text=split_part(name,'/',1) and r.customer_user_id=(select auth.uid()) and r.status in ('Requested','Uploaded','Rejected'))
);
drop policy if exists "document request files participant read" on storage.objects;
create policy "document request files participant read" on storage.objects for select to authenticated using (
  bucket_id='application-document-requests' and exists(select 1 from public.application_document_request_uploads u join public.application_document_requests r on r.id=u.request_id where u.file_path=storage.objects.name and (
    r.customer_user_id=(select auth.uid())
    or exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true)
    or (r.application_id is not null and exists(select 1 from public.work_assignments wa join public.staff_profiles sp on sp.user_id=wa.staff_user_id and sp.active=true where wa.application_id=r.application_id and wa.staff_user_id=(select auth.uid())))
    or (r.special_staff_application_id is not null and exists(select 1 from public.special_staff_applications sa join public.special_staff_profiles sp on sp.user_id=sa.special_staff_user_id and sp.active=true where sa.id=r.special_staff_application_id and sa.special_staff_user_id=(select auth.uid())))
  ))
);
drop policy if exists "customer reads linked special staff application" on public.special_staff_applications;
create policy "customer reads linked special staff application" on public.special_staff_applications for select to authenticated using (customer_user_id=(select auth.uid()));

revoke all on function public.guard_application_document_request_owner() from public,anon,authenticated;
revoke all on function public.mark_document_request_uploaded() from public,anon,authenticated;
commit;