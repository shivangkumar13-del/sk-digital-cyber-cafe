-- Add atomic abuse limits to public customer application and token endpoints.
-- Token and mobile identifiers are SHA-256 hashed before being stored in api_rate_limits.

CREATE OR REPLACE FUNCTION public.submit_direct_application(
  p_applicant_name text,
  p_mobile text,
  p_service text,
  p_address text DEFAULT NULL,
  p_message text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_token text;
  v_token_hash text;
  v_tracking_code text;
  v_application_id uuid;
  v_application_number bigint;
  v_customer_user_id uuid;
  v_mobile_hash text;
BEGIN
  IF p_applicant_name IS NULL
     OR length(btrim(p_applicant_name)) NOT BETWEEN 1 AND 100
     OR p_mobile IS NULL
     OR p_mobile !~ '^[0-9]{10}$'
     OR p_service IS NULL
     OR length(btrim(p_service)) NOT BETWEEN 1 AND 100
     OR length(coalesce(p_address, '')) > 500
     OR length(coalesce(p_message, '')) > 1000
  THEN
    RAISE EXCEPTION 'कृपया सही जानकारी भरें';
  END IF;

  v_mobile_hash := pg_catalog.encode(extensions.digest(p_mobile, 'sha256'), 'hex');
  IF NOT public.consume_api_rate_limit('direct-application-mobile', v_mobile_hash, 5, 3600) THEN
    RETURN pg_catalog.jsonb_build_object('success', false, 'message', 'इस मोबाइल नंबर से एक घंटे में अधिकतम 5 आवेदन किए जा सकते हैं। कृपया बाद में प्रयास करें।');
  END IF;

  SELECT p.user_id INTO v_customer_user_id
  FROM public.customer_profiles p
  WHERE p.user_id = auth.uid()
  LIMIT 1;

  v_token := pg_catalog.encode(extensions.gen_random_bytes(32), 'hex');
  v_token_hash := pg_catalog.encode(extensions.digest(v_token, 'sha256'), 'hex');

  LOOP
    v_tracking_code := (10000 + floor(pg_catalog.random() * 90000)::integer)::text;
    INSERT INTO public.applications (
      applicant_name, mobile, service, address, message, status,
      staff_user_id, customer_user_id, tracking_token_hash, tracking_code
    )
    VALUES (
      btrim(p_applicant_name), p_mobile, btrim(p_service),
      nullif(btrim(coalesce(p_address, '')), ''),
      nullif(btrim(coalesce(p_message, '')), ''),
      'Pending Verification', NULL, v_customer_user_id, v_token_hash, v_tracking_code
    )
    ON CONFLICT (tracking_code) WHERE tracking_code IS NOT NULL
    DO NOTHING
    RETURNING id, application_number INTO v_application_id, v_application_number;
    EXIT WHEN v_application_id IS NOT NULL;
  END LOOP;

  RETURN pg_catalog.jsonb_build_object(
    'success', true, 'application_id', v_application_id,
    'application_number', v_application_number, 'tracking_code', v_tracking_code,
    'tracking_token', v_token, 'status', 'Pending Verification'
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.track_direct_application(p_tracking_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_app record;
  v_token_hash text;
BEGIN
  IF p_tracking_token IS NULL OR p_tracking_token !~ '^[0-9a-f]{64}$' THEN
    RETURN pg_catalog.jsonb_build_object('success', false, 'message', 'गलत Token या आवेदन नहीं मिला');
  END IF;
  v_token_hash := pg_catalog.encode(extensions.digest(p_tracking_token, 'sha256'), 'hex');
  IF NOT public.consume_api_rate_limit('direct-application-track', v_token_hash, 30, 60) THEN
    RETURN pg_catalog.jsonb_build_object('success', false, 'message', 'बहुत अधिक प्रयास हुए हैं। कृपया एक मिनट बाद फिर प्रयास करें।');
  END IF;

  SELECT application_number, service, status, created_at
  INTO v_app
  FROM public.applications
  WHERE tracking_token_hash = v_token_hash
  LIMIT 1;

  IF NOT FOUND THEN
    RETURN pg_catalog.jsonb_build_object('success', false, 'message', 'गलत Token या आवेदन नहीं मिला');
  END IF;

  RETURN pg_catalog.jsonb_build_object(
    'success', true, 'application_number', v_app.application_number,
    'service', v_app.service, 'status', v_app.status, 'created_at', v_app.created_at
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.get_direct_customer_final_files(p_tracking_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_hash text;
  v_files jsonb;
BEGIN
  IF p_tracking_token IS NULL OR p_tracking_token !~ '^[0-9a-f]{64}$' THEN
    RETURN '{"success":false,"message":"Invalid Token"}'::jsonb;
  END IF;
  v_hash := pg_catalog.encode(extensions.digest(p_tracking_token, 'sha256'), 'hex');
  IF NOT public.consume_api_rate_limit('direct-final-files', v_hash, 20, 60) THEN
    RETURN pg_catalog.jsonb_build_object('success', false, 'message', 'बहुत अधिक प्रयास हुए हैं। कृपया एक मिनट बाद फिर प्रयास करें।');
  END IF;

  SELECT COALESCE(
    pg_catalog.jsonb_agg(pg_catalog.jsonb_build_object(
      'document_id', d.id, 'file_name', d.file_name, 'file_path', d.file_path,
      'mime_type', d.mime_type, 'created_at', d.created_at
    )),
    '[]'::jsonb
  )
  INTO v_files
  FROM public.application_documents AS d
  INNER JOIN public.applications AS a ON a.id = d.application_id
  WHERE a.tracking_token_hash = v_hash
    AND d.document_type = 'Final File'
    AND d.status = 'Approved'
    AND d.visible_to_customer = true;

  RETURN pg_catalog.jsonb_build_object('success', true, 'files', v_files);
END;
$function$;

CREATE OR REPLACE FUNCTION public.submit_application(
  p_applicant_name text,
  p_mobile text,
  p_service text,
  p_address text,
  p_message text
)
RETURNS text
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  new_number bigint;
  current_customer uuid;
  v_user_hash text;
BEGIN
  current_customer := auth.uid();
  IF current_customer IS NULL THEN
    RAISE EXCEPTION 'कृपया पहले Customer Login करें';
  END IF;

  IF p_applicant_name IS NULL
     OR length(trim(p_applicant_name)) NOT BETWEEN 1 AND 100
     OR p_mobile IS NULL
     OR p_mobile !~ '^[0-9]{10}$'
     OR p_service IS NULL
     OR length(trim(p_service)) NOT BETWEEN 1 AND 100
     OR length(coalesce(p_address, '')) > 500
     OR length(coalesce(p_message, '')) > 1000
  THEN
    RAISE EXCEPTION 'कृपया सही नाम, मोबाइल नंबर और सेवा भरें';
  END IF;

  v_user_hash := pg_catalog.encode(extensions.digest(current_customer::text, 'sha256'), 'hex');
  IF NOT public.consume_api_rate_limit('customer-application-submit', v_user_hash, 10, 3600) THEN
    RAISE EXCEPTION 'एक घंटे में अधिकतम 10 आवेदन किए जा सकते हैं। कृपया बाद में प्रयास करें।';
  END IF;

  INSERT INTO public.applications (
    applicant_name, mobile, service, address, message, customer_user_id
  )
  VALUES (
    trim(p_applicant_name), p_mobile, trim(p_service),
    nullif(trim(coalesce(p_address, '')), ''),
    nullif(trim(coalesce(p_message, '')), ''), current_customer
  )
  RETURNING application_number INTO new_number;

  RETURN 'SK' || to_char(current_date, 'YYYY') || lpad(new_number::text, 4, '0');
END;
$function$;
