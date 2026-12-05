begin;

-- The Admin assignment UI updates an application's single assignment rather
-- than creating parallel assignments. Enforce that invariant to prevent
-- duplicate staff compensation for one application.
create unique index if not exists work_assignments_one_per_application_idx
  on public.work_assignments(application_id);
create unique index if not exists staff_fee_payables_one_per_application_idx
  on public.staff_fee_payables(application_id);

create table if not exists public.staff_fee_payable_audit (
  id bigint generated always as identity primary key,
  payable_id uuid not null references public.staff_fee_payables(id) on delete restrict,
  action text not null check (action in ('approved','paid')),
  old_status text not null,
  new_status text not null,
  actor_user_id uuid not null references auth.users(id),
  created_at timestamptz not null default now()
);
alter table public.staff_fee_payable_audit enable row level security;
drop policy if exists "Admins read staff fee payable audit" on public.staff_fee_payable_audit;
create policy "Admins read staff fee payable audit"
  on public.staff_fee_payable_audit for select to authenticated
  using (public.is_active_admin());
revoke all on public.staff_fee_payable_audit from anon, authenticated;
grant select on public.staff_fee_payable_audit to authenticated;

create or replace function public.admin_review_staff_fee_payable(
  p_payable_id uuid,
  p_action text
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_status text;
  v_assignment_status text;
  v_amount numeric(12,2);
  v_new_status text;
begin
  if not public.is_active_admin() then
    raise exception 'Only active Admin can approve or mark Staff Fee paid';
  end if;
  if p_action is null or p_action not in ('approve','pay') then
    raise exception 'Action must be approve or pay';
  end if;

  select p.status, p.amount, wa.status
    into v_status, v_amount, v_assignment_status
  from public.staff_fee_payables p
  join public.work_assignments wa on wa.id=p.assignment_id
  where p.id=p_payable_id
  for update of p;
  if not found then raise exception 'Staff Fee payable not found'; end if;
  if v_amount <= 0 then raise exception 'Staff Fee amount must be greater than zero'; end if;

  if p_action='approve' then
    if v_status <> 'pending' then raise exception 'Only pending Staff Fee can be approved'; end if;
    if coalesce(v_assignment_status,'') not in ('Completed','Done','Closed') then
      raise exception 'Staff Fee can be approved only after Admin completes the assigned work';
    end if;
    v_new_status := 'approved';
    update public.staff_fee_payables
      set status='approved', approved_by=auth.uid(), approved_at=now()
      where id=p_payable_id;
  else
    if v_status <> 'approved' then raise exception 'Approve the Staff Fee before marking it paid'; end if;
    v_new_status := 'paid';
    update public.staff_fee_payables
      set status='paid', paid_at=now()
      where id=p_payable_id;
  end if;

  insert into public.staff_fee_payable_audit(
    payable_id,action,old_status,new_status,actor_user_id
  ) values (
    p_payable_id,
    case when p_action='approve' then 'approved' else 'paid' end,
    v_status,v_new_status,auth.uid()
  );

  return jsonb_build_object('success',true,'status',v_new_status);
end;
$$;
revoke all on function public.admin_review_staff_fee_payable(uuid,text) from public,anon;
grant execute on function public.admin_review_staff_fee_payable(uuid,text) to authenticated;

commit;
