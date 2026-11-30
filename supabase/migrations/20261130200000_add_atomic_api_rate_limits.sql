create table if not exists public.api_rate_limits (
  scope text not null,
  key_hash text not null,
  window_start timestamptz not null,
  hit_count integer not null default 0 check (hit_count >= 0),
  primary key (scope, key_hash, window_start)
);
alter table public.api_rate_limits enable row level security;
revoke all on table public.api_rate_limits from public, anon, authenticated;
grant select, insert, update, delete on table public.api_rate_limits to service_role;

create or replace function public.consume_api_rate_limit(
  p_scope text, p_key text, p_limit integer, p_window_seconds integer
) returns boolean
language plpgsql security definer set search_path = ''
as $function$
declare v_window_start timestamptz; v_count integer;
begin
  if p_scope is null or length(p_scope) < 1 or length(p_scope) > 60
     or p_key is null or length(p_key) < 16 or length(p_key) > 128
     or p_limit is null or p_limit < 1 or p_limit > 1000
     or p_window_seconds is null or p_window_seconds < 1 or p_window_seconds > 86400 then
    raise exception 'Invalid rate limit parameters';
  end if;
  v_window_start := pg_catalog.to_timestamp(floor(extract(epoch from pg_catalog.now()) / p_window_seconds) * p_window_seconds);
  insert into public.api_rate_limits(scope,key_hash,window_start,hit_count)
  values(p_scope,p_key,v_window_start,1)
  on conflict(scope,key_hash,window_start)
  do update set hit_count=public.api_rate_limits.hit_count+1
  returning hit_count into v_count;
  if random() < 0.01 then
    delete from public.api_rate_limits where window_start < pg_catalog.now() - interval '2 days';
  end if;
  return v_count <= p_limit;
end;
$function$;
revoke all on function public.consume_api_rate_limit(text,text,integer,integer) from public,anon,authenticated;
grant execute on function public.consume_api_rate_limit(text,text,integer,integer) to service_role;