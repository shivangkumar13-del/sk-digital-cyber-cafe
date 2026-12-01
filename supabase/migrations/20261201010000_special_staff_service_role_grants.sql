-- Ensure the Edge Function service_role can manage Special Staff records.
-- RLS remains enabled; service_role is used only inside the authenticated,
-- Admin-verified admin-special-staff-accounts Edge Function.
grant select, insert, update, delete on public.special_staff_profiles to service_role;
grant select, insert, update, delete on public.special_staff_applications to service_role;
grant select, insert, update, delete on public.special_staff_application_updates to service_role;
