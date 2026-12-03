-- Shared compact work inbox for Admin, Staff and Special Staff.
create table if not exists public.work_inbox_items (
  id uuid primary key default gen_random_uuid(),
  sender_user_id uuid not null references auth.users(id) on delete cascade,
  sender_role text not null check (sender_role in ('admin','staff','special_staff')),
  recipient_user_id uuid not null references auth.users(id) on delete cascade,
  recipient_role text not null check (recipient_role in ('admin','staff','special_staff')),
  customer_name text not null default '' check (char_length(customer_name) <= 120),
  customer_mobile text not null default '' check (char_length(customer_mobile) <= 20),
  subject text not null check (char_length(subject) between 2 and 160),
  details text not null default '' check (char_length(details) <= 2000),
  status text not null default 'New' check (status in ('New','Seen','In Progress','Completed','Rejected')),
  read_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint work_inbox_no_self_send check (sender_user_id <> recipient_user_id)
);
create index if not exists work_inbox_recipient_created_idx on public.work_inbox_items(recipient_user_id, created_at desc);
create index if not exists work_inbox_sender_created_idx on public.work_inbox_items(sender_user_id, created_at desc);
alter table public.work_inbox_items enable row level security;
revoke all on public.work_inbox_items from anon, public;
grant select, insert on public.work_inbox_items to authenticated;
grant update(status, read_at, updated_at) on public.work_inbox_items to authenticated;
drop policy if exists "Work inbox participants read" on public.work_inbox_items;
create policy "Work inbox participants read" on public.work_inbox_items for select to authenticated
using (sender_user_id = (select auth.uid()) or recipient_user_id = (select auth.uid()));
drop policy if exists "Active team can send work inbox items" on public.work_inbox_items;
create policy "Active team can send work inbox items" on public.work_inbox_items for insert to authenticated
with check (
 sender_user_id = (select auth.uid()) and sender_user_id <> recipient_user_id
 and ((sender_role='admin' and exists(select 1 from public.admin_users a where a.user_id=(select auth.uid()) and a.active=true))
   or (sender_role='staff' and exists(select 1 from public.staff_profiles s where s.user_id=(select auth.uid()) and s.active=true))
   or (sender_role='special_staff' and exists(select 1 from public.special_staff_profiles s where s.user_id=(select auth.uid()) and s.active=true)))
 and ((recipient_role='admin' and exists(select 1 from public.admin_users a where a.user_id=recipient_user_id and a.active=true))
   or (recipient_role='staff' and exists(select 1 from public.staff_profiles s where s.user_id=recipient_user_id and s.active=true))
   or (recipient_role='special_staff' and exists(select 1 from public.special_staff_profiles s where s.user_id=recipient_user_id and s.active=true)))
);
drop policy if exists "Work inbox recipient updates status" on public.work_inbox_items;
create policy "Work inbox recipient updates status" on public.work_inbox_items for update to authenticated
using (recipient_user_id=(select auth.uid())) with check (recipient_user_id=(select auth.uid()));
create or replace function public.work_inbox_recipients()
returns table(user_id uuid, display_name text, role text)
language plpgsql security definer set search_path=''
as $$
begin
 if not (exists(select 1 from public.admin_users a where a.user_id=auth.uid() and a.active=true)
  or exists(select 1 from public.staff_profiles s where s.user_id=auth.uid() and s.active=true)
  or exists(select 1 from public.special_staff_profiles s where s.user_id=auth.uid() and s.active=true))
 then raise exception 'Active team account required'; end if;
 return query
 select a.user_id,coalesce(a.display_name,'Admin'),'admin'::text from public.admin_users a where a.active=true and a.user_id<>auth.uid()
 union all
 select s.user_id,coalesce(s.staff_name,'Staff'),'staff'::text from public.staff_profiles s where s.active=true and s.user_id<>auth.uid()
 union all
 select s.user_id,s.full_name,'special_staff'::text from public.special_staff_profiles s where s.active=true and s.user_id<>auth.uid()
 order by 2;
end;
$$;
revoke all on function public.work_inbox_recipients() from public,anon;
grant execute on function public.work_inbox_recipients() to authenticated;
