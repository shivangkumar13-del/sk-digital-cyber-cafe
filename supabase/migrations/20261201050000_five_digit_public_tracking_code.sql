-- Public five-digit tracking code reveals status only.
-- The 64-character secret token remains private and continues to protect document access.
create or replace function public.track_direct_application(p_tracking_token text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_app record;
  v_code_hash text;
begin
  if p_tracking_token is null or p_tracking_token !~ '^[0-9]{5}$' then
    return pg_catalog.jsonb_build_object('success', false, 'message', 'गलत 5 अंकों का Tracking Code या आवेदन नहीं मिला');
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
      'message', 'इस Tracking Code पर बहुत अधिक प्रयास हुए हैं। एक मिनट बाद फिर प्रयास करें।'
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
