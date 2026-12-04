begin;

create table if not exists public.special_staff_application_documents (
  id uuid primary key default gen_random_uuid(),
  application_id uuid not null references public.special_staff_applications(id) on delete cascade,
  uploaded_by uuid not null references auth.users(id) on delete cascade,
  file_name text not null check (char_length(trim(file_name)) between 1 and 180),
  file_path text not null unique,
  mime_type text not null check (mime_type in ('application/pdf','image/jpeg','image/png','image/webp')),
  file_size bigint not null check (file_size > 0 and file_size <= 15728640),
  document_type text not null default 'Applicant Document' check (char_length(trim(document_type)) between 2 and 80),
  created_at timestamptz not null default now()
);

create index if not exists special_staff_application_documents_application_idx
  on public.special_staff_application_documents(application_id, created_at desc);

alter table public.special_staff_application_documents enable row level security;
grant select, insert on public.special_staff_application_documents to authenticated;

drop policy if exists "special staff and admin read application documents" on public.special_staff_application_documents;
create policy "special staff and admin read application documents"
on public.special_staff_application_documents for select to authenticated
using (
  exists (
    select 1 from public.special_staff_applications sa
    where sa.id = application_id
      and (
        (sa.special_staff_user_id = (select auth.uid()) and exists (
          select 1 from public.special_staff_profiles p
          where p.user_id = (select auth.uid()) and p.active = true
        ))
        or exists (
          select 1 from public.admin_users a
          where a.user_id = (select auth.uid()) and a.active = true
        )
      )
  )
);

drop policy if exists "special staff upload own application documents" on public.special_staff_application_documents;
create policy "special staff upload own application documents"
on public.special_staff_application_documents for insert to authenticated
with check (
  uploaded_by = (select auth.uid())
  and split_part(file_path, '/', 1) = (select auth.uid())::text
  and split_part(file_path, '/', 2) = application_id::text
  and exists (
    select 1 from public.special_staff_applications sa
    join public.special_staff_profiles p on p.user_id = sa.special_staff_user_id and p.active = true
    where sa.id = application_id
      and sa.special_staff_user_id = (select auth.uid())
      and sa.status = 'Pending Documents'
  )
);

commit;