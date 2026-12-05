create or replace function public.admin_approve_staff_assignment(p_assignment_id uuid, p_final_document_id uuid)
 returns jsonb
 language plpgsql
 security definer
 set search_path to ''
as $function$
declare
  v_assignment public.work_assignments%rowtype;
  v_document public.application_documents%rowtype;
  v_approved_at timestamptz := now();
begin
  if not public.is_active_admin() then
    raise exception 'Only active Admin can approve staff work';
  end if;

  select * into v_assignment
  from public.work_assignments
  where id = p_assignment_id
  for update;

  if not found then
    raise exception 'Assigned work not found';
  end if;

  if lower(coalesce(v_assignment.status, '')) in ('completed', 'done', 'closed') then
    raise exception 'यह काम पहले ही Approve और Close हो चुका है।';
  end if;

  if lower(coalesce(v_assignment.status, '')) not in ('returned', 'submitted', 'review', 'submitted for review') then
    raise exception 'Staff ने अभी Final Slip जमा नहीं की है।';
  end if;

  select * into v_document
  from public.application_documents
  where id = p_final_document_id
    and application_id = v_assignment.application_id
    and assignment_id = v_assignment.id
    and uploader_role = 'staff'
    and lower(coalesce(document_type, '')) in ('final file', 'final document')
  for update;

  if not found then
    raise exception 'इस काम की Staff Final Slip नहीं मिली।';
  end if;

  if v_document.status = 'Approved' then
    raise exception 'Final Slip पहले ही Approve हो चुकी है।';
  end if;

  update public.application_documents
  set status = 'Approved',
      visible_to_customer = true,
      reviewed_by = auth.uid(),
      reviewed_at = v_approved_at
  where id = v_document.id;

  update public.work_assignments
  set status = 'Completed',
      completion_document_id = v_document.id,
      approved_by = auth.uid(),
      approved_at = v_approved_at,
      updated_at = v_approved_at
  where id = v_assignment.id;

  update public.applications
  set status = 'Done'
  where id = v_assignment.application_id;

  update public.staff_document_intake_links
  set status = 'Approved',
      reviewed_by = auth.uid(),
      reviewed_at = v_approved_at,
      updated_at = v_approved_at,
      admin_note = ''
  where application_id = v_assignment.application_id
     or assignment_id = v_assignment.id;

  return jsonb_build_object(
    'success', true,
    'status', 'Completed',
    'approved_at', v_approved_at
  );
end;
$function$;

revoke all on function public.admin_approve_staff_assignment(uuid, uuid) from public, anon;
grant execute on function public.admin_approve_staff_assignment(uuid, uuid) to authenticated;
