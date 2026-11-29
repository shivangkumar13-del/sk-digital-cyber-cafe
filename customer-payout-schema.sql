-- Customer Bank / UPI payout methods and manual payout requests.
-- Applied to Supabase project vbanawzfmubiezizuntg as migration
-- 20261129172214_customer_payout_methods_and_requests.

create table if not exists public.customer_payout_methods (
  id uuid primary key default gen_random_uuid(),
  customer_user_id uuid not null references public.customer_profiles(user_id) on delete cascade,
  method_type text not null check (method_type in ('UPI','BANK')),
  account_holder_name text not null check (char_length(trim(account_holder_name)) between 2 and 120),
  upi_id text,
  bank_name text,
  account_number text,
  ifsc_code text,
  is_default boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint customer_payout_method_details_check check (
    (method_type = 'UPI' and upi_id is not null and upi_id ~* '^[a-z0-9._-]{2,256}@[a-z][a-z0-9.-]{1,63}$'
      and bank_name is null and account_number is null and ifsc_code is null)
    or
    (method_type = 'BANK' and bank_name is not null and char_length(trim(bank_name)) between 2 and 120
      and account_number is not null and account_number ~ '^[0-9]{6,20}$'
      and ifsc_code is not null and ifsc_code ~* '^[A-Z]{4}0[A-Z0-9]{6}$'
      and upi_id is null)
  )
);
create unique index if not exists customer_payout_methods_one_default_idx
 on public.customer_payout_methods(customer_user_id) where is_default = true;
create index if not exists customer_payout_methods_owner_idx
 on public.customer_payout_methods(customer_user_id, created_at desc);

create table if not exists public.customer_payout_requests (
  id uuid primary key default gen_random_uuid(),
  customer_user_id uuid not null references public.customer_profiles(user_id) on delete cascade,
  payout_method_id uuid not null references public.customer_payout_methods(id) on delete restrict,
  amount numeric(12,2) not null check (amount > 0 and amount <= 1000000),
  customer_note text check (customer_note is null or char_length(customer_note) <= 500),
  status text not null default 'Pending' check (status in ('Pending','Approved','Paid','Rejected','Cancelled')),
  admin_note text check (admin_note is null or char_length(admin_note) <= 500),
  transaction_reference text check (transaction_reference is null or char_length(transaction_reference) <= 120),
  processed_by uuid references auth.users(id),
  processed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint payout_request_paid_reference_check check (status <> 'Paid' or (transaction_reference is not null and processed_at is not null))
);
create index if not exists customer_payout_requests_owner_idx
 on public.customer_payout_requests(customer_user_id, created_at desc);
create index if not exists customer_payout_requests_status_idx
 on public.customer_payout_requests(status, created_at desc);

alter table public.customer_payout_methods enable row level security;
alter table public.customer_payout_requests enable row level security;

drop policy if exists customer_payout_methods_owner_select on public.customer_payout_methods;
create policy customer_payout_methods_owner_select on public.customer_payout_methods
 for select to authenticated using (customer_user_id = (select auth.uid()) or public.is_active_admin());
drop policy if exists customer_payout_methods_owner_insert on public.customer_payout_methods;
create policy customer_payout_methods_owner_insert on public.customer_payout_methods
 for insert to authenticated with check (
   customer_user_id = (select auth.uid())
   and exists (select 1 from public.customer_profiles cp where cp.user_id = (select auth.uid()))
 );
drop policy if exists customer_payout_methods_owner_update on public.customer_payout_methods;
create policy customer_payout_methods_owner_update on public.customer_payout_methods
 for update to authenticated using (customer_user_id = (select auth.uid()) or public.is_active_admin())
 with check (customer_user_id = (select auth.uid()) or public.is_active_admin());
drop policy if exists customer_payout_methods_owner_delete on public.customer_payout_methods;
create policy customer_payout_methods_owner_delete on public.customer_payout_methods
 for delete to authenticated using (customer_user_id = (select auth.uid()) or public.is_active_admin());

drop policy if exists customer_payout_requests_owner_select on public.customer_payout_requests;
create policy customer_payout_requests_owner_select on public.customer_payout_requests
 for select to authenticated using (customer_user_id = (select auth.uid()) or public.is_active_admin());
drop policy if exists customer_payout_requests_owner_insert on public.customer_payout_requests;
create policy customer_payout_requests_owner_insert on public.customer_payout_requests
 for insert to authenticated with check (
   customer_user_id = (select auth.uid())
   and status = 'Pending'
   and processed_by is null
   and processed_at is null
   and transaction_reference is null
   and exists (
     select 1 from public.customer_payout_methods pm
     where pm.id = payout_method_id and pm.customer_user_id = (select auth.uid())
   )
 );
drop policy if exists customer_payout_requests_admin_update on public.customer_payout_requests;
create policy customer_payout_requests_admin_update on public.customer_payout_requests
 for update to authenticated using (public.is_active_admin())
 with check (public.is_active_admin());

grant select, insert, update, delete on public.customer_payout_methods to authenticated;
grant select, insert, update on public.customer_payout_requests to authenticated;


-- Supporting indexes for payout foreign-key lookups.
create index if not exists customer_payout_requests_method_idx
 on public.customer_payout_requests(payout_method_id);
create index if not exists customer_payout_requests_processed_by_idx
 on public.customer_payout_requests(processed_by);
