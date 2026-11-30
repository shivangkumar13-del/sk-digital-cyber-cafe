alter table public.customer_profiles
  add column if not exists customer_login_id text;

create unique index if not exists customer_profiles_customer_login_id_uidx
  on public.customer_profiles (lower(customer_login_id))
  where customer_login_id is not null;

drop policy if exists "Public can read customer login WhatsApp setting" on public.site_settings;
create policy "Public can read customer login WhatsApp setting"
  on public.site_settings
  for select
  to anon, authenticated
  using (setting_key = 'customer_login_whatsapp');
