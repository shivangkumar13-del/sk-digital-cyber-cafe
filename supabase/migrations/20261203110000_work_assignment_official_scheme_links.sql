alter table public.work_assignments
  add column if not exists official_url text;

alter table public.work_assignments
  add column if not exists scheme_title text;
