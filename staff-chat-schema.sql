-- SK Digital Cyber Cafe: private Admin ↔ Staff messaging
-- Apply once in the Supabase SQL Editor. RLS is enabled and Data API grants are explicit.
create table if not exists public.staff_chat_messages (
  id uuid primary key default gen_random_uuid(),
  staff_user_id uuid not null references public.staff_profiles(user_id) on delete cascade,
  sender_user_id uuid not null references auth.users(id) on delete cascade,
  sender_role text not null check (sender_role in ('admin','staff')),
  message text not null check (char_length(trim(message)) between 1 and 4000),
  created_at timestamptz not null default now()
);
create index if not exists staff_chat_messages_staff_created_idx
  on public.staff_chat_messages (staff_user_id, created_at);
alter table public.staff_chat_messages enable row level security;
revoke all on table public.staff_chat_messages from anon;
grant select, insert on table public.staff_chat_messages to authenticated;
drop policy if exists "Admin and staff can read permitted staff chats" on public.staff_chat_messages;
create policy "Admin and staff can read permitted staff chats"
on public.staff_chat_messages for select to authenticated
using (
  exists (select 1 from public.admin_users au where au.user_id=(select auth.uid()) and au.active=true)
  or (staff_user_id=(select auth.uid()) and exists
      (select 1 from public.staff_profiles sp where sp.user_id=(select auth.uid()) and sp.active=true))
);
drop policy if exists "Admin and staff can send permitted staff chats" on public.staff_chat_messages;
create policy "Admin and staff can send permitted staff chats"
on public.staff_chat_messages for insert to authenticated
with check (
 sender_user_id=(select auth.uid()) and (
  (sender_role='admin' and exists (select 1 from public.admin_users au where au.user_id=(select auth.uid()) and au.active=true)
   and exists (select 1 from public.staff_profiles sp where sp.user_id=staff_user_id and sp.active=true))
  or
  (sender_role='staff' and staff_user_id=(select auth.uid())
   and exists (select 1 from public.staff_profiles sp where sp.user_id=(select auth.uid()) and sp.active=true))
 )
);
