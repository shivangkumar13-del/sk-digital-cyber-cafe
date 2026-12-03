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

-- Keep formal application assignments visible in the same Inbox while retaining their existing detail screens.
alter table public.work_inbox_items add column if not exists related_type text;
alter table public.work_inbox_items add column if not exists related_id uuid;
create unique index if not exists work_inbox_related_unique on public.work_inbox_items(related_type,related_id) where related_type is not null and related_id is not null;
create or replace function public.sync_work_inbox_from_existing_work()
returns trigger language plpgsql security definer set search_path=''
as $$
declare v_name text; v_mobile text; v_service text; v_number text; v_admin uuid;
begin
 if tg_table_name='work_assignments' then
   select a.applicant_name,a.mobile,a.service,a.application_number::text into v_name,v_mobile,v_service,v_number from public.applications a where a.id=new.application_id;
   insert into public.work_inbox_items(sender_user_id,sender_role,recipient_user_id,recipient_role,customer_name,customer_mobile,subject,details,related_type,related_id)
   values(new.assigned_by,'admin',new.staff_user_id,'staff',coalesce(v_name,''),coalesce(v_mobile,''),coalesce(v_number,'आवेदन')||' · '||coalesce(v_service,'नया काम'),coalesce(new.instructions,'Admin ने आपके लिए आवेदन Assign किया है।'),'work_assignment',new.id)
   on conflict (related_type,related_id) where related_type is not null and related_id is not null
   do update set sender_user_id=excluded.sender_user_id,recipient_user_id=excluded.recipient_user_id,customer_name=excluded.customer_name,customer_mobile=excluded.customer_mobile,subject=excluded.subject,details=excluded.details,updated_at=now();
 elsif tg_table_name='special_staff_applications' then
   if new.source_type='admin_assigned' and new.assigned_by is not null then
     insert into public.work_inbox_items(sender_user_id,sender_role,recipient_user_id,recipient_role,customer_name,customer_mobile,subject,details,related_type,related_id)
     values(new.assigned_by,'admin',new.special_staff_user_id,'special_staff',new.applicant_name,new.applicant_mobile,new.scheme_name,coalesce(new.staff_note,'Admin ने आपके लिए काम Assign किया है।'),'special_staff_application',new.id)
     on conflict (related_type,related_id) where related_type is not null and related_id is not null
     do update set sender_user_id=excluded.sender_user_id,recipient_user_id=excluded.recipient_user_id,customer_name=excluded.customer_name,customer_mobile=excluded.customer_mobile,subject=excluded.subject,details=excluded.details,updated_at=now();
   elsif new.source_type='staff_to_admin' and new.status='Submitted to Admin' then
     select a.user_id into v_admin from public.admin_users a where a.active=true order by a.created_at asc limit 1;
     if v_admin is not null then
       insert into public.work_inbox_items(sender_user_id,sender_role,recipient_user_id,recipient_role,customer_name,customer_mobile,subject,details,related_type,related_id)
       values(new.special_staff_user_id,'special_staff',v_admin,'admin',new.applicant_name,new.applicant_mobile,new.scheme_name,coalesce(new.staff_note,'Special Staff ने काम Admin को भेजा है।'),'special_staff_application',new.id)
       on conflict (related_type,related_id) where related_type is not null and related_id is not null
       do update set recipient_user_id=excluded.recipient_user_id,customer_name=excluded.customer_name,customer_mobile=excluded.customer_mobile,subject=excluded.subject,details=excluded.details,updated_at=now();
     end if;
   end if;
 end if;
 return new;
end;
$$;
drop trigger if exists work_assignments_sync_inbox on public.work_assignments;
create trigger work_assignments_sync_inbox after insert or update of staff_user_id,instructions on public.work_assignments for each row execute function public.sync_work_inbox_from_existing_work();
drop trigger if exists special_staff_applications_sync_inbox on public.special_staff_applications;
create trigger special_staff_applications_sync_inbox after insert or update of status,source_type,assigned_by on public.special_staff_applications for each row execute function public.sync_work_inbox_from_existing_work();
revoke all on function public.sync_work_inbox_from_existing_work() from public,anon,authenticated;
insert into public.work_inbox_items(sender_user_id,sender_role,recipient_user_id,recipient_role,customer_name,customer_mobile,subject,details,related_type,related_id)
select w.assigned_by,'admin',w.staff_user_id,'staff',coalesce(a.applicant_name,''),coalesce(a.mobile,''),coalesce(a.application_number::text,'आवेदन')||' · '||coalesce(a.service,'नया काम'),coalesce(w.instructions,'Admin ने आपके लिए आवेदन Assign किया है।'),'work_assignment',w.id
from public.work_assignments w left join public.applications a on a.id=w.application_id
on conflict (related_type,related_id) where related_type is not null and related_id is not null do nothing;
insert into public.work_inbox_items(sender_user_id,sender_role,recipient_user_id,recipient_role,customer_name,customer_mobile,subject,details,related_type,related_id)
select s.special_staff_user_id,'special_staff',adm.user_id,'admin',s.applicant_name,s.applicant_mobile,s.scheme_name,coalesce(s.staff_note,'Special Staff ने काम Admin को भेजा है।'),'special_staff_application',s.id
from public.special_staff_applications s cross join lateral (select a.user_id from public.admin_users a where a.active=true order by a.created_at asc limit 1) adm
where s.source_type='staff_to_admin' and s.status='Submitted to Admin'
on conflict (related_type,related_id) where related_type is not null and related_id is not null do nothing;
