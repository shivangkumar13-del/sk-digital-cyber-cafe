create or replace function public.touch_customer_chat_thread()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
  update public.customer_chat_threads
  set last_message_at = new.created_at,
      updated_at = pg_catalog.now()
  where id = new.thread_id;

  return new;
end;
$function$;

revoke all on function public.touch_customer_chat_thread() from public;
revoke all on function public.touch_customer_chat_thread() from anon;
revoke all on function public.touch_customer_chat_thread() from authenticated;
