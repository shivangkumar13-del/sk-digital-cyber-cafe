-- Only an active Admin can mark assigned work Completed.
-- Pending staff expenses must be reviewed before final approval and commission release.
begin;
create or replace function public.guard_admin_approval_of_work_completion()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
 if new.status='Completed' and old.status is distinct from 'Completed' then
  if not public.is_active_admin() then raise exception 'Only an active Admin can approve completed work'; end if;
  if exists(select 1 from public.staff_application_expenses e where e.assignment_id=new.id and e.status='Pending') then
   raise exception 'Review all pending staff expenses before approving final work';
  end if;
 end if;
 return new;
end; $$;
drop trigger if exists trg_guard_admin_approval_of_work_completion on public.work_assignments;
create trigger trg_guard_admin_approval_of_work_completion before update of status on public.work_assignments
for each row execute function public.guard_admin_approval_of_work_completion();
revoke all on function public.guard_admin_approval_of_work_completion() from public,anon,authenticated;
commit;
