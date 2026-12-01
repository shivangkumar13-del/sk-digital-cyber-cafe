-- Customer applications must be submitted from an authenticated, active Customer Account.
create or replace function public.submit_direct_application(
  p_applicant_name text,
  p_mobile text,
  p_service text,
  p_address text default null,
  p_message text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_token text;
  v_token_hash text;
  v_tracking_code text;
  v_application_id uuid;
  v_application_number bigint;
  v_customer_user_id uuid := auth.uid();
  v_mobile_hash text;
begin
  if v_customer_user_id is null then
    raise exception 'आवेदन जमा करने के लिए पहले Customer Login करें।';
  end if;

  select p.user_id into v_customer_user_id
  from public.customer_profiles p
  where p.user_id = auth.uid()
    and p.account_status = 'Active'
  limit 1;

  if v_customer_user_id is null then
    raise exception 'Active Customer Account जरूरी है। कृपया Customer Login जाँचें।';
  end if;

  if p_applicant_name is null
     or length(btrim(p_applicant_name)) not between 1 and 100
     or p_mobile is null
     or p_mobile !~ '^[0-9]{10}$'
     or p_service is null
     or length(btrim(p_service)) not between 1 and 100
     or length(coalesce(p_address, '')) > 500
     or length(coalesce(p_message, '')) > 1000
  then
    raise exception 'कृपया सही जानकारी भरें';
  end if;

  v_mobile_hash := pg_catalog.encode(extensions.digest(p_mobile, 'sha256'), 'hex');

  if not public.consume_api_rate_limit('direct-application-mobile', v_mobile_hash, 5, 3600) then
    return pg_catalog.jsonb_build_object(
      'success', false,
      'message', 'इस मोबाइल नंबर से एक घंटे में अधिकतम 5 आवेदन किए जा सकते हैं। कृपया बाद में प्रयास करें।'
    );
  end if;

  v_token := pg_catalog.encode(extensions.gen_random_bytes(32), 'hex');
  v_token_hash := pg_catalog.encode(extensions.digest(v_token, 'sha256'), 'hex');

  loop
    v_tracking_code := (10000 + floor(pg_catalog.random() * 90000)::integer)::text;
    insert into public.applications (
      applicant_name, mobile, service, address, message, status,
      staff_user_id, customer_user_id, tracking_token_hash, tracking_code
    )
    values (
      btrim(p_applicant_name), p_mobile, btrim(p_service),
      nullif(btrim(coalesce(p_address, '')), ''),
      nullif(btrim(coalesce(p_message, '')), ''),
      'Pending Verification', null, v_customer_user_id, v_token_hash, v_tracking_code
    )
    on conflict (tracking_code) where tracking_code is not null do nothing
    returning id, application_number into v_application_id, v_application_number;
    exit when v_application_id is not null;
  end loop;

  return pg_catalog.jsonb_build_object(
    'success', true,
    'application_id', v_application_id,
    'application_number', v_application_number,
    'tracking_code', v_tracking_code,
    'tracking_token', v_token,
    'status', 'Pending Verification'
  );
end;
$function$;

revoke all on function public.submit_direct_application(text,text,text,text,text) from public, anon;
grant execute on function public.submit_direct_application(text,text,text,text,text) to authenticated;
