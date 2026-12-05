begin;

-- Append-oriented application lifecycle: one application can contain an initial
-- submission, multiple receivings, and a final document without replacing history.
create table if not exists public.application_stages (
  id uuid primary key default gen_random_uuid(),
  application_id uuid not null references public.applications(id) on delete restrict,
  stage_number integer not null check (stage_number > 0),
  stage_type text not null check (stage_type in ('submission','receiving','final','correction','rejection')),
  title text not null,
  status text not null default 'received' check (status in ('received','processing','completed','correction_required','rejected')),
  notes text,
  visible_to_customer boolean not null default true,
  created_by uuid references auth.users(id),
  created_at timestamptz not null default now(),
  unique(application_id, stage_number)
);
create index if not exists application_stages_application_order_idx
  on public.application_stages(application_id, stage_number);

alter table public.application_documents
  add column if not exists stage_id uuid references public.application_stages(id) on delete restrict;
create index if not exists application_documents_stage_idx
  on public.application_documents(stage_id, created_at);

create table if not exists public.application_stage_events (
  id bigint generated always as identity primary key,
  stage_id uuid not null references public.application_stages(id) on delete restrict,
  event_type text not null check (event_type in ('created','status_changed','note_added','document_attached')),
  old_status text,
  new_status text,
  note text,
  actor_user_id uuid references auth.users(id),
  created_at timestamptz not null default now()
);
create index if not exists application_stage_events_stage_order_idx
  on public.application_stage_events(stage_id, created_at);

alter table public.application_stages enable row level security;
alter table public.application_stage_events enable row level security;

drop policy if exists "Application parties read stages" on public.application_stages;
create policy "Application parties read stages" on public.application_stages
for select to authenticated using (
  public.is_active_admin()
  or exists (
    select 1 from public.applications a
    where a.id=application_stages.application_id
      and a.customer_user_id=(select auth.uid())
      and application_stages.visible_to_customer=true
  )
  or exists (
    select 1 from public.work_assignments wa
    join public.staff_profiles sp on sp.user_id=wa.staff_user_id
    where wa.application_id=application_stages.application_id
      and wa.staff_user_id=(select auth.uid())
      and sp.active=true
  )
);

drop policy if exists "Application parties read stage events" on public.application_stage_events;
create policy "Application parties read stage events" on public.application_stage_events
for select to authenticated using (
  public.is_active_admin()
  or exists (
    select 1 from public.application_stages st
    join public.applications a on a.id=st.application_id
    where st.id=application_stage_events.stage_id
      and a.customer_user_id=(select auth.uid())
      and st.visible_to_customer=true
  )
  or exists (
    select 1 from public.application_stages st
    join public.work_assignments wa on wa.application_id=st.application_id
    join public.staff_profiles sp on sp.user_id=wa.staff_user_id
    where st.id=application_stage_events.stage_id
      and wa.staff_user_id=(select auth.uid())
      and sp.active=true
  )
);


-- Tighten the existing customer document policy rather than adding a
-- second permissive SELECT policy. RLS policies are OR-combined, so merely
-- adding a stage-aware policy would not constrain the older customer policy.
-- Legacy documents without a stage remain readable by their own customer;
-- stage-linked documents additionally require that stage to be customer-visible.
drop policy if exists "sk_customer_documents_select" on public.application_documents;
create policy "sk_customer_documents_select"
  on public.application_documents for select to authenticated
  using (
    visible_to_customer = true
    and exists (
      select 1
      from public.applications a
      where a.id = application_documents.application_id
        and a.customer_user_id = (select auth.uid())
    )
    and (
      stage_id is null
      or exists (
        select 1
        from public.application_stages st
        where st.id = application_documents.stage_id
          and st.application_id = application_documents.application_id
          and st.visible_to_customer = true
      )
    )
  );

revoke all on public.application_stages from anon, authenticated;
grant select on public.application_stages to authenticated;
revoke all on public.application_stage_events from anon, authenticated;
grant select on public.application_stage_events to authenticated;

