create table public.customer_coin_purchase_requests (
 id uuid primary key default gen_random_uuid(),
 customer_user_id uuid not null references public.customer_profiles(user_id) on delete restrict,
 amount_inr numeric(12,2) not null check (amount_inr > 0 and amount_inr <= 1000000),
 requested_coins integer not null check (requested_coins > 0 and requested_coins <= 1000000),
 utr text not null check (char_length(trim(utr)) between 6 and 100),
 customer_note text check (customer_note is null or char_length(customer_note) <= 500),
 status text not null default 'pending' check (status in ('pending','approved','rejected')),
 verified_amount_inr numeric(12,2),
 approved_coins integer,
 admin_note text,
 verified_by uuid references auth.users(id),
 verified_at timestamptz,
 created_at timestamptz not null default now(),
 constraint coin_purchase_verification_fields_check check (
  (status='pending' and verified_amount_inr is null and approved_coins is null and verified_by is null and verified_at is null)
  or (status='approved' and verified_amount_inr is not null and approved_coins is not null and approved_coins > 0 and verified_by is not null and verified_at is not null)
  or (status='rejected' and verified_by is not null and verified_at is not null)
 )
);
create unique index customer_coin_purchase_utr_uidx on public.customer_coin_purchase_requests (upper(trim(utr)));
create index customer_coin_purchase_owner_created_idx on public.customer_coin_purchase_requests(customer_user_id,created_at desc);
create index customer_coin_purchase_status_created_idx on public.customer_coin_purchase_requests(status,created_at);
alter table public.customer_coin_purchase_requests enable row level security;
drop policy if exists customer_coin_purchase_read_own_or_admin on public.customer_coin_purchase_requests;
create policy customer_coin_purchase_read_own_or_admin on public.customer_coin_purchase_requests for select to authenticated using (customer_user_id=(select auth.uid()) or (select public.is_active_admin()));
drop policy if exists customer_coin_purchase_insert_own_pending on public.customer_coin_purchase_requests;
create policy customer_coin_purchase_insert_own_pending on public.customer_coin_purchase_requests for insert to authenticated with check (customer_user_id=(select auth.uid()) and status='pending' and verified_amount_inr is null and approved_coins is null and admin_note is null and verified_by is null and verified_at is null);
revoke all on public.customer_coin_purchase_requests from anon,authenticated;
grant select on public.customer_coin_purchase_requests to authenticated;
grant insert (customer_user_id,amount_inr,requested_coins,utr,customer_note) on public.customer_coin_purchase_requests to authenticated;
alter table public.payment_settings enable row level security;
drop policy if exists customer_read_active_payment_settings on public.payment_settings;
create policy customer_read_active_payment_settings on public.payment_settings for select to authenticated using (active=true);
revoke all on public.payment_settings from anon;
grant select on public.payment_settings to authenticated;
create unique index if not exists customer_coin_ledger_purchase_once on public.customer_coin_ledger(reference_type,reference_id,customer_user_id) where reference_type='coin_purchase';
create or replace function public.admin_approve_customer_coin_purchase(p_request_id uuid,p_verified_amount_inr numeric,p_approved_coins integer,p_admin_note text default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare v_request public.customer_coin_purchase_requests%rowtype; v_inserted integer;
begin
 if auth.uid() is null or not public.is_active_admin() then raise exception 'Only active Admin can approve Coin purchases'; end if;
 if p_request_id is null or p_verified_amount_inr is null or p_approved_coins is null then raise exception 'Request, verified amount and approved Coins are required'; end if;
 if p_verified_amount_inr<=0 or p_approved_coins<1 or p_approved_coins>1000000 then raise exception 'Verified amount or Coin quantity is invalid'; end if;
 if p_admin_note is not null and char_length(p_admin_note)>500 then raise exception 'Admin note is too long'; end if;
 select * into v_request from public.customer_coin_purchase_requests where id=p_request_id for update;
 if not found then raise exception 'Coin purchase request not found'; end if;
 if v_request.status<>'pending' then raise exception 'This request has already been processed'; end if;
 if round(p_verified_amount_inr,2)<>v_request.amount_inr then raise exception 'Verified amount must exactly match the customer payment request'; end if;
 insert into public.customer_coin_ledger(customer_user_id,coin_type,amount,reason,reference_type,reference_id,created_by)
 values(v_request.customer_user_id,'purchased',p_approved_coins,'Purchased Coins - verified UPI payment ₹'||to_char(v_request.amount_inr,'FM999999990.00'),'coin_purchase',v_request.id,auth.uid())
 on conflict(reference_type,reference_id,customer_user_id) where reference_type='coin_purchase' do nothing;
 get diagnostics v_inserted=row_count;
 if v_inserted=0 then raise exception 'Coin credit already exists for this payment request'; end if;
 update public.customer_coin_purchase_requests set status='approved',verified_amount_inr=round(p_verified_amount_inr,2),approved_coins=p_approved_coins,admin_note=nullif(trim(coalesce(p_admin_note,'')),''),verified_by=auth.uid(),verified_at=now() where id=p_request_id;
 return jsonb_build_object('success',true,'approved',true,'coins',p_approved_coins);
end; $$;
revoke all on function public.admin_approve_customer_coin_purchase(uuid,numeric,integer,text) from public,anon;
grant execute on function public.admin_approve_customer_coin_purchase(uuid,numeric,integer,text) to authenticated;
create or replace function public.admin_reject_customer_coin_purchase(p_request_id uuid,p_admin_note text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare v_request public.customer_coin_purchase_requests%rowtype;
begin
 if auth.uid() is null or not public.is_active_admin() then raise exception 'Only active Admin can reject Coin purchases'; end if;
 if p_request_id is null or p_admin_note is null or char_length(trim(p_admin_note))<3 or char_length(p_admin_note)>500 then raise exception 'Request ID and rejection reason (3-500 characters) are required'; end if;
 select * into v_request from public.customer_coin_purchase_requests where id=p_request_id for update;
 if not found then raise exception 'Coin purchase request not found'; end if;
 if v_request.status<>'pending' then raise exception 'This request has already been processed'; end if;
 update public.customer_coin_purchase_requests set status='rejected',admin_note=trim(p_admin_note),verified_by=auth.uid(),verified_at=now() where id=p_request_id;
 return jsonb_build_object('success',true,'rejected',true);
end; $$;
revoke all on function public.admin_reject_customer_coin_purchase(uuid,text) from public,anon;
grant execute on function public.admin_reject_customer_coin_purchase(uuid,text) to authenticated;
