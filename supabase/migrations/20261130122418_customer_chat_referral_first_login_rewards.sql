alter table public.customer_chat_threads add column if not exists customer_user_id uuid references public.customer_profiles(user_id) on delete set null;
create index if not exists customer_chat_threads_customer_user_idx on public.customer_chat_threads(customer_user_id,last_message_at desc) where customer_user_id is not null;
alter table public.customer_profiles add column if not exists first_login_at timestamptz, add column if not exists account_status text not null default 'Pending';
alter table public.customer_profiles drop constraint if exists customer_profiles_account_status_check;
alter table public.customer_profiles add constraint customer_profiles_account_status_check check(account_status in ('Pending','Active','Blocked'));
update public.customer_profiles set account_status='Active',first_login_at=coalesce(first_login_at,created_at) where first_login_at is null;
update public.referral_program_settings set enabled=true,reward_coins=20,terms='₹20 (20 promotional coins) per new customer. Reward is credited once only after the new customer created from an authenticated Customer Chat request completes their first login and becomes Active. Sharing alone does not earn coins. Minimum referral payout request: 1,000 referral coins; Admin approval required.',updated_at=now() where id=1;
drop policy if exists "Customers can view own customer chat threads" on public.customer_chat_threads;
create policy "Customers can view own customer chat threads" on public.customer_chat_threads for select to authenticated using(customer_user_id=(select auth.uid()));
drop policy if exists "Customers can view own customer chat messages" on public.customer_chat_messages;
create policy "Customers can view own customer chat messages" on public.customer_chat_messages for select to authenticated using(exists(select 1 from public.customer_chat_threads t where t.id=customer_chat_messages.thread_id and t.customer_user_id=(select auth.uid())));
drop policy if exists "Customers can send messages in own chat" on public.customer_chat_messages;
create policy "Customers can send messages in own chat" on public.customer_chat_messages for insert to authenticated with check(sender_role='customer' and sender_user_id=(select auth.uid()) and exists(select 1 from public.customer_chat_threads t where t.id=customer_chat_messages.thread_id and t.customer_user_id=(select auth.uid()) and t.status='Open'));
create table if not exists public.customer_referral_payout_requests (
 id uuid primary key default gen_random_uuid(),
 customer_user_id uuid not null references public.customer_profiles(user_id) on delete cascade,
 coin_amount integer not null check(coin_amount>=1000),
 amount_inr numeric(12,2) not null check(amount_inr>=1000),
 status text not null default 'Pending' check(status in ('Pending','Approved','Paid','Rejected')),
 customer_note text check(customer_note is null or char_length(customer_note)<=500),
 admin_note text check(admin_note is null or char_length(admin_note)<=500),
 transaction_reference text check(transaction_reference is null or char_length(transaction_reference)<=120),
 processed_by uuid references auth.users(id),processed_at timestamptz,
 created_at timestamptz not null default now(),updated_at timestamptz not null default now(),
 constraint referral_payout_paid_reference_check check(status<>'Paid' or (transaction_reference is not null and processed_at is not null))
);
create index if not exists customer_referral_payout_requests_owner_idx on public.customer_referral_payout_requests(customer_user_id,created_at desc);
create index if not exists customer_referral_payout_requests_status_idx on public.customer_referral_payout_requests(status,created_at desc);
create unique index if not exists customer_referral_payout_one_pending_per_customer on public.customer_referral_payout_requests(customer_user_id) where status in ('Pending','Approved');
alter table public.customer_referral_payout_requests enable row level security;
drop policy if exists customer_referral_payout_owner_select on public.customer_referral_payout_requests;
create policy customer_referral_payout_owner_select on public.customer_referral_payout_requests for select to authenticated using(customer_user_id=(select auth.uid()) or public.is_active_admin());
drop policy if exists customer_referral_payout_admin_update on public.customer_referral_payout_requests;
create policy customer_referral_payout_admin_update on public.customer_referral_payout_requests for update to authenticated using(public.is_active_admin()) with check(public.is_active_admin());
grant select,update on public.customer_referral_payout_requests to authenticated;
create or replace function public.complete_customer_first_login()
returns jsonb language plpgsql security definer set search_path=''
as $function$
declare v_user uuid:=auth.uid(); v_first_login timestamptz; v_referral_id uuid; v_referrer uuid; v_inserted integer:=0;
begin
 if v_user is null then raise exception 'Login required'; end if;
 select first_login_at into v_first_login from public.customer_profiles where user_id=v_user for update;
 if not found then raise exception 'Customer profile not found'; end if;
 if v_first_login is not null then return jsonb_build_object('success',true,'already_active',true,'rewarded',false); end if;
 update public.customer_profiles set first_login_at=pg_catalog.now(),account_status='Active',updated_at=pg_catalog.now() where user_id=v_user;
 select id,referrer_user_id into v_referral_id,v_referrer from public.customer_referrals where referred_user_id=v_user and status='pending' for update;
 if v_referral_id is not null and v_referrer is not null and v_referrer<>v_user then
  insert into public.customer_coin_ledger(customer_user_id,coin_type,amount,reason,reference_type,reference_id,created_by)
  values(v_referrer,'promotional',20,'Successful customer referral reward','referral',v_referral_id,v_user)
  on conflict(reference_type,reference_id,customer_user_id) where reference_type='referral' do nothing;
  get diagnostics v_inserted=row_count;
  if v_inserted=1 then update public.customer_referrals set status='rewarded',reward_coins=20,rewarded_at=pg_catalog.now() where id=v_referral_id and status='pending'; end if;
 end if;
 return jsonb_build_object('success',true,'already_active',false,'rewarded',v_inserted=1,'coins',case when v_inserted=1 then 20 else 0 end);
end;
$function$;
revoke all on function public.complete_customer_first_login() from public;
grant execute on function public.complete_customer_first_login() to authenticated;
create or replace function public.request_customer_referral_payout(p_note text default null)
returns jsonb language plpgsql security definer set search_path=''
as $function$
declare v_user uuid:=auth.uid(); v_earned bigint; v_reserved bigint; v_available bigint; v_id uuid;
begin
 if v_user is null then raise exception 'Login required'; end if;
 perform 1 from public.customer_profiles where user_id=v_user for update;
 if not found then raise exception 'Customer profile not found'; end if;
 select coalesce(sum(reward_coins),0)::bigint into v_earned from public.customer_referrals where referrer_user_id=v_user and status='rewarded';
 select coalesce(sum(coin_amount),0)::bigint into v_reserved from public.customer_referral_payout_requests where customer_user_id=v_user and status in ('Pending','Approved','Paid');
 v_available:=v_earned-v_reserved;
 if v_available<1000 then raise exception 'Referral payout के लिए कम से कम 1,000 Coins चाहिए। अभी पात्र Coins: %',greatest(v_available,0); end if;
 insert into public.customer_referral_payout_requests(customer_user_id,coin_amount,amount_inr,customer_note) values(v_user,v_available::integer,v_available::numeric,nullif(left(coalesce(p_note,''),500),'')) returning id into v_id;
 return jsonb_build_object('success',true,'request_id',v_id,'coins',v_available,'amount_inr',v_available);
end;
$function$;
revoke all on function public.request_customer_referral_payout(text) from public;
grant execute on function public.request_customer_referral_payout(text) to authenticated;
