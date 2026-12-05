begin;

create table if not exists public.application_fee_adjustment_audit (
  id bigint generated always as identity primary key,
  application_id uuid not null references public.applications(id) on delete restrict,
  old_values jsonb not null,
  new_values jsonb not null,
  actor_user_id uuid not null references auth.users(id),
  reason text not null check (char_length(btrim(reason)) between 3 and 500),
  created_at timestamptz not null default now()
);
alter table public.application_fee_adjustment_audit enable row level security;
drop policy if exists "Admins read application fee adjustment audit" on public.application_fee_adjustment_audit;
create policy "Admins read application fee adjustment audit"
  on public.application_fee_adjustment_audit for select to authenticated
  using (public.is_active_admin());
revoke all on public.application_fee_adjustment_audit from anon, authenticated;
grant select on public.application_fee_adjustment_audit to authenticated;

create or replace function public.admin_set_application_fee_override(
  p_application_id uuid,
  p_government_fee numeric,
  p_platform_fee numeric,
  p_staff_compensation numeric,
  p_admin_work_income numeric,
  p_platform_retained numeric,
  p_reason text
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_old public.application_fee_snapshots%rowtype;
  v_new_total numeric(12,2);
  v_new_values jsonb;
begin
  if not public.is_active_admin() then
    raise exception 'Only active Admin can set an application-specific fee';
  end if;
  if p_application_id is null then raise exception 'Application is required'; end if;
  if p_government_fee is null or p_platform_fee is null or p_staff_compensation is null or p_admin_work_income is null or p_platform_retained is null
     or least(p_government_fee,p_platform_fee,p_staff_compensation,p_admin_work_income,p_platform_retained) < 0 then
    raise exception 'Fee values cannot be negative';
  end if;
  if p_staff_compensation + p_admin_work_income + p_platform_retained > p_platform_fee then
    raise exception 'Internal allocations cannot exceed Platform Fee';
  end if;
  if nullif(btrim(coalesce(p_reason,'')),'') is null or char_length(btrim(p_reason)) > 500 then
    raise exception 'Adjustment reason is required (maximum 500 characters)';
  end if;

  select * into v_old
  from public.application_fee_snapshots
  where application_id=p_application_id
  for update;
  if not found then raise exception 'Application fee snapshot not found'; end if;

  if exists (
    select 1 from public.application_fee_payments
    where application_id=p_application_id
  ) then
    raise exception 'Receipt/payment already recorded; fee is locked. Use a separate audited adjustment process.';
  end if;

  v_new_total := p_government_fee + p_platform_fee;
  v_new_values := jsonb_build_object(
    'government_fee',p_government_fee,
    'platform_fee',p_platform_fee,
    'total_fee',v_new_total,
    'staff_compensation',p_staff_compensation,
    'admin_work_income',p_admin_work_income,
    'platform_retained',p_platform_retained
  );

  update public.application_fee_snapshots
  set government_fee=p_government_fee,
      platform_fee=p_platform_fee,
      staff_compensation=p_staff_compensation,
      admin_work_income=p_admin_work_income,
      platform_retained=p_platform_retained,
      fee_settings_id=null
  where application_id=p_application_id;

  insert into public.application_fee_adjustment_audit(
    application_id,old_values,new_values,actor_user_id,reason
  ) values (
    p_application_id,
    jsonb_build_object(
      'government_fee',v_old.government_fee,
      'platform_fee',v_old.platform_fee,
      'total_fee',v_old.total_fee,
      'staff_compensation',v_old.staff_compensation,
      'admin_work_income',v_old.admin_work_income,
      'platform_retained',v_old.platform_retained
    ),
    v_new_values,auth.uid(),btrim(p_reason)
  );

  update public.staff_fee_payables
  set amount=p_staff_compensation
  where application_id=p_application_id and status='pending';

  return jsonb_build_object('success',true,'total_fee',v_new_total);
end;
$$;

revoke all on function public.admin_set_application_fee_override(uuid,numeric,numeric,numeric,numeric,numeric,text) from public,anon;
grant execute on function public.admin_set_application_fee_override(uuid,numeric,numeric,numeric,numeric,numeric,text) to authenticated;

commit;