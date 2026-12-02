-- Close the legacy application RPC path for Pending/Blocked customer accounts.
-- The modern direct-application RPC already enforces account_status = 'Active'.
create or replace function public.submit_application(
  p_applicant_name text,
  p_mobile text,
  p_service text,
  p_address text,
  p_message text
)
returns text
language plpgsql
security definer
set search_path = ''
as $function$
declare
  new_number bigint;
  current_customer uuid;
  v_user_hash text;
begin
  current_customer := auth.uid();
  if current_customer is null then
    raise exception 'कृपया पहले Customer Login करें';
  end if;

  if not exists (
    select 1
    from public.customer_profiles cp
    where cp.user_id = current_customer
      and cp.account_status = 'Active'
  ) then
    raise exception 'केवल Active Customer Account ही आवेदन जमा कर सकता है।';
  end if;

  if p_applicant_name is null
     or length(trim(p_applicant_name)) not between 1 and 100
     or p_mobile is null
     or p_mobile !~ '^[0-9]{10}$'
     or p_service is null
     or length(trim(p_service)) not between 1 and 100
     or length(coalesce(p_address, '')) > 500
     or length(coalesce(p_message, '')) > 1000
  then
    raise exception 'कृपया सही नाम, मोबाइल नंबर और सेवा भरें';
  end if;

  v_user_hash := pg_catalog.encode(
    extensions.digest(current_customer::text, 'sha256'), 'hex'
  );
  if not public.consume_api_rate_limit(
    'customer-application-submit', v_user_hash, 10, 3600
  ) then
    raise exception 'एक घंटे में अधिकतम 10 आवेदन किए जा सकते हैं। कृपया बाद में प्रयास करें।';
  end if;

  insert into public.applications (
    applicant_name, mobile, service, address, message, customer_user_id
  )
  values (
    trim(p_applicant_name), p_mobile, trim(p_service),
    nullif(trim(coalesce(p_address, '')), ''),
    nullif(trim(coalesce(p_message, '')), ''),
    current_customer
  )
  returning application_number into new_number;

  return 'SK' || to_char(current_date, 'YYYY') || lpad(new_number::text, 4, '0');
end;
$function$;
