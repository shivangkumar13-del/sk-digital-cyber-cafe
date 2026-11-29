drop policy if exists "Master admin full access" on public.payment_settings;
drop policy if exists customer_read_active_payment_settings on public.payment_settings;
create policy payment_settings_select_admin_or_active on public.payment_settings for select to authenticated using (active=true or (select public.is_active_admin()));
create policy payment_settings_admin_insert on public.payment_settings for insert to authenticated with check ((select public.is_active_admin()));
create policy payment_settings_admin_update on public.payment_settings for update to authenticated using ((select public.is_active_admin())) with check ((select public.is_active_admin()));
create policy payment_settings_admin_delete on public.payment_settings for delete to authenticated using ((select public.is_active_admin()));