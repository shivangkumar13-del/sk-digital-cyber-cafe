alter table public.referral_program_settings
 drop constraint if exists referral_program_settings_qualifying_event_check;
alter table public.referral_program_settings
 add constraint referral_program_settings_qualifying_event_check
 check (qualifying_event in ('first_application_admin_verified','first_customer_login_active'));
update public.referral_program_settings
set qualifying_event='first_customer_login_active',reward_coins=20,enabled=true,updated_at=now()
where id=1;
