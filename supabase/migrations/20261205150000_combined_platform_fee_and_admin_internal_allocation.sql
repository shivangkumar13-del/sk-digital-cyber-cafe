begin;

-- Additive-only fee foundation. This migration is for the isolated upgrade branch;
-- do not apply to production until the full UI/API integration is reviewed.

create table if not exists public.service_fee_settings (
  id uuid primary key default gen_random_uuid(),
  service_name text not null,
  government_fee numeric(12,2) not null default 0 check (government_fee >= 0),
  platform_fee numeric(12,2) not null default 0 check (platform_fee >= 0),
  staff_compensation numeric(12,2) not null default 0 check (staff_compensation >= 0),
  admin_work_income numeric(12,2) not null default 0 check (admin_work_income >= 0),
  platform_retained numeric(12,2) not null default 0 check (platform_retained >= 0),
  effective_from timestamptz not null default now(),
  effective_to timestamptz,
  created_by uuid references auth.users(id),
  updated_by uuid references auth.users(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint service_fee_settings_effective_range check (effective_to is null or effective_to > effective_from),
  constraint service_fee_settings_internal_split_lte_platform check (
    staff_compensation + admin_work_income + platform_retained <= platform_fee
  )
);

create index if not exists service_fee_settings_service_effective_idx
  on public.service_fee_settings(service_name, effective_from desc);

create unique index if not exists service_fee_settings_one_active_per_service_idx
  on public.service_fee_settings(lower(service_name))
  where effective_to is null;

create table if not exists public.application_fee_snapshots (
  id uuid primary key default gen_random_uuid(),
  application_id uuid not null references public.applications(id) on delete restrict,
  service_name text not null,
  government_fee numeric(12,2) not null default 0 check (government_fee >= 0),
  platform_fee numeric(12,2) not null default 0 check (platform_fee >= 0),
  total_fee numeric(12,2) generated always as (government_fee + platform_fee) stored,
  staff_compensation numeric(12,2) not null default 0 check (staff_compensation >= 0),
  admin_work_income numeric(12,2) not null default 0 check (admin_work_income >= 0),
  platform_retained numeric(12,2) not null default 0 check (platform_retained >= 0),
  fee_settings_id uuid references public.service_fee_settings(id) on delete set null,
  captured_at timestamptz not null default now(),
  constraint application_fee_snapshot_internal_split_lte_platform check (
    staff_compensation + admin_work_income + platform_retained <= platform_fee
  ),
  constraint application_fee_snapshot_one_per_application unique(application_id)
);

create table if not exists public.staff_fee_payables (
  id uuid primary key default gen_random_uuid(),
  application_id uuid not null references public.applications(id) on delete restrict,
  assignment_id uuid not null references public.work_assignments(id) on delete restrict,
  staff_user_id uuid not null references auth.users(id) on delete restrict,
  amount numeric(12,2) not null check (amount >= 0),
  status text not null default 'pending' check (status in ('pending','approved','paid','cancelled')),
  approved_by uuid references auth.users(id),
  approved_at timestamptz,
  paid_at timestamptz,
  created_at timestamptz not null default now(),
  unique(assignment_id)
);

create table if not exists public.admin_fee_audit_logs (
  id bigint generated always as identity primary key,
  fee_setting_id uuid,
  service_name text not null,
  action text not null check (action in ('insert','update')),
  old_values jsonb,
  new_values jsonb not null,
  actor_user_id uuid references auth.users(id),
  created_at timestamptz not null default now()
);

alter table public.service_fee_settings enable row level security;
alter table public.application_fee_snapshots enable row level security;
alter table public.staff_fee_payables enable row level security;
alter table public.admin_fee_audit_logs enable row level security;

drop policy if exists "Admins manage service fee settings" on public.service_fee_settings;
create policy "Admins manage service fee settings"
  on public.service_fee_settings for all to authenticated
  using (public.is_active_admin())
  with check (public.is_active_admin());

drop policy if exists "Customers and admins read application fee receipt" on public.application_fee_snapshots;
create policy "Customers and admins read application fee receipt"
  on public.application_fee_snapshots for select to authenticated
  using (
    public.is_active_admin()
    or exists (
      select 1 from public.applications a
      where a.id = application_fee_snapshots.application_id
        and a.customer_user_id = (select auth.uid())
    )
  );

drop policy if exists "Admins manage staff fee payables" on public.staff_fee_payables;
create policy "Admins manage staff fee payables"
  on public.staff_fee_payables for all to authenticated
  using (public.is_active_admin())
  with check (public.is_active_admin());

drop policy if exists "Staff read own fee payable" on public.staff_fee_payables;
create policy "Staff read own fee payable"
  on public.staff_fee_payables for select to authenticated
  using (staff_user_id = (select auth.uid()));

drop policy if exists "Admins read fee audit logs" on public.admin_fee_audit_logs;
create policy "Admins read fee audit logs"
  on public.admin_fee_audit_logs for select to authenticated
  using (public.is_active_admin());

revoke all on public.service_fee_settings from anon, authenticated;
grant select, insert, update on public.service_fee_settings to authenticated;
revoke all on public.application_fee_snapshots from anon, authenticated;
grant select on public.application_fee_snapshots to authenticated;
revoke all on public.staff_fee_payables from anon, authenticated;
grant select, insert, update on public.staff_fee_payables to authenticated;
revoke all on public.admin_fee_audit_logs from anon, authenticated;
grant select on public.admin_fee_audit_logs to authenticated;

create or replace function public.audit_service_fee_setting_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.admin_fee_audit_logs(
    fee_setting_id, service_name, action, old_values, new_values, actor_user_id
  ) values (
    new.id, new.service_name,
    case when tg_op = 'INSERT' then 'insert' else 'update' end,
    case when tg_op = 'INSERT' then null else to_jsonb(old) end,
    to_jsonb(new),
    auth.uid()
  );
  return new;
end;
$$;

drop trigger if exists trg_audit_service_fee_setting_change on public.service_fee_settings;
create trigger trg_audit_service_fee_setting_change
  after insert or update on public.service_fee_settings
  for each row execute function public.audit_service_fee_setting_change();

create or replace function public.capture_application_fee_snapshot()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_fee public.service_fee_settings%rowtype;
begin
  select * into v_fee
  from public.service_fee_settings
  where lower(service_name) = lower(new.service)
    and effective_from <= now()
    and (effective_to is null or effective_to > now())
  order by effective_from desc
  limit 1;

  if found then
    insert into public.application_fee_snapshots(
      application_id, service_name, government_fee, platform_fee,
      staff_compensation, admin_work_income, platform_retained, fee_settings_id
    ) values (
      new.id, new.service, v_fee.government_fee, v_fee.platform_fee,
      v_fee.staff_compensation, v_fee.admin_work_income, v_fee.platform_retained, v_fee.id
    ) on conflict(application_id) do nothing;
  else
    insert into public.application_fee_snapshots(application_id, service_name)
    values (new.id, new.service)
    on conflict(application_id) do nothing;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_capture_application_fee_snapshot on public.applications;
create trigger trg_capture_application_fee_snapshot
  after insert on public.applications
  for each row execute function public.capture_application_fee_snapshot();

create or replace function public.capture_staff_fee_payable()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_amount numeric(12,2);
begin
  select s.staff_compensation into v_amount
  from public.application_fee_snapshots s
  where s.application_id = new.application_id;

  insert into public.staff_fee_payables(
    application_id, assignment_id, staff_user_id, amount
  ) values (
    new.application_id, new.id, new.staff_user_id, coalesce(v_amount, 0)
  ) on conflict(assignment_id) do nothing;

  return new;
end;
$$;

drop trigger if exists trg_capture_staff_fee_payable on public.work_assignments;
create trigger trg_capture_staff_fee_payable
  after insert on public.work_assignments
  for each row execute function public.capture_staff_fee_payable();

create or replace function public.admin_save_service_fee_setting(
  p_service_name text,
  p_government_fee numeric,
  p_platform_fee numeric,
  p_staff_compensation numeric,
  p_admin_work_income numeric,
  p_platform_retained numeric
) returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_now timestamptz := now();
  v_id uuid;
begin
  if not public.is_active_admin() then
    raise exception 'Only active Admin can change service fees';
  end if;
  if nullif(btrim(p_service_name), '') is null then
    raise exception 'Service name is required';
  end if;
  if p_government_fee is null or p_platform_fee is null or p_staff_compensation is null or p_admin_work_income is null or p_platform_retained is null
     or least(p_government_fee,p_platform_fee,p_staff_compensation,p_admin_work_income,p_platform_retained) < 0 then
    raise exception 'Fee values cannot be negative';
  end if;
  if p_staff_compensation + p_admin_work_income + p_platform_retained > p_platform_fee then
    raise exception 'Internal allocations cannot exceed the combined Platform Fee';
  end if;

  update public.service_fee_settings
    set effective_to = v_now, updated_by = auth.uid(), updated_at = v_now
    where lower(service_name) = lower(btrim(p_service_name))
      and effective_to is null;

  insert into public.service_fee_settings(
    service_name, government_fee, platform_fee, staff_compensation,
    admin_work_income, platform_retained, effective_from, created_by, updated_by
  ) values (
    btrim(p_service_name), p_government_fee, p_platform_fee,
    p_staff_compensation, p_admin_work_income, p_platform_retained,
    v_now, auth.uid(), auth.uid()
  ) returning id into v_id;

  return v_id;
end;
$$;

revoke all on function public.admin_save_service_fee_setting(text,numeric,numeric,numeric,numeric,numeric) from public, anon;
grant execute on function public.admin_save_service_fee_setting(text,numeric,numeric,numeric,numeric,numeric) to authenticated;


create table if not exists public.application_fee_payments (
  id uuid primary key default gen_random_uuid(),
  application_id uuid not null references public.applications(id) on delete restrict,
  receipt_number text not null unique,
  amount_received numeric(12,2) not null check (amount_received > 0),
  payment_method text not null check (payment_method in ('cash','upi','bank_transfer','card','other')),
  transaction_reference text,
  received_by uuid not null references auth.users(id),
  received_at timestamptz not null default now(),
  created_at timestamptz not null default now()
);

create index if not exists application_fee_payments_application_idx
  on public.application_fee_payments(application_id, received_at);

alter table public.application_fee_payments enable row level security;
drop policy if exists "Customers and admins read fee payments" on public.application_fee_payments;
create policy "Customers and admins read fee payments"
  on public.application_fee_payments for select to authenticated
  using (
    public.is_active_admin()
    or exists (
      select 1 from public.applications a
      where a.id = application_fee_payments.application_id
        and a.customer_user_id = (select auth.uid())
    )
  );

revoke all on public.application_fee_payments from anon, authenticated;
grant select on public.application_fee_payments to authenticated;

create or replace function public.admin_record_application_fee_payment(
  p_application_id uuid,
  p_amount_received numeric,
  p_payment_method text,
  p_transaction_reference text default null
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_fee public.application_fee_snapshots%rowtype;
  v_paid numeric(12,2);
  v_balance numeric(12,2);
  v_receipt text;
  v_payment_id uuid;
begin
  if not public.is_active_admin() then
    raise exception 'Only active Admin can record customer fee payments';
  end if;
  if p_amount_received is null or p_amount_received <= 0 then
    raise exception 'Payment amount must be greater than zero';
  end if;
  if p_payment_method not in ('cash','upi','bank_transfer','card','other') then
    raise exception 'Unsupported payment method';
  end if;

  select * into v_fee
  from public.application_fee_snapshots
  where application_id = p_application_id
  for update;
  if not found then
    raise exception 'Application fee snapshot not found';
  end if;

  select coalesce(sum(amount_received),0) into v_paid
  from public.application_fee_payments
  where application_id = p_application_id;
  v_balance := greatest(v_fee.total_fee - v_paid,0);
  if p_amount_received > v_balance then
    raise exception 'Payment exceeds remaining application fee balance';
  end if;

  v_receipt := 'SKR-' || to_char(now(),'YYYYMMDD') || '-' || upper(substr(replace(gen_random_uuid()::text,'-',''),1,8));
  insert into public.application_fee_payments(
    application_id, receipt_number, amount_received, payment_method,
    transaction_reference, received_by
  ) values (
    p_application_id, v_receipt, p_amount_received, p_payment_method,
    nullif(btrim(coalesce(p_transaction_reference,'')),''), auth.uid()
  ) returning id into v_payment_id;

  return jsonb_build_object(
    'success',true,
    'payment_id',v_payment_id,
    'receipt_number',v_receipt,
    'amount_received',p_amount_received,
    'total_fee',v_fee.total_fee,
    'paid_total',v_paid+p_amount_received,
    'balance_due',greatest(v_fee.total_fee-v_paid-p_amount_received,0)
  );
end;
$$;

revoke all on function public.admin_record_application_fee_payment(uuid,numeric,text,text) from public, anon;
grant execute on function public.admin_record_application_fee_payment(uuid,numeric,text,text) to authenticated;

-- Trigger functions are not directly callable through PostgREST.
revoke all on function public.audit_service_fee_setting_change() from public, anon, authenticated;
revoke all on function public.capture_application_fee_snapshot() from public, anon, authenticated;
revoke all on function public.capture_staff_fee_payable() from public, anon, authenticated;


-- Existing applications predate this fee system. Create zero-value snapshots only;
-- never guess historical Government or Platform Fee amounts. Admin may set the
-- correct amount for an unpaid application through the audited override RPC.
insert into public.application_fee_snapshots(application_id, service_name)
select a.id, a.service
from public.applications a
on conflict (application_id) do nothing;

commit;
