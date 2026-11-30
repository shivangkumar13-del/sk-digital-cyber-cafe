drop policy if exists "Staff can view customer profiles for assigned referral chats" on public.customer_profiles;
create policy "Staff can view customer profiles for assigned referral chats"
on public.customer_profiles for select to authenticated
using (
 exists (
  select 1
  from public.customer_chat_threads t
  join public.staff_profiles sp on sp.user_id=t.assigned_staff_id
  where t.created_customer_user_id=customer_profiles.user_id
    and t.assigned_staff_id=(select auth.uid())
    and sp.active=true
 )
);
