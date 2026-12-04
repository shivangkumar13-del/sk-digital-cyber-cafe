-- Staff-submitted public scheme proposals; only active staff may submit.
create table if not exists public.staff_scheme_proposals (
  id uuid primary key default gen_random_uuid(),
  staff_user_id uuid not null references auth.users(id) on delete cascade,
  title text not null check (char_length(btrim(title)) between 2 and 180),
  category text not null default 'सरकारी योजना' check (char_length(btrim(category)) between 2 and 100),
  summary text not null default '' check (char_length(summary) <= 500),
  description text not null default '',
  benefits text not null default '',
  eligibility text not null default '',
  documents text not null default '',
  application_steps text not null default '',
  official_url text,
  status text not null default 'Pending' check (status in ('Pending','Approved','Rejected')),
  admin_note text not null default '' check (char_length(admin_note) <= 1000),
  reviewed_by uuid references auth.users(id),
  reviewed_at timestamptz,
  published_scheme_id uuid references public.public_schemes(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists staff_scheme_proposals_staff_created_idx
  on public.staff_scheme_proposals(staff_user_id, created_at desc);
create index if not exists staff_scheme_proposals_status_created_idx
  on public.staff_scheme_proposals(status, created_at desc);
alter table public.staff_scheme_proposals enable row level security;
drop policy if exists "Staff view own scheme proposals" on public.staff_scheme_proposals;
create policy "Staff view own scheme proposals" on public.staff_scheme_proposals
  for select to authenticated using (staff_user_id = (select auth.uid()));
drop policy if exists "Active staff submit scheme proposals" on public.staff_scheme_proposals;
create policy "Active staff submit scheme proposals" on public.staff_scheme_proposals
  for insert to authenticated with check (
    staff_user_id = (select auth.uid()) and exists (
      select 1 from public.staff_profiles sp
      where sp.user_id = (select auth.uid()) and sp.active = true
    )
  );
drop policy if exists "Master admin manage scheme proposals" on public.staff_scheme_proposals;
create policy "Master admin manage scheme proposals" on public.staff_scheme_proposals
  for all to authenticated using (public.is_active_admin())
  with check (public.is_active_admin());
grant select, insert, update, delete on public.staff_scheme_proposals to authenticated;

-- Approval is atomic: a pending proposal is copied to the public catalogue only
-- after an active Admin approves it. Rejected proposals never enter the catalogue.
create or replace function public.admin_review_staff_scheme_proposal(
  p_proposal_id uuid, p_decision text, p_admin_note text default ''
)
returns jsonb language plpgsql set search_path = public
as $$
declare
  v_proposal public.staff_scheme_proposals%rowtype;
  v_scheme_id uuid;
begin
  if not public.is_active_admin() then
    raise exception 'केवल सक्रिय Admin प्रस्ताव की जाँच कर सकता है।';
  end if;
  if p_decision not in ('Approved','Rejected') then
    raise exception 'निर्णय Approved या Rejected होना चाहिए।';
  end if;
  select * into v_proposal
    from public.staff_scheme_proposals where id = p_proposal_id for update;
  if not found then raise exception 'योजना प्रस्ताव नहीं मिला।'; end if;
  if v_proposal.status <> 'Pending' then
    raise exception 'यह प्रस्ताव पहले ही जाँचा जा चुका है।';
  end if;
  if p_decision = 'Approved' then
    insert into public.public_schemes(
      title,category,summary,description,benefits,eligibility,documents,
      application_steps,official_url,active,featured,sort_order
    ) values (
      v_proposal.title,v_proposal.category,v_proposal.summary,v_proposal.description,
      v_proposal.benefits,v_proposal.eligibility,v_proposal.documents,
      v_proposal.application_steps,v_proposal.official_url,true,false,1000
    ) returning id into v_scheme_id;
  end if;
  update public.staff_scheme_proposals
    set status=p_decision, admin_note=left(coalesce(p_admin_note,''),1000),
        reviewed_by=auth.uid(), reviewed_at=now(), updated_at=now(),
        published_scheme_id=v_scheme_id
    where id=p_proposal_id;
  return jsonb_build_object(
    'success',true,'status',p_decision,'published_scheme_id',v_scheme_id
  );
end;
$$;
revoke all on function public.admin_review_staff_scheme_proposal(uuid,text,text) from public, anon;
grant execute on function public.admin_review_staff_scheme_proposal(uuid,text,text) to authenticated;
