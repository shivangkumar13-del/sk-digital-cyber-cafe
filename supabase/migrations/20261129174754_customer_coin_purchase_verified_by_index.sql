create index if not exists customer_coin_purchase_verified_by_idx
 on public.customer_coin_purchase_requests(verified_by);
