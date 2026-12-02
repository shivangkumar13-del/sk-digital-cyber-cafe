-- Public tracking returns only application status, but five-digit codes have a small search space.
-- Add a per-client-IP limit in addition to the per-code limit to prevent code enumeration.
create or replace function public.track_direct_application(p_tracking_token text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_app record;
  v_code_hash text;
  v_client_ip text;
  v_ip_hash text;
begin
  if p_tracking_token is null or p_tracking_token !~ '^[0-9]{5}$' then
    return pg_catalog.jsonb_build_object('success', false, 'message', 'गलत 5 अंकों का Tracking Code या आवेदन नहीं मिला');
  end if;

  v_client_ip := nullif(trim(
    current_setting('request.headers', true)::jsonb ->> 'cf-connecting-ip'
  ), '');
  if v_client_ip is null then
    return pg_catalog.jsonb_build_object(
      'success', false,
      'message', 'Tracking सेवा अभी उपलब्ध नहीं है। कृपया कुछ देर बाद प्रयास करें।'
    );
  end if;

  v_ip_hash := pg_catalog.encode(
    extensions.digest(v_client_ip, 'sha256'), 'hex'
  );
  if not public.consume_api_rate_limit(
    'direct-application-track-ip', v_ip_hash, 20, 60
  ) then
    return pg_catalog.jsonb_build_object(
      'success', false,
      'message', 'इस नेटवर्क से बहुत अधिक Tracking प्रयास हुए हैं। एक मिनट बाद फिर प्रयास करें।'
    );
  end if;

  v_code_hash := pg_catalog.encode(
    extensions.digest(p_tracking_token, 'sha256'),
    'hex'
  );
  if not public.consume_api_rate_limit(
    'direct-application-track-code', v_code_hash, 5, 60
  ) then
    return pg_catalog.jsonb_build_object(
      'success', false,
      'message', 'इस Tracking Code पर बहुत अधिक प्रयास हुए हैं। कृपया एक मिनट बाद फिर प्रयास करें।'
    );
  end if;

  select status
  into v_app
  from public.applications
  where tracking_code = p_tracking_token
  limit 1;

  if not found then
    return pg_catalog.jsonb_build_object(
      'success', false,
      'message', 'गलत Tracking Code या आवेदन नहीं मिला'
    );
  end if;

  return pg_catalog.jsonb_build_object(
    'success', true,
    'status', v_app.status
  );
end;
$function$;

revoke all on function public.track_direct_application(text) from public;
grant execute on function public.track_direct_application(text) to anon, authenticated;
