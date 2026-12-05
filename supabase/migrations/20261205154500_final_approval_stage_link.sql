begin;

-- When Admin approves the staff's final file through the existing secure RPC,
-- record a distinct final stage and link the approved file to it.
create or replace function public.record_approved_final_application_stage()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_stage_id uuid;
  v_number integer;
begin
  if old.status is distinct from new.status
     and new.status = 'Approved'
     and new.visible_to_customer = true
     and lower(coalesce(new.document_type,'')) in ('final file','final document')
     and new.stage_id is null then

    select coalesce(max(stage_number),0)+1 into v_number
    from public.application_stages
    where application_id=new.application_id;

    insert into public.application_stages(
      application_id,stage_number,stage_type,title,status,notes,
      visible_to_customer,created_by
    ) values (
      new.application_id,v_number,'final','अंतिम प्रमाण पत्र / Final File',
      'completed','Admin द्वारा अंतिम दस्तावेज़ स्वीकृत किया गया।',
      true,new.reviewed_by
    ) returning id into v_stage_id;

    update public.application_documents
      set stage_id=v_stage_id
      where id=new.id;

    insert into public.application_stage_events(
      stage_id,event_type,new_status,note,actor_user_id
    ) values (
      v_stage_id,'created','completed',
      'Admin approval के बाद Final File ग्राहक के लिए उपलब्ध है।',
      new.reviewed_by
    );
  end if;
  return new;
end;
$$;

revoke all on function public.record_approved_final_application_stage() from public,anon,authenticated;
drop trigger if exists trg_record_approved_final_application_stage on public.application_documents;
create trigger trg_record_approved_final_application_stage
after update of status on public.application_documents
for each row execute function public.record_approved_final_application_stage();

commit;
