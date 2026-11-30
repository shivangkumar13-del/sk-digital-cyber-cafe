-- Ensure customer-only RPCs cannot be used by staff or unrelated authenticated accounts.
-- Apply a per-customer hourly cap to wallet top-up requests.
CREATE OR REPLACE FUNCTION public.submit_application(
  p_applicant_name text,p_mobile text,p_service text,p_address text,p_message text
)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path TO ''
AS $function$
DECLARE new_number bigint; current_customer uuid; v_user_hash text;
BEGIN
  current_customer:=auth.uid();
  IF current_customer IS NULL THEN RAISE EXCEPTION 'कृपया पहले Customer Login करें'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.customer_profiles cp WHERE cp.user_id=current_customer) THEN
    RAISE EXCEPTION 'यह सुविधा केवल Customer Account के लिए है।';
  END IF;
  IF p_applicant_name IS NULL OR length(trim(p_applicant_name)) NOT BETWEEN 1 AND 100
    OR p_mobile IS NULL OR p_mobile !~ '^[0-9]{10}$'
    OR p_service IS NULL OR length(trim(p_service)) NOT BETWEEN 1 AND 100
    OR length(coalesce(p_address,''))>500 OR length(coalesce(p_message,''))>1000 THEN
    RAISE EXCEPTION 'कृपया सही नाम, मोबाइल नंबर और सेवा भरें';
  END IF;
  v_user_hash:=pg_catalog.encode(extensions.digest(current_customer::text,'sha256'),'hex');
  IF NOT public.consume_api_rate_limit('customer-application-submit',v_user_hash,10,3600) THEN
    RAISE EXCEPTION 'एक घंटे में अधिकतम 10 आवेदन किए जा सकते हैं। कृपया बाद में प्रयास करें।';
  END IF;
  INSERT INTO public.applications(applicant_name,mobile,service,address,message,customer_user_id)
  VALUES(trim(p_applicant_name),p_mobile,trim(p_service),nullif(trim(coalesce(p_address,'')),''),
    nullif(trim(coalesce(p_message,'')),''),current_customer)
  RETURNING application_number INTO new_number;
  RETURN 'SK'||to_char(current_date,'YYYY')||lpad(new_number::text,4,'0');
END;
$function$;

CREATE OR REPLACE FUNCTION public.submit_customer_wallet_topup(
  p_amount numeric,p_utr text,p_note text DEFAULT NULL
)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path TO ''
AS $function$
DECLARE v_id uuid; v_user_hash text;
BEGIN
  IF auth.uid() IS NULL THEN RAISE EXCEPTION 'Authentication required'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.customer_profiles cp WHERE cp.user_id=auth.uid()) THEN
    RAISE EXCEPTION 'यह सुविधा केवल Customer Account के लिए है।';
  END IF;
  IF p_amount IS NULL OR p_amount<1 OR p_amount>1000000 THEN RAISE EXCEPTION 'Invalid top-up amount'; END IF;
  IF p_utr IS NULL OR length(trim(p_utr))<6 OR length(trim(p_utr))>100 THEN RAISE EXCEPTION 'Invalid UTR'; END IF;
  IF length(coalesce(p_note,''))>500 THEN RAISE EXCEPTION 'Note is too long'; END IF;
  v_user_hash:=pg_catalog.encode(extensions.digest(auth.uid()::text,'sha256'),'hex');
  IF NOT public.consume_api_rate_limit('customer-wallet-topup',v_user_hash,5,3600) THEN
    RAISE EXCEPTION 'एक घंटे में अधिकतम 5 Wallet Top-up Requests भेजी जा सकती हैं।';
  END IF;
  INSERT INTO public.customer_wallets(customer_user_id) VALUES(auth.uid()) ON CONFLICT DO NOTHING;
  INSERT INTO public.customer_wallet_topup_requests(customer_user_id,amount_inr,utr,customer_note)
  VALUES(auth.uid(),round(p_amount,2),trim(p_utr),nullif(trim(coalesce(p_note,'')),'')) RETURNING id INTO v_id;
  RETURN v_id;
END;
$function$;
