-- Staff cash wallet: separate from customer wallet and existing customer payment receipts.
begin;
alter table public.staff_profiles add column if not exists commission_rate numeric(5,2) not null default 10 check (commission_rate>=0 and commission_rate<=100);
alter table public.staff_profiles add column if not exists mobile text;

create table if not exists public.staff_wallets (
 staff_user_id uuid primary key references public.staff_profiles(user_id) on delete cascade,
 balance numeric(12,2) not null default 0 check(balance>=0),
 updated_at timestamptz not null default now()
);
create table if not exists public.staff_wallet_transactions (
 id uuid primary key default gen_random_uuid(),
 staff_user_id uuid not null references public.staff_profiles(user_id) on delete restrict,
 transaction_type text not null check(transaction_type in ('commission','admin_credit','admin_debit','withdrawal','withdrawal_reversal')),
 amount numeric(12,2) not null check(amount>0),
 direction text not null check(direction in ('credit','debit')),
 description text not null default '',
 source_work_id uuid null references public.work_entries(id) on delete set null,
 created_by uuid null,
 created_at timestamptz not null default now()
);
create unique index if not exists staff_wallet_one_commission_per_work on public.staff_wallet_transactions(source_work_id) where transaction_type='commission' and source_work_id is not null;
create index if not exists staff_wallet_tx_staff_created on public.staff_wallet_transactions(staff_user_id,created_at desc);
create table if not exists public.staff_wallet_withdrawals (
 id uuid primary key default gen_random_uuid(),
 staff_user_id uuid not null references public.staff_profiles(user_id) on delete restrict,
 amount numeric(12,2) not null check(amount>0),
 payout_details text not null,
 status text not null default 'Pending' check(status in ('Pending','Approved','Paid','Rejected','Cancelled')),
 admin_note text, transaction_reference text, processed_by uuid,
 created_at timestamptz not null default now(), processed_at timestamptz
);
create index if not exists staff_wallet_withdrawals_status_created on public.staff_wallet_withdrawals(status,created_at desc);

alter table public.staff_wallets enable row level security;
alter table public.staff_wallet_transactions enable row level security;
alter table public.staff_wallet_withdrawals enable row level security;
drop policy if exists "Staff read own wallet" on public.staff_wallets;
create policy "Staff read own wallet" on public.staff_wallets for select to authenticated using(staff_user_id=auth.uid() or public.is_active_admin());
drop policy if exists "Staff read own wallet transactions" on public.staff_wallet_transactions;
create policy "Staff read own wallet transactions" on public.staff_wallet_transactions for select to authenticated using(staff_user_id=auth.uid() or public.is_active_admin());
drop policy if exists "Staff read own wallet withdrawals" on public.staff_wallet_withdrawals;
create policy "Staff read own wallet withdrawals" on public.staff_wallet_withdrawals for select to authenticated using(staff_user_id=auth.uid() or public.is_active_admin());
revoke all on public.staff_wallets from anon,authenticated; grant select on public.staff_wallets to authenticated;
revoke all on public.staff_wallet_transactions from anon,authenticated; grant select on public.staff_wallet_transactions to authenticated;
revoke all on public.staff_wallet_withdrawals from anon,authenticated; grant select on public.staff_wallet_withdrawals to authenticated;

create or replace function public.staff_wallet_apply_commission()
returns trigger language plpgsql security definer set search_path=''
as $$
declare v_rate numeric(5,2); v_amount numeric(12,2); v_tx uuid;
begin
 if new.status='Done' and (tg_op='INSERT' or old.status is distinct from 'Done') then
  select coalesce(commission_rate,10) into v_rate from public.staff_profiles where user_id=new.staff_user_id and active=true;
  if found and v_rate>0 then
   v_amount=round(greatest(coalesce(new.total_fee,0),0)*v_rate/100,2);
   if v_amount>0 then
    insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,source_work_id)
    values(new.staff_user_id,'commission',v_amount,'credit','काम पूरा होने पर Commission ('||v_rate||'%)',new.id)
    on conflict(source_work_id) where transaction_type='commission' and source_work_id is not null do nothing returning id into v_tx;
    if v_tx is not null then
     insert into public.staff_wallets(staff_user_id,balance,updated_at) values(new.staff_user_id,v_amount,now())
     on conflict(staff_user_id) do update set balance=public.staff_wallets.balance+excluded.balance,updated_at=now();
    end if;
   end if;
  end if;
 end if;
 return new;
end;
$$;
drop trigger if exists trg_staff_wallet_commission on public.work_entries;
create trigger trg_staff_wallet_commission after insert or update of status on public.work_entries for each row execute function public.staff_wallet_apply_commission();

create or replace function public.staff_wallet_admin_adjust(p_staff_user_id uuid,p_amount numeric,p_direction text,p_description text)
returns jsonb language plpgsql security definer set search_path=''
as $$
declare v_balance numeric(12,2);
begin
 if not public.is_active_admin() then raise exception 'Admin access required'; end if;
 if p_staff_user_id is null or p_amount is null or p_amount<=0 then raise exception 'Valid staff and amount required'; end if;
 if p_direction not in ('credit','debit') then raise exception 'Invalid direction'; end if;
 if length(trim(coalesce(p_description,'')))=0 then raise exception 'Description required'; end if;
 if not exists(select 1 from public.staff_profiles where user_id=p_staff_user_id and active=true) then raise exception 'Active staff not found'; end if;
 insert into public.staff_wallets(staff_user_id,balance) values(p_staff_user_id,0) on conflict do nothing;
 if p_direction='debit' then
  update public.staff_wallets set balance=balance-p_amount,updated_at=now() where staff_user_id=p_staff_user_id and balance>=p_amount returning balance into v_balance;
  if not found then raise exception 'Insufficient wallet balance'; end if;
 else
  update public.staff_wallets set balance=balance+p_amount,updated_at=now() where staff_user_id=p_staff_user_id returning balance into v_balance;
 end if;
 insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,created_by)
 values(p_staff_user_id,case when p_direction='credit' then 'admin_credit' else 'admin_debit' end,p_amount,p_direction,trim(p_description),auth.uid());
 return jsonb_build_object('success',true,'balance',v_balance);
