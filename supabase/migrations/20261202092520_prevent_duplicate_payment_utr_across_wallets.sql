-- Prevent one UPI/bank UTR from being reused across cash-wallet and coin-purchase requests.
-- Advisory transaction locks serialize matching UTRs across both request tables.
create or replace function public.guard_customer_payment_utr()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_utr text;
begin
  new.utr := pg_catalog.btrim(coalesce(new.utr, ''));
  v_utr := pg_catalog.lower(new.utr);
  if v_utr = '' then
    raise exception 'UTR is required';
  end if;

  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_utr, 0));

  if tg_table_name = 'customer_wallet_topup_requests' then
    if exists (
      select 1 from public.customer_coin_purchase_requests c
      where pg_catalog.lower(pg_catalog.btrim(c.utr)) = v_utr
    ) then
      raise exception 'यह UTR पहले से दूसरे Payment Request में इस्तेमाल हो चुका है।';
    end if;
  elsif tg_table_name = 'customer_coin_purchase_requests' then
    if exists (
      select 1 from public.customer_wallet_topup_requests w
      where pg_catalog.lower(pg_catalog.btrim(w.utr)) = v_utr
    ) then
      raise exception 'यह UTR पहले से दूसरे Payment Request में इस्तेमाल हो चुका है।';
    end if;
  end if;

  return new;
end;
$function$;

drop trigger if exists guard_wallet_topup_payment_utr on public.customer_wallet_topup_requests;
create trigger guard_wallet_topup_payment_utr
before insert or update of utr on public.customer_wallet_topup_requests
for each row execute function public.guard_customer_payment_utr();

drop trigger if exists guard_coin_purchase_payment_utr on public.customer_coin_purchase_requests;
create trigger guard_coin_purchase_payment_utr
before insert or update of utr on public.customer_coin_purchase_requests
for each row execute function public.guard_customer_payment_utr();

revoke all on function public.guard_customer_payment_utr() from public, anon, authenticated;
