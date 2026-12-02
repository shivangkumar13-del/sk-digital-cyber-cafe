-- Wallet top-up submissions must go through the SECURITY DEFINER RPC,
-- which enforces active customer status, UTR validation and rate limits.
drop policy if exists customer_wallet_topup_insert_own_pending
  on public.customer_wallet_topup_requests;

revoke insert, update, delete
on table public.customer_wallet_topup_requests
from anon, authenticated;
