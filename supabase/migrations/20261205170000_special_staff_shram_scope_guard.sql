begin;

-- Special Staff is a Shram-only work role. A generic pending-document queue
-- remains available, but it cannot be submitted as a non-Shram application.
create or replace function public.enforce_special_staff_shram_scope()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
  -- Admin may review/route a generic pending-document request, but may not
  -- assign a non-Shram task directly to the Shram-only Special Staff queue.
  if public.is_active_admin() then
    if new.source_type = 'admin_assigned'
       and new.service_category not in (
         'shram_card','shram_renewal','shram_scheme','shram_correction'
       ) then
      raise exception 'Special Staff assignments must be Shram Vibhag work.';
    end if;
    return new;
  end if;

  if new.source_type = 'pending_documents'
     and new.status = 'Pending Documents' then
    return new;
  end if;

  if new.service_category not in (
    'shram_card',
    'shram_renewal',
    'shram_scheme',
    'shram_correction'
  ) then
    raise exception 'Special Staff can process only Shram Vibhag applications. Non-Shram records may remain in Pending Documents only.';
  end if;

  return new;
end;
$$;

drop trigger if exists trg_enforce_special_staff_shram_scope
  on public.special_staff_applications;
create trigger trg_enforce_special_staff_shram_scope
before insert or update of source_type, service_category, status
on public.special_staff_applications
for each row
execute function public.enforce_special_staff_shram_scope();

revoke all on function public.enforce_special_staff_shram_scope() from public, anon, authenticated;

commit;
