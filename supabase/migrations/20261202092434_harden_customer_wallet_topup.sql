-- Only active customer accounts may submit INR wallet top-up requests.
-- Prevent reuse of the same UTR within wallet and purchased-coin requests.
create or replace function public.submit_customer_wallet_topup(
  p_amount numeric,
  p_utr text,
  p_note text default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_id uuid;
  v_user_hash text;
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  if not exists (
    select 1
    from public.customer_profiles cp
    where cp.user_id = auth.uid()
      and cp.account_status = 'Active'
  ) then
    raise exception 'केवल Active Customer Account ही Wallet Recharge Request भेज सकता है।';
  end if;

  if p_amount is null or p_amount < 1 or p_amount > 1000000 then
    raise exception 'Invalid top-up amount';
  end if;
  if p_utr is null or length(trim(p_utr)) < 6 or length(trim(p_utr)) > 100 then
    raise exception 'Invalid UTR';
  end if;
  if length(coalesce(p_note, '')) > 500 then
    raise exception 'Note is too long';
  end if;

  v_user_hash := pg_catalog.encode(
    extensions.digest(auth.uid()::text, 'sha256'), 'hex'
  );
  if not public.consume_api_rate_limit(
    'customer-wallet-topup', v_user_hash, 5, 3600
  ) then
    raise exception 'एक घंटे में अधिकतम 5 Wallet Top-up Requests भेजी जा सकती हैं।';
  end if;

  insert into public.customer_wallets(customer_user_id)
  values (auth.uid())
  on conflict do nothing;

  insert into public.customer_wallet_topup_requests(
    customer_user_id, amount_inr, utr, customer_note
  )
  values (
    auth.uid(), round(p_amount,2), trim(p_utr),
    nullif(trim(coalesce(p_note,'')), '')
  )
  returning id into v_id;

  return v_id;
end;
$function$;

create unique index if not exists customer_wallet_topup_utr_unique
  on public.customer_wallet_topup_requests (lower(trim(utr)));

create unique index if not exists customer_coin_purchase_utr_unique
  on public.customer_coin_purchase_requests (lower(trim(utr)));
