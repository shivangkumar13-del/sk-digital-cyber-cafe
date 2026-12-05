begin;

-- Internal compensation and retained-platform allocations must never be
-- selectable through the customer-facing application fee snapshot REST API.
-- Customers retain column-level access only to the public receipt fields.
revoke all on public.application_fee_snapshots from anon, authenticated;
grant select (
  id,
  application_id,
  service_name,
  government_fee,
  platform_fee,
  total_fee,
  fee_settings_id,
  captured_at
) on public.application_fee_snapshots to authenticated;

-- Admin-only endpoint for the internal allocation fields. Do not return this
-- data to customers or staff; the Admin UI calls this RPC after its own login.
create or replace function public.admin_get_application_fee_snapshot(
  p_application_id uuid
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_result jsonb;
begin
  if not public.is_active_admin() then
    raise exception 'Only active Admin can view internal fee allocations';
  end if;
  if p_application_id is null then
    raise exception 'Application is required';
  end if;

  select pg_catalog.jsonb_build_object(
    'government_fee', s.government_fee,
    'platform_fee', s.platform_fee,
    'total_fee', s.total_fee,
    'staff_compensation', s.staff_compensation,
    'admin_work_income', s.admin_work_income,
    'platform_retained', s.platform_retained
  )
  into v_result
  from public.application_fee_snapshots s
  where s.application_id = p_application_id;

  if v_result is null then
    raise exception 'Application fee snapshot not found';
  end if;
  return v_result;
end;
$$;

revoke all on function public.admin_get_application_fee_snapshot(uuid) from public, anon;
grant execute on function public.admin_get_application_fee_snapshot(uuid) to authenticated;

commit;