end;
$$;

create or replace function public.staff_wallet_request_withdrawal(p_amount numeric,p_payout_details text)
returns uuid language plpgsql security definer set search_path=''
as $$
declare v_id uuid; v_balance numeric(12,2);
begin
 if auth.uid() is null then raise exception 'Login required'; end if;
 if p_amount is null or p_amount<=0 then raise exception 'Valid amount required'; end if;
 if length(trim(coalesce(p_payout_details,'')))<5 then raise exception 'Bank or UPI payout details required'; end if;
 if not exists(select 1 from public.staff_profiles where user_id=auth.uid() and active=true) then raise exception 'Active staff account required'; end if;
 insert into public.staff_wallets(staff_user_id,balance) values(auth.uid(),0) on conflict do nothing;
 update public.staff_wallets set balance=balance-p_amount,updated_at=now() where staff_user_id=auth.uid() and balance>=p_amount returning balance into v_balance;
 if not found then raise exception 'Wallet balance is insufficient'; end if;
 insert into public.staff_wallet_withdrawals(staff_user_id,amount,payout_details) values(auth.uid(),p_amount,trim(p_payout_details)) returning id into v_id;
 insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,created_by) values(auth.uid(),'withdrawal',p_amount,'debit','Withdrawal request submitted',auth.uid());
 return v_id;
end;
$$;

create or replace function public.staff_wallet_admin_process_withdrawal(p_request_id uuid,p_action text,p_admin_note text default null,p_transaction_reference text default null)
returns jsonb language plpgsql security definer set search_path=''
as $$
declare r public.staff_wallet_withdrawals%rowtype; v_balance numeric(12,2);
begin
 if not public.is_active_admin() then raise exception 'Admin access required'; end if;
 select * into r from public.staff_wallet_withdrawals where id=p_request_id for update;
 if not found then raise exception 'Withdrawal request not found'; end if;
 if r.status<>'Pending' then raise exception 'Request already processed'; end if;
 if p_action not in ('Paid','Rejected') then raise exception 'Invalid action'; end if;
 if p_action='Paid' and length(trim(coalesce(p_transaction_reference,'')))<3 then raise exception 'Payment UTR/reference required'; end if;
 if p_action='Rejected' then
  update public.staff_wallets set balance=balance+r.amount,updated_at=now() where staff_user_id=r.staff_user_id returning balance into v_balance;
  insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,created_by) values(r.staff_user_id,'withdrawal_reversal',r.amount,'credit','Withdrawal rejected/refunded',auth.uid());
 end if;
 update public.staff_wallet_withdrawals set status=p_action,admin_note=nullif(trim(coalesce(p_admin_note,'')),''),transaction_reference=nullif(trim(coalesce(p_transaction_reference,'')),''),processed_by=auth.uid(),processed_at=now() where id=p_request_id;
 return jsonb_build_object('success',true,'status',p_action);
end;
$$;

alter table public.staff_wallet_transactions add column if not exists source_assignment_id uuid references public.work_assignments(id) on delete set null;
create unique index if not exists staff_wallet_one_commission_per_assignment on public.staff_wallet_transactions(source_assignment_id) where transaction_type='commission' and source_assignment_id is not null;
create or replace function public.staff_wallet_apply_assignment_commission()
returns trigger language plpgsql security definer set search_path=''
as $
declare v_rate numeric(5,2); v_fee numeric(12,2); v_amount numeric(12,2); v_staff uuid; v_tx uuid;
begin
 if new.status='Completed' and old.status is distinct from 'Completed' then
  select wa.staff_user_id,coalesce(sp.commission_rate,10),coalesce(s.charge,0)
   into v_staff,v_rate,v_fee
   from public.work_assignments wa
   join public.staff_profiles sp on sp.user_id=wa.staff_user_id and sp.active=true
   join public.applications a on a.id=wa.application_id
   left join public.services s on lower(trim(s.name))=lower(trim(a.service)) and s.active=true
   where wa.id=new.id;
  if found and v_rate>0 and v_fee>0 then
   v_amount=round(v_fee*v_rate/100,2);
   if v_amount>0 then
    insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,source_assignment_id)
    values(v_staff,'commission',v_amount,'credit','Admin द्वारा Application Complete होने पर Commission ('||v_rate||'%)',new.id)
    on conflict(source_assignment_id) where transaction_type='commission' and source_assignment_id is not null do nothing returning id into v_tx;
    if v_tx is not null then
     insert into public.staff_wallets(staff_user_id,balance,updated_at) values(v_staff,v_amount,now())
     on conflict(staff_user_id) do update set balance=public.staff_wallets.balance+excluded.balance,updated_at=now();
    end if;
   end if;
  end if;
 end if;
 return new;
end;
$;
drop trigger if exists trg_staff_wallet_assignment_commission on public.work_assignments;
create trigger trg_staff_wallet_assignment_commission after update of status on public.work_assignments for each row execute function public.staff_wallet_apply_assignment_commission();

grant execute on function public.staff_wallet_admin_adjust(uuid,numeric,text,text) to authenticated;
grant execute on function public.staff_wallet_request_withdrawal(numeric,text) to authenticated;
grant execute on function public.staff_wallet_admin_process_withdrawal(uuid,text,text,text) to authenticated;
commit;
