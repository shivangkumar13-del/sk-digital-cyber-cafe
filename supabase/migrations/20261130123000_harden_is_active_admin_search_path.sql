create or replace function public.is_active_admin()
returns boolean
language sql
security definer
set search_path = ''
as $function$
  select exists (
    select 1
    from public.admin_users
    where user_id = auth.uid()
      and active = true
  );
$function$;
