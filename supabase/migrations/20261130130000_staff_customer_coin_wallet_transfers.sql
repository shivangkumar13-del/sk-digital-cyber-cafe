ALTER TABLE public.customer_coin_ledger DROP CONSTRAINT IF EXISTS customer_coin_ledger_coin_type_check;
ALTER TABLE public.customer_coin_ledger ADD CONSTRAINT customer_coin_ledger_coin_type_check CHECK (coin_type IN ('purchased','promotional','wallet'));
ALTER TABLE public.staff_wallet_transactions DROP CONSTRAINT IF EXISTS staff_wallet_transactions_transaction_type_check;
ALTER TABLE public.staff_wallet_transactions ADD CONSTRAINT staff_wallet_transactions_transaction_type_check CHECK (transaction_type IN ('commission','admin_credit','admin_debit','withdrawal','withdrawal_reversal','coin_transfer'));
CREATE UNIQUE INDEX IF NOT EXISTS customer_coin_ledger_wallet_transfer_once_idx ON public.customer_coin_ledger(reference_type,reference_id,customer_user_id) WHERE reference_type IN ('admin_wallet_credit','staff_wallet_transfer');
CREATE OR REPLACE VIEW public.customer_coin_balances AS
SELECT p.user_id AS customer_user_id,
COALESCE(sum(l.amount) FILTER (WHERE l.coin_type='purchased'),0)::bigint AS purchased_coins,
COALESCE(sum(l.amount) FILTER (WHERE l.coin_type='promotional'),0)::bigint AS promotional_coins,
COALESCE(sum(l.amount) FILTER (WHERE l.coin_type='wallet'),0)::bigint AS wallet_coins
FROM public.customer_profiles p LEFT JOIN public.customer_coin_ledger l ON l.customer_user_id=p.user_id GROUP BY p.user_id;
CREATE OR REPLACE FUNCTION public.admin_grant_customer_wallet_coins(p_customer_user_id uuid,p_amount integer,p_reason text,p_request_id uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE v_inserted integer;
BEGIN
IF auth.uid() IS NULL OR NOT public.is_active_admin() THEN RAISE EXCEPTION 'Only active Admin can issue wallet coins'; END IF;
IF p_customer_user_id IS NULL OR p_request_id IS NULL THEN RAISE EXCEPTION 'Customer and request ID are required'; END IF;
IF p_amount IS NULL OR p_amount<1 OR p_amount>1000000 THEN RAISE EXCEPTION 'Coin amount must be between 1 and 1000000'; END IF;
IF p_reason IS NULL OR char_length(trim(p_reason))<3 OR char_length(trim(p_reason))>200 THEN RAISE EXCEPTION 'Reason must be 3 to 200 characters'; END IF;
IF NOT EXISTS(SELECT 1 FROM public.customer_profiles WHERE user_id=p_customer_user_id) THEN RAISE EXCEPTION 'Customer profile not found'; END IF;
INSERT INTO public.customer_coin_ledger(customer_user_id,coin_type,amount,reason,reference_type,reference_id,created_by)
VALUES(p_customer_user_id,'wallet',p_amount,trim(p_reason),'admin_wallet_credit',p_request_id,auth.uid())
ON CONFLICT(reference_type,reference_id,customer_user_id) WHERE reference_type IN ('admin_wallet_credit','staff_wallet_transfer') DO NOTHING;
GET DIAGNOSTICS v_inserted=ROW_COUNT;
RETURN jsonb_build_object('success',true,'credited',v_inserted=1,'coins',CASE WHEN v_inserted=1 THEN p_amount ELSE 0 END);
END; $$;
CREATE OR REPLACE FUNCTION public.staff_transfer_customer_wallet_coins(p_customer_user_id uuid,p_amount integer,p_reason text,p_request_id uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE v_staff_id uuid; v_balance numeric(12,2); v_inserted integer;
BEGIN
v_staff_id:=auth.uid();
IF v_staff_id IS NULL OR NOT EXISTS(SELECT 1 FROM public.staff_profiles WHERE user_id=v_staff_id AND active=true) THEN RAISE EXCEPTION 'Only active Staff can transfer wallet coins'; END IF;
IF p_customer_user_id IS NULL OR p_request_id IS NULL THEN RAISE EXCEPTION 'Customer and request ID are required'; END IF;
IF p_amount IS NULL OR p_amount<1 OR p_amount>1000000 THEN RAISE EXCEPTION 'Coin amount must be between 1 and 1000000'; END IF;
IF p_reason IS NULL OR char_length(trim(p_reason))<3 OR char_length(trim(p_reason))>200 THEN RAISE EXCEPTION 'Reason must be 3 to 200 characters'; END IF;
IF NOT EXISTS(SELECT 1 FROM public.customer_profiles WHERE user_id=p_customer_user_id) THEN RAISE EXCEPTION 'Customer profile not found'; END IF;
IF EXISTS(SELECT 1 FROM public.customer_coin_ledger WHERE reference_type='staff_wallet_transfer' AND reference_id=p_request_id AND customer_user_id=p_customer_user_id) THEN
RETURN jsonb_build_object('success',true,'transferred',false,'message','This transfer was already processed'); END IF;
INSERT INTO public.staff_wallets(staff_user_id,balance) VALUES(v_staff_id,0) ON CONFLICT(staff_user_id) DO NOTHING;
SELECT balance INTO v_balance FROM public.staff_wallets WHERE staff_user_id=v_staff_id FOR UPDATE;
IF v_balance<p_amount THEN RAISE EXCEPTION 'Insufficient Staff Wallet balance'; END IF;
UPDATE public.staff_wallets SET balance=balance-p_amount,updated_at=now() WHERE staff_user_id=v_staff_id;
INSERT INTO public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,created_by)
VALUES(v_staff_id,'coin_transfer',p_amount,'debit','Customer को '||p_amount||' Coins भेजे: '||trim(p_reason),v_staff_id);
INSERT INTO public.customer_coin_ledger(customer_user_id,coin_type,amount,reason,reference_type,reference_id,created_by)
VALUES(p_customer_user_id,'wallet',p_amount,trim(p_reason),'staff_wallet_transfer',p_request_id,v_staff_id)
ON CONFLICT(reference_type,reference_id,customer_user_id) WHERE reference_type IN ('admin_wallet_credit','staff_wallet_transfer') DO NOTHING;
GET DIAGNOSTICS v_inserted=ROW_COUNT;
IF v_inserted=0 THEN RAISE EXCEPTION 'This transfer was already processed'; END IF;
RETURN jsonb_build_object('success',true,'transferred',true,'coins',p_amount,'staff_balance',v_balance-p_amount);
END; $$;
REVOKE ALL ON FUNCTION public.admin_grant_customer_wallet_coins(uuid,integer,text,uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.admin_grant_customer_wallet_coins(uuid,integer,text,uuid) TO authenticated;
REVOKE ALL ON FUNCTION public.staff_transfer_customer_wallet_coins(uuid,integer,text,uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.staff_transfer_customer_wallet_coins(uuid,integer,text,uuid) TO authenticated;
