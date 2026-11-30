-- Keep application completion and customer-visible final documents Admin-only.
begin;
create or replace function public.guard_application_approval_by_admin()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
 if new.status='Done' and old.status is distinct from 'Done' and not public.is_active_admin() then
  raise exception 'Only an active Admin can mark an application Done';
 end if;
 return new;
end; $$;
drop trigger if exists trg_guard_application_approval_by_admin on public.applications;
create trigger trg_guard_application_approval_by_admin before update of status on public.applications
for each row execute function public.guard_application_approval_by_admin();

create or replace function public.guard_staff_document_review_fields()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
 if new.uploader_role='staff' and not public.is_active_admin() then
  if new.uploaded_by is distinct from auth.uid() then raise exception 'Staff document uploader mismatch'; end if;
  if new.visible_to_customer then raise exception 'Only Admin can make documents visible to customers'; end if;
  if new.status not in ('Pending','Submitted') then raise exception 'Staff documents must be submitted for Admin review'; end if;
  if new.reviewed_by is not null or new.reviewed_at is not null then raise exception 'Staff cannot set Admin review fields'; end if;
  if not exists(select 1 from public.work_assignments wa join public.staff_profiles sp on sp.user_id=wa.staff_user_id and sp.active=true
   where wa.id=new.assignment_id and wa.application_id=new.application_id and wa.staff_user_id=auth.uid()) then
   raise exception 'Document must belong to the staff member assigned to this application';
  end if;
 elsif new.uploader_role='admin' and not public.is_active_admin() then
  raise exception 'Only Admin can upload Admin documents';
 end if;
 return new;
end; $$;
drop trigger if exists trg_guard_staff_document_review_fields on public.application_documents;
create trigger trg_guard_staff_document_review_fields before insert or update on public.application_documents
for each row execute function public.guard_staff_document_review_fields();
revoke all on function public.guard_application_approval_by_admin() from public,anon,authenticated;
revoke all on function public.guard_staff_document_review_fields() from public,anon,authenticated;
commit;
