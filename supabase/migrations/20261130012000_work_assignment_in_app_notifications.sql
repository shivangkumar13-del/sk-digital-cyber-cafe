create table if not exists public.user_notifications (
  id uuid primary key default gen_random_uuid(),
  recipient_user_id uuid not null references auth.users(id) on delete cascade,
  title text not null check (char_length(title) between 1 and 160),
  body text not null default '' check (char_length(body) <= 1000),
  notification_type text not null default 'info',
  related_assignment_id uuid references public.work_assignments(id) on delete cascade,
  read_at timestamptz,
  created_at timestamptz not null default now()
);
alter table public.user_notifications enable row level security;
revoke all on public.user_notifications from anon;
grant select, update(read_at) on public.user_notifications to authenticated;
drop policy if exists "Users read own notifications" on public.user_notifications;
create policy "Users read own notifications" on public.user_notifications for select to authenticated using (recipient_user_id = (select auth.uid()));
drop policy if exists "Users mark own notifications read" on public.user_notifications;
create policy "Users mark own notifications read" on public.user_notifications for update to authenticated using (recipient_user_id = (select auth.uid())) with check (recipient_user_id = (select auth.uid()));
create index if not exists user_notifications_recipient_created_idx on public.user_notifications(recipient_user_id, created_at desc);
create or replace function public.notify_work_assignment_changes()
returns trigger language plpgsql security definer set search_path = ''
as $$
declare v_application_number text;
begin
  select a.application_number into v_application_number from public.applications a where a.id = new.application_id;
  if tg_op = 'INSERT' or new.staff_user_id is distinct from old.staff_user_id then
    insert into public.user_notifications(recipient_user_id,title,body,notification_type,related_assignment_id)
    values(new.staff_user_id,'नया काम Assign हुआ','आवेदन ' || coalesce(v_application_number,new.application_id::text) || ' के लिए Admin ने काम Assign किया है।','assignment',new.id);
  elsif new.status is distinct from old.status and auth.uid() is not null and auth.uid() = old.staff_user_id then
    insert into public.user_notifications(recipient_user_id,title,body,notification_type,related_assignment_id)
    values(coalesce(new.assigned_by,'5087da7c-bc55-428b-8b95-eae51cb7a360'::uuid),'Staff ने काम की स्थिति अपडेट की','आवेदन ' || coalesce(v_application_number,new.application_id::text) || ' की नई स्थिति: ' || coalesce(new.status,'-') || case when coalesce(new.staff_notes,'') <> '' then '. नोट: ' || left(new.staff_notes,700) else '' end,'status_update',new.id);
  end if;
  return new;
end;
$$;
drop trigger if exists work_assignment_notify_changes on public.work_assignments;
create trigger work_assignment_notify_changes after insert or update of staff_user_id,status on public.work_assignments for each row execute function public.notify_work_assignment_changes();
revoke all on function public.notify_work_assignment_changes() from public,anon,authenticated;
