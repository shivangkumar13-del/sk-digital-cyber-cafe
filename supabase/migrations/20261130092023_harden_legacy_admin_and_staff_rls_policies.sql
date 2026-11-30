-- Replace hard-coded master-admin UUID checks with the active-admin role check.
-- Require active staff profiles for staff-owned rows and document access.
ALTER POLICY "Only my admin can update applications" ON public.applications
USING (public.is_active_admin()) WITH CHECK (public.is_active_admin());
ALTER POLICY "Only my admin can view applications" ON public.applications
USING (public.is_active_admin());

ALTER POLICY "Staff own customers" ON public.customers
USING (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)))
WITH CHECK (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)));

ALTER POLICY "Staff own payments" ON public.staff_payments
USING (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)))
WITH CHECK (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)));

ALTER POLICY "Admin can manage staff profiles" ON public.staff_profiles
USING (public.is_active_admin()) WITH CHECK (public.is_active_admin());

ALTER POLICY "sk_assignment_insert" ON public.work_assignments
WITH CHECK (public.is_active_admin() AND assigned_by=(SELECT auth.uid()));
ALTER POLICY "sk_assignment_select" ON public.work_assignments
USING (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)));
ALTER POLICY "sk_assignment_update" ON public.work_assignments
USING (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)))
WITH CHECK (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)));

ALTER POLICY "Staff own work" ON public.work_entries
USING (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)))
WITH CHECK (public.is_active_admin() OR (staff_user_id=(SELECT auth.uid()) AND EXISTS (
 SELECT 1 FROM public.staff_profiles sp WHERE sp.user_id=(SELECT auth.uid()) AND sp.active=true
)));

ALTER POLICY "sk_documents_admin_update" ON public.application_documents
USING (public.is_active_admin()) WITH CHECK (public.is_active_admin());
ALTER POLICY "sk_documents_insert" ON public.application_documents
WITH CHECK (
 uploaded_by=(SELECT auth.uid()) AND (
  public.is_active_admin() OR EXISTS (
   SELECT 1 FROM public.work_assignments wa
   JOIN public.staff_profiles sp ON sp.user_id=wa.staff_user_id
   WHERE wa.id=application_documents.assignment_id
    AND wa.application_id=application_documents.application_id
    AND wa.staff_user_id=(SELECT auth.uid()) AND sp.active=true
  )
 )
);
ALTER POLICY "sk_documents_select" ON public.application_documents
USING (public.is_active_admin() OR EXISTS (
 SELECT 1 FROM public.work_assignments wa
 JOIN public.staff_profiles sp ON sp.user_id=wa.staff_user_id
 WHERE wa.id=application_documents.assignment_id
  AND wa.application_id=application_documents.application_id
  AND wa.staff_user_id=(SELECT auth.uid()) AND sp.active=true
));

ALTER POLICY "Admin download documents 25emij_0" ON storage.objects
USING (public.is_active_admin());
ALTER POLICY "Admin view documents 25emij_0" ON storage.objects
USING (public.is_active_admin());
ALTER POLICY "Admin view documents2 25emij_0" ON storage.objects
WITH CHECK (public.is_active_admin());

ALTER POLICY "sk_private_docs_read" ON storage.objects
USING (
 bucket_id='application-documents' AND (
  public.is_active_admin() OR EXISTS (
   SELECT 1 FROM public.work_assignments wa
   JOIN public.staff_profiles sp ON sp.user_id=wa.staff_user_id
   WHERE wa.application_id=((storage.foldername(objects.name))[1])::uuid
    AND wa.staff_user_id=(SELECT auth.uid()) AND sp.active=true
  )
 )
);
ALTER POLICY "sk_private_docs_upload" ON storage.objects
WITH CHECK (
 bucket_id='application-documents' AND (
  public.is_active_admin() OR EXISTS (
   SELECT 1 FROM public.work_assignments wa
   JOIN public.staff_profiles sp ON sp.user_id=wa.staff_user_id
   WHERE wa.application_id=((storage.foldername(objects.name))[1])::uuid
    AND wa.staff_user_id=(SELECT auth.uid()) AND sp.active=true
  )
 )
);
