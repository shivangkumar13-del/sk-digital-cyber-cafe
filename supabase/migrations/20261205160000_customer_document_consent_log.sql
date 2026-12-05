begin;

-- Append-only record that a signed-in customer was shown the document-use notice
-- and explicitly accepted it before uploading or copying a document.
create table if not exists public.customer_document_consents (
  id uuid primary key default gen_random_uuid(),
  customer_user_id uuid not null references auth.users(id) on delete restrict,
  purpose text not null check (purpose in ('application_upload','document_locker_upload','copy_to_document_locker')),
  document_name text not null check (char_length(btrim(document_name)) between 1 and 180),
  notice_version text not null default '2026-12-05-v1',
  accepted_at timestamptz not null default now()
);

create index if not exists customer_document_consents_owner_time_idx
  on public.customer_document_consents(customer_user_id, accepted_at desc);

alter table public.customer_document_consents enable row level security;

drop policy if exists "Customers record own document consent" on public.customer_document_consents;
create policy "Customers record own document consent"
  on public.customer_document_consents for insert to authenticated
  with check (customer_user_id = (select auth.uid()));

drop policy if exists "Customers and admins read document consent" on public.customer_document_consents;
create policy "Customers and admins read document consent"
  on public.customer_document_consents for select to authenticated
  using (
    customer_user_id = (select auth.uid())
    or public.is_active_admin()
  );

revoke all on public.customer_document_consents from anon, authenticated;
grant select, insert on public.customer_document_consents to authenticated;

commit;