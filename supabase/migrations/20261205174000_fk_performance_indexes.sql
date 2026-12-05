begin;

-- Cover foreign keys flagged by Supabase Database Linter.
-- These indexes support joins and parent-row updates/deletes; no data is changed.
create index if not exists pwa_install_events_user_id_idx
  on public.pwa_install_events (user_id);

create index if not exists special_staff_application_documents_uploaded_by_idx
  on public.special_staff_application_documents (uploaded_by);

create index if not exists staff_document_intake_links_assignment_id_idx
  on public.staff_document_intake_links (assignment_id);

create index if not exists staff_document_intake_links_reviewed_by_idx
  on public.staff_document_intake_links (reviewed_by);

create index if not exists staff_scheme_proposals_published_scheme_id_idx
  on public.staff_scheme_proposals (published_scheme_id);

create index if not exists staff_scheme_proposals_reviewed_by_idx
  on public.staff_scheme_proposals (reviewed_by);

commit;
