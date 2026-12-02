-- Staff bank payout account and bank-only withdrawal flow.
begin;
create table if not exists public.staff_payout_accounts (
  staff_user_id uuid primary key references public.staff_profiles(user_id) on delete cascade,
  account_holder_name text not null check (length(trim(account_holder_name)) between 2 and 100),
  bank_name text not null check (length(trim(bank_name)) between 2 and 120),
  account_number text not null check (length(regexp_replace(account_number, '\\s', '', 'g')) between 6 and 24),
  ifsc_code text not null check (ifsc_code ~* '^[A-Z]{4}0[A-Z0-9]{6}$'),
  branch_name text not null default '' check (length(branch_name) <= 120),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
alter table public.staff_payout_accounts enable row level security;
drop policy if exists "Staff payout account read own or admin" on public.staff_payout_accounts;
create policy "Staff payout account read own or admin"
on public.staff_payout_accounts for select to authenticated
using (staff_user_id = (select auth.uid()) or public.is_active_admin());
drop policy if exists "Active staff insert own payout account" on public.staff_payout_accounts;
create policy "Active staff insert own payout account"
on public.staff_payout_accounts for insert to authenticated
with check (
  staff_user_id = (select auth.uid())
  and exists (select 1 from public.staff_profiles sp where sp.user_id = (select auth.uid()) and sp.active = true)
);
drop policy if exists "Active staff update own payout account" on public.staff_payout_accounts;
create policy "Active staff update own payout account"
on public.staff_payout_accounts for update to authenticated
using (
  staff_user_id = (select auth.uid())
  and exists (select 1 from public.staff_profiles sp where sp.user_id = (select auth.uid()) and sp.active = true)
)
with check (
  staff_user_id = (select auth.uid())
  and exists (select 1 from public.staff_profiles sp where sp.user_id = (select auth.uid()) and sp.active = true)
);
revoke all on public.staff_payout_accounts from anon, authenticated;
grant select, insert, update on public.staff_payout_accounts to authenticated;

create or replace function public.staff_wallet_request_bank_withdrawal(p_amount numeric)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_id uuid;
  v_balance numeric(12,2);
  v_account public.staff_payout_accounts%rowtype;
  v_details text;
begin
  if auth.uid() is null then raise exception 'Login required'; end if;
  if p_amount is null or p_amount <= 0 or p_amount > 1000000 then raise exception 'Valid amount required'; end if;
  if not exists(select 1 from public.staff_profiles where user_id=auth.uid() and active=true) then
    raise exception 'Active staff account required';
  end if;
  select * into v_account from public.staff_payout_accounts where staff_user_id=auth.uid();
  if not found then raise exception 'पहले अपना Bank Account सेव करें'; end if;
  v_details := jsonb_build_object(
    'account_holder_name',v_account.account_holder_name,
    'bank_name',v_account.bank_name,
    'account_number',v_account.account_number,
    'ifsc_code',upper(v_account.ifsc_code),
    'branch_name',v_account.branch_name
  )::text;
  insert into public.staff_wallets(staff_user_id,balance) values(auth.uid(),0) on conflict(staff_user_id) do nothing;
  update public.staff_wallets set balance=balance-p_amount,updated_at=now()
    where staff_user_id=auth.uid() and balance>=p_amount returning balance into v_balance;
  if not found then raise exception 'Wallet balance is insufficient'; end if;
  insert into public.staff_wallet_withdrawals(staff_user_id,amount,payout_details)
    values(auth.uid(),p_amount,v_details) returning id into v_id;
  insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,created_by)
    values(auth.uid(),'withdrawal',p_amount,'debit','Withdrawal request submitted to saved bank account',auth.uid());
  return v_id;
end;
$$;
revoke all on function public.staff_wallet_request_bank_withdrawal(numeric) from public, anon;
grant execute on function public.staff_wallet_request_bank_withdrawal(numeric) to authenticated;
revoke all on function public.staff_wallet_request_withdrawal(numeric,text) from public, anon, authenticated;
commit;
