-- Customer INR wallet with immutable ledger and admin-verified UPI top-ups.
create table if not exists public.customer_wallets (
  customer_user_id uuid primary key references auth.users(id) on delete cascade,
  balance_inr numeric(12,2) not null default 0 check (balance_inr >= 0),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.customer_wallet_transactions (
  id uuid primary key default gen_random_uuid(),
  customer_user_id uuid not null references auth.users(id) on delete restrict,
  transaction_type text not null check (transaction_type in ('credit','debit','refund','adjustment')),
  amount_inr numeric(12,2) not null check (amount_inr > 0),
  balance_after_inr numeric(12,2) not null check (balance_after_inr >= 0),
  description text not null,
  reference_type text,
  reference_id uuid,
  created_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists customer_wallet_transactions_customer_created_idx
  on public.customer_wallet_transactions(customer_user_id, created_at desc);

create table if not exists public.customer_wallet_topup_requests (
  id uuid primary key default gen_random_uuid(),
  customer_user_id uuid not null references auth.users(id) on delete cascade,
  amount_inr numeric(12,2) not null check (amount_inr between 1 and 1000000),
  utr text not null check (length(trim(utr)) between 6 and 100),
  customer_note text,
  status text not null default 'pending' check (status in ('pending','approved','rejected')),
  admin_note text,
  processed_by uuid references auth.users(id) on delete set null,
  processed_at timestamptz,
  created_at timestamptz not null default now()
);
create index if not exists customer_wallet_topup_requests_customer_created_idx
  on public.customer_wallet_topup_requests(customer_user_id, created_at desc);

alter table public.customer_wallets enable row level security;
alter table public.customer_wallet_transactions enable row level security;
alter table public.customer_wallet_topup_requests enable row level security;

drop policy if exists customer_wallet_read_own_or_admin on public.customer_wallets;
create policy customer_wallet_read_own_or_admin on public.customer_wallets
for select to authenticated using (customer_user_id = (select auth.uid()) or (select public.is_active_admin()));
drop policy if exists customer_wallet_transactions_read_own_or_admin on public.customer_wallet_transactions;
create policy customer_wallet_transactions_read_own_or_admin on public.customer_wallet_transactions
for select to authenticated using (customer_user_id = (select auth.uid()) or (select public.is_active_admin()));
drop policy if exists customer_wallet_topup_read_own_or_admin on public.customer_wallet_topup_requests;
create policy customer_wallet_topup_read_own_or_admin on public.customer_wallet_topup_requests
for select to authenticated using (customer_user_id = (select auth.uid()) or (select public.is_active_admin()));
drop policy if exists customer_wallet_topup_insert_own_pending on public.customer_wallet_topup_requests;
create policy customer_wallet_topup_insert_own_pending on public.customer_wallet_topup_requests
for insert to authenticated with check (
  customer_user_id = (select auth.uid()) and status = 'pending'
  and admin_note is null and processed_by is null and processed_at is null
);

create or replace function public.submit_customer_wallet_topup(p_amount numeric, p_utr text, p_note text default null)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare v_id uuid;
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  if p_amount is null or p_amount < 1 or p_amount > 1000000 then raise exception 'Invalid top-up amount'; end if;
  if p_utr is null or length(trim(p_utr)) < 6 or length(trim(p_utr)) > 100 then raise exception 'Invalid UTR'; end if;
  insert into public.customer_wallets(customer_user_id) values (auth.uid()) on conflict do nothing;
  insert into public.customer_wallet_topup_requests(customer_user_id,amount_inr,utr,customer_note)
  values (auth.uid(),round(p_amount,2),trim(p_utr),nullif(trim(coalesce(p_note,'')),'')) returning id into v_id;
  return v_id;
end;
$$;

create or replace function public.admin_process_customer_wallet_topup(p_request_id uuid, p_action text, p_admin_note text default null)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare v_req public.customer_wallet_topup_requests%rowtype;
declare v_balance numeric(12,2);
begin
  if not public.is_active_admin() then raise exception 'Admin access required'; end if;
  if p_action not in ('approve','reject') then raise exception 'Invalid action'; end if;
  select * into v_req from public.customer_wallet_topup_requests where id = p_request_id for update;
  if not found then raise exception 'Top-up request not found'; end if;
  if v_req.status <> 'pending' then raise exception 'Request already processed'; end if;
  if p_action = 'reject' then
    update public.customer_wallet_topup_requests set status='rejected', admin_note=nullif(trim(coalesce(p_admin_note,'')),''), processed_by=auth.uid(), processed_at=now() where id=p_request_id;
    return;
  end if;
  insert into public.customer_wallets(customer_user_id) values (v_req.customer_user_id) on conflict do nothing;
  select balance_inr into v_balance from public.customer_wallets where customer_user_id=v_req.customer_user_id for update;
  update public.customer_wallets set balance_inr=balance_inr+v_req.amount_inr, updated_at=now() where customer_user_id=v_req.customer_user_id returning balance_inr into v_balance;
  insert into public.customer_wallet_transactions(customer_user_id,transaction_type,amount_inr,balance_after_inr,description,reference_type,reference_id,created_by)
  values (v_req.customer_user_id,'credit',v_req.amount_inr,v_balance,'Wallet top-up verified by Admin','wallet_topup',v_req.id,auth.uid());
  update public.customer_wallet_topup_requests set status='approved', admin_note=nullif(trim(coalesce(p_admin_note,'')),''), processed_by=auth.uid(), processed_at=now() where id=p_request_id;
end;
$$;

create or replace function public.admin_adjust_customer_wallet(p_customer_user_id uuid, p_amount numeric, p_description text, p_direction text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare v_balance numeric(12,2);
declare v_new_balance numeric(12,2);
declare v_type text;
begin
  if not public.is_active_admin() then raise exception 'Admin access required'; end if;
  if p_amount is null or p_amount <= 0 or p_amount > 1000000 then raise exception 'Invalid amount'; end if;
  if p_direction not in ('credit','debit') then raise exception 'Invalid direction'; end if;
  if p_description is null or length(trim(p_description)) < 3 or length(trim(p_description)) > 200 then raise exception 'Enter a valid description'; end if;
  insert into public.customer_wallets(customer_user_id) values (p_customer_user_id) on conflict do nothing;
  select balance_inr into v_balance from public.customer_wallets where customer_user_id=p_customer_user_id for update;
  v_new_balance := case when p_direction='credit' then v_balance+round(p_amount,2) else v_balance-round(p_amount,2) end;
  if v_new_balance < 0 then raise exception 'Insufficient wallet balance'; end if;
  update public.customer_wallets set balance_inr=v_new_balance,updated_at=now() where customer_user_id=p_customer_user_id;
  v_type := case when p_direction='credit' then 'adjustment' else 'debit' end;
  insert into public.customer_wallet_transactions(customer_user_id,transaction_type,amount_inr,balance_after_inr,description,reference_type,created_by)
  values(p_customer_user_id,v_type,round(p_amount,2),v_new_balance,trim(p_description),'admin_adjustment',auth.uid());
end;
$$;

revoke all on function public.submit_customer_wallet_topup(numeric,text,text) from public;
revoke all on function public.admin_process_customer_wallet_topup(uuid,text,text) from public;
revoke all on function public.admin_adjust_customer_wallet(uuid,numeric,text,text) from public;
grant execute on function public.submit_customer_wallet_topup(numeric,text,text) to authenticated;
grant execute on function public.admin_process_customer_wallet_topup(uuid,text,text) to authenticated;
grant execute on function public.admin_adjust_customer_wallet(uuid,numeric,text,text) to authenticated;

revoke insert, update, delete on public.customer_wallets from anon, authenticated;
revoke insert, update, delete on public.customer_wallet_transactions from anon, authenticated;
revoke update, delete on public.customer_wallet_topup_requests from anon, authenticated;
grant select on public.customer_wallets, public.customer_wallet_transactions, public.customer_wallet_topup_requests to authenticated;
grant insert on public.customer_wallet_topup_requests to authenticated;
