-- Prevent a staff expense from referencing a receipt outside its assigned application folder.
create or replace function public.staff_submit_application_expense(
 p_assignment_id uuid,p_category text,p_amount numeric,p_notes text default '',p_receipt_path text default null
) returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_app_id uuid; v_balance numeric(12,2); v_expense_id uuid;
begin
 if auth.uid() is null then raise exception 'Login required'; end if;
 if not exists(select 1 from public.staff_profiles sp where sp.user_id=auth.uid() and sp.active=true) then raise exception 'Active staff account required'; end if;
 if p_assignment_id is null or p_amount is null or p_amount<=0 or p_amount>100000 then raise exception 'Valid assignment and expense amount required'; end if;
 if length(trim(coalesce(p_category,'')))<2 or length(trim(coalesce(p_category,'')))>80 then raise exception 'Expense category is required'; end if;
 if length(coalesce(p_notes,''))>500 then raise exception 'Notes are too long'; end if;
 select wa.application_id into v_app_id from public.work_assignments wa where wa.id=p_assignment_id and wa.staff_user_id=auth.uid() for update;
 if not found then raise exception 'Assigned work not found'; end if;
 if p_receipt_path is not null and (length(p_receipt_path)>512 or left(p_receipt_path,length(v_app_id::text)+1)<>v_app_id::text||'/') then
  raise exception 'Receipt must belong to this assigned application';
 end if;
 insert into public.staff_wallets(staff_user_id,balance) values(auth.uid(),0) on conflict(staff_user_id) do nothing;
 update public.staff_wallets set balance=balance-p_amount,updated_at=now() where staff_user_id=auth.uid() and balance>=p_amount returning balance into v_balance;
 if not found then raise exception 'Staff Wallet balance is insufficient'; end if;
 insert into public.staff_application_expenses(assignment_id,application_id,staff_user_id,category,amount,notes,receipt_path)
 values(p_assignment_id,v_app_id,auth.uid(),trim(p_category),p_amount,trim(coalesce(p_notes,'')),nullif(trim(coalesce(p_receipt_path,'')),'')) returning id into v_expense_id;
 insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,description,source_assignment_id,created_by)
 values(auth.uid(),'admin_debit',p_amount,'debit','Customer application expense: '||trim(p_category)||' ['||v_expense_id::text||']',p_assignment_id,auth.uid());
 return jsonb_build_object('success',true,'expense_id',v_expense_id,'wallet_balance',v_balance);
end; $$;
