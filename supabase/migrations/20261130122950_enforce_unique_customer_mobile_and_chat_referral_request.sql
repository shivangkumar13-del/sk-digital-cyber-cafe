create unique index if not exists customer_profiles_mobile_unique_idx
 on public.customer_profiles(mobile) where mobile is not null;
create unique index if not exists customer_chat_threads_one_open_referral_per_referrer_idx
 on public.customer_chat_threads(customer_user_id,referred_customer_mobile)
 where customer_user_id is not null and referred_customer_mobile is not null and created_customer_user_id is null;
