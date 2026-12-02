-- The customer dashboard submits coin-purchase requests directly with a payment slip.
-- Keep INSERT available only to authenticated users; the RLS policy
-- customer_coin_purchase_insert_own_pending enforces own-user, pending-only fields
-- and a payment slip stored under the caller's own UID folder.
grant insert on table public.customer_coin_purchase_requests to authenticated;
