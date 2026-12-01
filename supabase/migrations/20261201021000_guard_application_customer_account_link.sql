begin;
create or replace function public.guard_application_customer_account_link()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.customer_user_id is distinct from old.customer_user_id
     and not public.is_active_admin()
     and new.customer_user_id is distinct from auth.uid() then
    raise exception 'Only an active Admin can link an application to another Customer Account';
  end if;
  return new;
end;
$$;
drop trigger if exists trg_guard_application_customer_account_link on public.applications;
create trigger trg_guard_application_customer_account_link
before update of customer_user_id on public.applications
for each row execute function public.guard_application_customer_account_link();
revoke all on function public.guard_application_customer_account_link() from public,anon,authenticated;
commit;