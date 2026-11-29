-- Customer coin history and secure Admin promotional coin grants.
-- The existing customer_coin_balances object is a security_invoker VIEW over
-- customer_profiles + customer_coin_ledger; do not ALTER it as a table.
-- The view automatically reflects all credits/debits recorded in the ledger.

create unique index if not exists customer_coin_ledger_admin_grant_once
 on public.customer_coin_ledger(reference_type,reference_id,customer_user_id)
 where reference_type='admin_grant';

revoke all on public.customer_coin_ledger from anon, authenticated;
grant select on public.customer_coin_ledger to authenticated;

create index if not exists customer_coin_ledger_created_by_idx
 on public.customer_coin_ledger(created_by);
create index if not exists customer_payout_requests_method_idx
 on public.customer_payout_requests(payout_method_id);
create index if not exists customer_payout_requests_processed_by_idx
 on public.customer_payout_requests(processed_by);

drop policy if exists customer_coin_ledger_read_own_or_admin on public.customer_coin_ledger;
create policy customer_coin_ledger_read_own_or_admin
 on public.customer_coin_ledger for select to authenticated
 using (customer_user_id = (select auth.uid()) or (select public.is_active_admin()));

create or replace function public.admin_grant_customer_promotional_coins(
 p_customer_user_id uuid,
 p_amount integer,
 p_reason text,
 p_request_id uuid
)
returns jsonb
language plpgsql
security definer
set search_path=''
as $$
declare v_inserted integer;
begin
 if auth.uid() is null or not public.is_active_admin() then
  raise exception 'Only active Admin can grant promotional coins';
 end if;
 if p_customer_user_id is null or p_request_id is null then
  raise exception 'Customer and request ID are required';
 end if;
 if p_amount is null or p_amount < 1 or p_amount > 100000 then
  raise exception 'Coin amount must be between 1 and 100000';
 end if;
 if p_reason is null or char_length(trim(p_reason)) < 3 or char_length(trim(p_reason)) > 200 then
  raise exception 'Reason must be 3 to 200 characters';
 end if;
 if not exists(select 1 from public.customer_profiles cp where cp.user_id=p_customer_user_id) then
  raise exception 'Customer profile not found';
 end if;
 insert into public.customer_coin_ledger
  (customer_user_id,coin_type,amount,reason,reference_type,reference_id,created_by)
 values
  (p_customer_user_id,'promotional',p_amount,trim(p_reason),'admin_grant',p_request_id,auth.uid())
 on conflict (reference_type,reference_id,customer_user_id)
  where reference_type='admin_grant'
 do nothing;
 get diagnostics v_inserted = row_count;
 if v_inserted=0 then
  return jsonb_build_object('success',true,'credited',false,'message','This coin grant was already processed');
 end if;
 return jsonb_build_object('success',true,'credited',true,'coins',p_amount);
end;
$$;
revoke all on function public.admin_grant_customer_promotional_coins(uuid,integer,text,uuid) from public,anon;
grant execute on function public.admin_grant_customer_promotional_coins(uuid,integer,text,uuid) to authenticated;
