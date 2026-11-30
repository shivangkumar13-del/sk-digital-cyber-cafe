revoke all on function public.apply_customer_referral_code(text) from public,anon,authenticated;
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
 select id,referrer_user_id into v_referral_id,v_referrer from public.customer_referrals
 where referred_user_id=v_user and status='pending' and referral_code='CUSTOMER_CHAT' for update;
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
