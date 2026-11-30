CREATE OR REPLACE FUNCTION public.admin_approve_customer_coin_purchase(
 p_request_id uuid,p_verified_amount_inr numeric,p_approved_coins integer,p_admin_note text DEFAULT NULL
) RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $function$
DECLARE v_request public.customer_coin_purchase_requests%rowtype; v_inserted integer;
BEGIN
 IF auth.uid() IS NULL OR NOT public.is_active_admin() THEN RAISE EXCEPTION 'Only active Admin can approve Coin purchases'; END IF;
 IF p_request_id IS NULL OR p_verified_amount_inr IS NULL OR p_approved_coins IS NULL THEN RAISE EXCEPTION 'Request, verified amount and approved Coins are required'; END IF;
 IF p_verified_amount_inr<=0 OR p_approved_coins<1 OR p_approved_coins>1000000 THEN RAISE EXCEPTION 'Verified amount or Coin quantity is invalid'; END IF;
 IF p_verified_amount_inr<>p_approved_coins::numeric THEN RAISE EXCEPTION '1 Coin = ₹1. Approved Coins must equal the verified whole-rupee payment amount'; END IF;
 IF p_admin_note IS NOT NULL AND char_length(p_admin_note)>500 THEN RAISE EXCEPTION 'Admin note is too long'; END IF;
 SELECT * INTO v_request FROM public.customer_coin_purchase_requests WHERE id=p_request_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Coin purchase request not found'; END IF;
 IF v_request.status<>'pending' THEN RAISE EXCEPTION 'This request has already been processed'; END IF;
 IF round(p_verified_amount_inr,2)<>v_request.amount_inr THEN RAISE EXCEPTION 'Verified amount must exactly match the customer payment request'; END IF;
 INSERT INTO public.customer_coin_ledger(customer_user_id,coin_type,amount,reason,reference_type,reference_id,created_by)
 VALUES(v_request.customer_user_id,'purchased',p_approved_coins,'Purchased Coins - verified UPI payment ₹'||to_char(v_request.amount_inr,'FM999999990.00'),'coin_purchase',v_request.id,auth.uid())
 ON CONFLICT(reference_type,reference_id,customer_user_id) WHERE reference_type='coin_purchase' DO NOTHING;
 GET DIAGNOSTICS v_inserted=ROW_COUNT;
 IF v_inserted=0 THEN RAISE EXCEPTION 'Coin credit already exists for this payment request'; END IF;
 UPDATE public.customer_coin_purchase_requests SET status='approved',verified_amount_inr=round(p_verified_amount_inr,2),approved_coins=p_approved_coins,
 admin_note=nullif(trim(coalesce(p_admin_note,'')),''),verified_by=auth.uid(),verified_at=now() WHERE id=p_request_id;
 RETURN jsonb_build_object('success',true,'approved',true,'coins',p_approved_coins);
END; $function$;
REVOKE ALL ON FUNCTION public.admin_approve_customer_coin_purchase(uuid,numeric,integer,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.admin_approve_customer_coin_purchase(uuid,numeric,integer,text) TO authenticated;