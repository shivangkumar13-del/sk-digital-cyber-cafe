begin;

-- Harden the public request tracker: an unguessable request token is still
-- required, and the SECURITY DEFINER function must not inherit caller search_path.
create or replace function public.get_public_service_request(
  p_request_number text,
  p_request_token uuid
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_result jsonb;
begin
  select pg_catalog.jsonb_build_object(
    'request_number', r.request_number,
    'request_type', r.request_type,
    'service_name', r.service_name,
    'status', r.status,
    'created_at', r.created_at,
    'updated_at', r.updated_at
  )
  into v_result
  from public.public_service_requests as r
  where r.request_number = pg_catalog.upper(pg_catalog.btrim(coalesce(p_request_number, '')))
    and r.request_token = p_request_token;

  if v_result is null then
    raise exception 'अनुरोध नहीं मिला। Request Number और Tracking Token जाँचें।';
  end if;

  return v_result;
end;
$$;

-- This endpoint is intentionally public; access is protected by the paired
-- request number + random UUID token. Keep only the intended RPC grants.
revoke all on function public.get_public_service_request(text, uuid) from public;
revoke all on function public.get_public_service_request(text, uuid) from anon, authenticated;
grant execute on function public.get_public_service_request(text, uuid) to anon, authenticated;


-- Recheck the Special Staff category even when a row has a NULL category.
-- SQL NOT IN returns NULL for NULL input, so coalesce is required to fail closed.
create or replace function public.enforce_special_staff_shram_scope()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
  if public.is_active_admin() then
    if new.source_type = 'pending_documents'
       and new.status = 'Pending Documents' then
      return new;
    end if;
    if coalesce(new.service_category, '') not in (
      'shram_card','shram_renewal','shram_scheme','shram_correction'
    ) then
      raise exception 'Special Staff assignments must be Shram Vibhag work.';
    end if;
    return new;
  end if;

  if new.source_type = 'pending_documents'
     and new.status = 'Pending Documents' then
    return new;
  end if;

  if coalesce(new.service_category, '') not in (
    'shram_card',
    'shram_renewal',
    'shram_scheme',
    'shram_correction'
  ) then
    raise exception 'Special Staff can process only Shram Vibhag applications. Non-Shram records may remain in Pending Documents only.';
  end if;

  return new;
end;
$$;

revoke all on function public.enforce_special_staff_shram_scope() from public, anon, authenticated;

commit;
