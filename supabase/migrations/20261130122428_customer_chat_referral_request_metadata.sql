alter table public.customer_chat_threads
 add column if not exists referred_customer_name text,
 add column if not exists referred_customer_mobile text,
 add column if not exists created_customer_user_id uuid references public.customer_profiles(user_id) on delete set null;
alter table public.customer_chat_threads
 drop constraint if exists customer_chat_threads_referred_customer_name_check,
 drop constraint if exists customer_chat_threads_referred_customer_mobile_check;
alter table public.customer_chat_threads
 add constraint customer_chat_threads_referred_customer_name_check check(referred_customer_name is null or char_length(trim(referred_customer_name)) between 2 and 100),
 add constraint customer_chat_threads_referred_customer_mobile_check check(referred_customer_mobile is null or referred_customer_mobile ~ '^[6-9][0-9]{9}$');
create index if not exists customer_chat_threads_referral_requests_idx
 on public.customer_chat_threads(last_message_at desc)
 where customer_user_id is not null and referred_customer_name is not null and created_customer_user_id is null;