create or replace function public.create_application_stage(
  p_application_id uuid,
  p_stage_type text,
  p_title text,
  p_notes text default null,
  p_visible_to_customer boolean default true
) returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_stage_id uuid;
  v_number integer;
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;
  if p_stage_type is null or p_stage_type not in ('receiving','final','correction','rejection') then
    raise exception 'Invalid application stage type';
  end if;
  if p_stage_type <> 'receiving' and not public.is_active_admin() then
    raise exception 'Only Admin can add final, correction or rejection stages';
  end if;
  if nullif(btrim(coalesce(p_title,'')),'') is null or char_length(btrim(p_title)) > 180 then
    raise exception 'Stage title is required (maximum 180 characters)';
  end if;
  if char_length(coalesce(p_notes,'')) > 2000 then
    raise exception 'Stage notes are too long (maximum 2000 characters)';
  end if;
  if not public.is_active_admin() and not exists (
    select 1 from public.work_assignments wa
    join public.staff_profiles sp on sp.user_id=wa.staff_user_id
    where wa.application_id=p_application_id
      and wa.staff_user_id=auth.uid()
      and sp.active=true
  ) then
    raise exception 'Only Admin or assigned staff can add an application stage';
  end if;

  perform 1 from public.applications where id=p_application_id for update;
  if not found then raise exception 'Application not found'; end if;

  select coalesce(max(stage_number),0)+1 into v_number
  from public.application_stages where application_id=p_application_id;

  insert into public.application_stages(
    application_id,stage_number,stage_type,title,status,notes,
    visible_to_customer,created_by
  ) values (
    p_application_id,v_number,p_stage_type,btrim(p_title),
    case when p_stage_type='final' then 'completed'
         when p_stage_type='correction' then 'correction_required'
         when p_stage_type='rejection' then 'rejected'
         else 'received' end,
    nullif(btrim(coalesce(p_notes,'')),''),p_visible_to_customer,auth.uid()
  ) returning id into v_stage_id;

  insert into public.application_stage_events(
    stage_id,event_type,new_status,note,actor_user_id
  ) values (
    v_stage_id,'created',
    case when p_stage_type='final' then 'completed'
         when p_stage_type='correction' then 'correction_required'
         when p_stage_type='rejection' then 'rejected'
         else 'received' end,
    nullif(btrim(coalesce(p_notes,'')),''),auth.uid()
  );

  return v_stage_id;
end;
$$;
revoke all on function public.create_application_stage(uuid,text,text,text,boolean) from public,anon;
grant execute on function public.create_application_stage(uuid,text,text,text,boolean) to authenticated;

create or replace function public.create_initial_application_stage()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare v_stage_id uuid;
begin
  insert into public.application_stages(
    application_id,stage_number,stage_type,title,status,created_by
  ) values (
    new.id,1,'submission','आवेदन प्राप्त','received',new.customer_user_id
  ) returning id into v_stage_id;
  insert into public.application_stage_events(stage_id,event_type,new_status,actor_user_id)
  values(v_stage_id,'created','received',new.customer_user_id);
  return new;
end;
$$;
revoke all on function public.create_initial_application_stage() from public,anon,authenticated;
drop trigger if exists trg_create_initial_application_stage on public.applications;
create trigger trg_create_initial_application_stage
after insert on public.applications
for each row execute function public.create_initial_application_stage();


-- Preserve a visible initial submission stage for applications created before
-- this migration. Existing records keep their original application timestamp.
insert into public.application_stages(
  application_id, stage_number, stage_type, title, status, created_by, created_at
)
select a.id, 1, 'submission', 'आवेदन प्राप्त', 'received',
       a.customer_user_id, a.created_at
from public.applications a
where not exists (
  select 1 from public.application_stages st
  where st.application_id = a.id and st.stage_number = 1
)
on conflict (application_id, stage_number) do nothing;

insert into public.application_stage_events(
  stage_id, event_type, new_status, actor_user_id, created_at
)
select st.id, 'created', st.status, st.created_by, st.created_at
from public.application_stages st
where st.stage_number = 1
  and st.stage_type = 'submission'
  and not exists (
    select 1 from public.application_stage_events ev
    where ev.stage_id = st.id and ev.event_type = 'created'
  );

commit;
