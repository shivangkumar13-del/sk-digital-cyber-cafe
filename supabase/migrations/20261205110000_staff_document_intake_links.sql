begin;

create table if not exists public.staff_document_intake_links (
  id uuid primary key default gen_random_uuid(),
  application_id uuid not null references public.applications(id) on delete cascade,
  assignment_id uuid not null references public.work_assignments(id) on delete cascade,
  staff_user_id uuid not null references public.staff_profiles(user_id) on delete restrict,
  token_hash text not null unique check (token_hash ~ '^[0-9a-f]{64}$'),
  requested_documents jsonb not null check (jsonb_typeof(requested_documents)='array' and jsonb_array_length(requested_documents) between 1 and 30),
  status text not null default 'Awaiting Documents'
    check (status in ('Awaiting Documents','Documents Received','Submitted for Review','Returned for Correction','Approved','Closed','Expired')),
  expires_at timestamptz not null,
  submitted_at timestamptz,
  reviewed_at timestamptz,
  reviewed_by uuid references auth.users(id),
  admin_note text not null default '' check (char_length(admin_note)<=1000),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists staff_document_intake_staff_created_idx
  on public.staff_document_intake_links(staff_user_id,created_at desc);
create index if not exists staff_document_intake_application_idx
  on public.staff_document_intake_links(application_id,created_at desc);
create index if not exists staff_document_intake_expiry_idx
  on public.staff_document_intake_links(expires_at)
  where status in ('Awaiting Documents','Documents Received','Returned for Correction');

alter table public.staff_document_intake_links enable row level security;
revoke all on public.staff_document_intake_links from anon, authenticated;
grant select on public.staff_document_intake_links to authenticated;

drop policy if exists "staff and admins read document intake links" on public.staff_document_intake_links;
create policy "staff and admins read document intake links"
on public.staff_document_intake_links for select to authenticated
using (
  (staff_user_id=(select auth.uid()) and exists(
    select 1 from public.staff_profiles sp
    where sp.user_id=(select auth.uid()) and sp.active=true
  ))
  or public.is_active_admin()
);

commit;
