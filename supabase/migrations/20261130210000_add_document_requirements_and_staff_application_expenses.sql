-- Admin-managed required documents and staff expense controls.
-- Applied to the linked Supabase project in the same release.
begin;

create table if not exists public.application_required_documents (
 id uuid primary key default gen_random_uuid(),
 service_name text not null check(length(trim(service_name)) between 2 and 120),
 document_name text not null check(length(trim(document_name)) between 2 and 120),
 is_required boolean not null default true,
 active boolean not null default true,
 sort_order integer not null default 0,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create unique index if not exists application_required_documents_unique_name
 on public.application_required_documents (lower(trim(service_name)), lower(trim(document_name)));
create index if not exists application_required_documents_service_active
 on public.application_required_documents (lower(trim(service_name)), active, sort_order);
alter table public.application_required_documents enable row level security;
drop policy if exists "Public read active application document requirements" on public.application_required_documents;
create policy "Public read active application document requirements"
 on public.application_required_documents for select to anon, authenticated using (active = true or public.is_active_admin());
drop policy if exists "Admin manage application document requirements" on public.application_required_documents;
create policy "Admin manage application document requirements"
 on public.application_required_documents for all to authenticated using (public.is_active_admin()) with check (public.is_active_admin());
revoke all on public.application_required_documents from anon, authenticated;
grant select on public.application_required_documents to anon, authenticated;
grant insert, update, delete on public.application_required_documents to authenticated;

create table if not exists public.staff_application_expenses (
 id uuid primary key default gen_random_uuid(),
 assignment_id uuid not null references public.work_assignments(id) on delete restrict,
 application_id uuid not null references public.applications(id) on delete restrict,
 staff_user_id uuid not null references public.staff_profiles(user_id) on delete restrict,
 category text not null check(length(trim(category)) between 2 and 80),
 amount numeric(12,2) not null check(amount > 0),
 notes text not null default '' check(length(notes) <= 500),
 receipt_path text,
 status text not null default 'Pending' check(status in ('Pending','Approved','Rejected')),
 admin_note text,
 reviewed_by uuid,
 reviewed_at timestamptz,
 created_at timestamptz not null default now()
);
create index if not exists staff_application_expenses_assignment_created on public.staff_application_expenses(assignment_id, created_at desc);
create index if not exists staff_application_expenses_staff_created on public.staff_application_expenses(staff_user_id, created_at desc);
create index if not exists staff_application_expenses_status_created on public.staff_application_expenses(status, created_at desc);
alter table public.staff_application_expenses enable row level security;
drop policy if exists "Staff read own application expenses" on public.staff_application_expenses;
create policy "Staff read own application expenses" on public.staff_application_expenses for select to authenticated
 using (staff_user_id = (select auth.uid()) and exists (select 1 from public.staff_profiles sp where sp.user_id = (select auth.uid()) and sp.active = true));
drop policy if exists "Admin read all application expenses" on public.staff_application_expenses;
create policy "Admin read all application expenses" on public.staff_application_expenses for select to authenticated using (public.is_active_admin());
revoke all on public.staff_application_expenses from anon, authenticated;
grant select on public.staff_application_expenses to authenticated;

create or replace function public.staff_submit_application_expense(p_assignment_id uuid,p_category text,p_amount numeric,p_notes text default '',p_receipt_path text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_app_id uuid; v_balance numeric(12,2); v_expense_id uuid;
begin
 if auth.uid() is null then raise exception 'Login required'; end if;
 if not exists(select 1 from public.staff_profiles sp where sp.user_id=auth.uid() and sp.active=true) then raise exception 'Active staff account required'; end if;
 if p_assignment_id is null or p_amount is null or p_amount <= 0 or p_amount > 100000 then raise exception 'Valid assignment and expense amount required'; end if;
 if length(trim(coalesce(p_category,''))) < 2 or length(trim(coalesce(p_category,''))) > 80 then raise exception 'Expense category is required'; end if;
 if length(coalesce(p_notes,'')) > 500 then raise exception 'Notes are too long'; end if;
 select wa.application_id into v_app_id from public.work_assignments wa where wa.id=p_assignment_id and wa.staff_user_id=auth.uid() for update;
 if not found then raise exception 'Assigned work not found'; end if;
 insert into public.staff_wallets(staff_user_id,balance) values(auth.uid(),0) on conflict(staff_user_id) do nothing;
 update public.staff_wallets set balance=balance-p_amount,updated_at=now() where staff_user_id=auth.uid() and balance >= p_amount returning balance into v_balance;
 if not found then raise exception 'Staff Wallet balance is insufficient'; end if;
 insert into public.staff_application_expenses(assignment_id,application_id,staff_user_id,category,amount,notes,receipt_path)
 values(p_assignment_id,v_app_id,auth.uid(),trim(p_category),p_amount,trim(coalesce(p_notes,'')),nullif(trim(coalesce(p_receipt_path,'')),'')) returning id into v_expense_id;
 insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,source_assignment_id,created_by)
 values(auth.uid(),'admin_debit',p_amount,'debit','Customer application expense: '||trim(p_category)||' ['||v_expense_id::text||']',p_assignment_id,auth.uid());
 return jsonb_build_object('success',true,'expense_id',v_expense_id,'wallet_balance',v_balance);
end; $$;

create or replace function public.admin_review_application_expense(p_expense_id uuid,p_action text,p_admin_note text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare r public.staff_application_expenses%rowtype; v_balance numeric(12,2);
begin
 if not public.is_active_admin() then raise exception 'Admin access required'; end if;
 if p_action not in ('Approved','Rejected') then raise exception 'Invalid review action'; end if;
 select * into r from public.staff_application_expenses where id=p_expense_id for update;
 if not found then raise exception 'Expense record not found'; end if;
 if r.status <> 'Pending' then raise exception 'Expense already reviewed'; end if;
 if p_action='Rejected' then
  update public.staff_wallets set balance=balance+r.amount,updated_at=now() where staff_user_id=r.staff_user_id returning balance into v_balance;
  if not found then insert into public.staff_wallets(staff_user_id,balance) values(r.staff_user_id,r.amount) returning balance into v_balance; end if;
  insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,source_assignment_id,created_by)
  values(r.staff_user_id,'withdrawal_reversal',r.amount,'credit','Rejected application expense refunded ['||r.id::text||']',r.assignment_id,auth.uid());
 end if;
 update public.staff_application_expenses set status=p_action,admin_note=nullif(trim(coalesce(p_admin_note,'')),''),reviewed_by=auth.uid(),reviewed_at=now() where id=p_expense_id;
 return jsonb_build_object('success',true,'status',p_action,'wallet_balance',v_balance);
end; $$;
revoke all on function public.staff_submit_application_expense(uuid,text,numeric,text,text) from public, anon;
grant execute on function public.staff_submit_application_expense(uuid,text,numeric,text,text) to authenticated;
revoke all on function public.admin_review_application_expense(uuid,text,text) from public, anon;
grant execute on function public.admin_review_application_expense(uuid,text,text) to authenticated;
commit;
