begin;

alter table public.work_assignments
  add column if not exists government_fee numeric(12,2) not null default 0 check (government_fee >= 0),
  add column if not exists work_fee numeric(12,2) not null default 0 check (work_fee >= 0),
  add column if not exists staff_reward_coins numeric(12,2) not null default 0 check (staff_reward_coins >= 0),
  add column if not exists approved_by uuid references auth.users(id),
  add column if not exists approved_at timestamptz,
  add column if not exists completion_document_id uuid references public.application_documents(id) on delete set null;

create or replace function public.admin_approve_staff_assignment(
  p_assignment_id uuid,
  p_final_document_id uuid
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_assignment public.work_assignments%rowtype;
  v_document public.application_documents%rowtype;
  v_balance numeric(12,2);
  v_reward numeric(12,2);
begin
  if not public.is_active_admin() then
    raise exception 'Only active Admin can approve staff work';
  end if;
  select * into v_assignment from public.work_assignments where id=p_assignment_id for update;
  if not found then raise exception 'Assigned work not found'; end if;
  if lower(coalesce(v_assignment.status,'')) in ('completed','done','closed') then
    raise exception 'यह काम पहले ही Approve और Close हो चुका है।';
  end if;
  if lower(coalesce(v_assignment.status,'')) not in ('returned','submitted','review') then
    raise exception 'Staff ने अभी Final Slip जमा नहीं की है।';
  end if;
  select * into v_document from public.application_documents
   where id=p_final_document_id and application_id=v_assignment.application_id
     and assignment_id=v_assignment.id and uploader_role='staff'
     and lower(coalesce(document_type,''))='final file' for update;
  if not found then raise exception 'इस काम की Staff Final Slip नहीं मिली।'; end if;
  if v_document.status='Approved' then raise exception 'Final Slip पहले ही Approve हो चुकी है।'; end if;
  v_reward:=coalesce(v_assignment.staff_reward_coins,0);
  if v_reward<=0 then raise exception 'पहले Admin Staff Reward Coins तय करे।'; end if;

  update public.application_documents set status='Approved',visible_to_customer=true,
    reviewed_by=auth.uid(),reviewed_at=now() where id=v_document.id;
  update public.work_assignments set status='Completed',completion_document_id=v_document.id,
    approved_by=auth.uid(),approved_at=now(),updated_at=now() where id=v_assignment.id;
  update public.applications set status='Done' where id=v_assignment.application_id;

  insert into public.staff_wallets(staff_user_id,balance) values(v_assignment.staff_user_id,0)
   on conflict(staff_user_id) do nothing;
  update public.staff_wallets set balance=balance+v_reward,updated_at=now()
   where staff_user_id=v_assignment.staff_user_id returning balance into v_balance;
  insert into public.staff_wallet_transactions(staff_user_id,transaction_type,amount,direction,
    description,source_assignment_id,created_by)
   values(v_assignment.staff_user_id,'commission',v_reward,'credit',
    'Admin approved completed customer application #'||v_assignment.application_id::text,
    v_assignment.id,auth.uid());
  return jsonb_build_object('success',true,'status','Completed','credited_coins',v_reward,
    'wallet_balance',v_balance,'approved_at',now());
end;
$$;
revoke all on function public.admin_approve_staff_assignment(uuid,uuid) from public,anon;
grant execute on function public.admin_approve_staff_assignment(uuid,uuid) to authenticated;
commit;