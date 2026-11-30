-- Close direct table-insert bypasses and harden public/staff intake.
-- Customer application creation is performed by SECURITY DEFINER RPCs, which
-- apply atomic rate limits. Staff dashboard retains its direct INSERT flow.

DROP POLICY IF EXISTS "Customer submit application" ON public.applications;

DROP POLICY IF EXISTS "Staff own applications" ON public.applications;
CREATE POLICY "Staff own applications"
ON public.applications
FOR ALL
TO authenticated
USING (
  public.is_active_admin()
  OR (
    staff_user_id = (SELECT auth.uid())
    AND EXISTS (
      SELECT 1 FROM public.staff_profiles sp
      WHERE sp.user_id = (SELECT auth.uid()) AND sp.active = true
    )
  )
)
WITH CHECK (
  public.is_active_admin()
  OR (
    staff_user_id = (SELECT auth.uid())
    AND EXISTS (
      SELECT 1 FROM public.staff_profiles sp
      WHERE sp.user_id = (SELECT auth.uid()) AND sp.active = true
    )
  )
);

DROP POLICY IF EXISTS "Staff can view applications assigned through work assignments" ON public.applications;
CREATE POLICY "Staff can view applications assigned through work assignments"
ON public.applications
FOR SELECT
TO authenticated
USING (
  EXISTS (
    SELECT 1
    FROM public.work_assignments wa
    JOIN public.staff_profiles sp ON sp.user_id = wa.staff_user_id
    WHERE wa.application_id = applications.id
      AND wa.staff_user_id = (SELECT auth.uid())
      AND sp.active = true
  )
);

CREATE OR REPLACE FUNCTION public.guard_staff_application_insert()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_staff_hash text;
  v_mobile_hash text;
BEGIN
  IF auth.uid() IS NOT NULL AND NEW.staff_user_id = auth.uid() THEN
    IF NOT EXISTS (
      SELECT 1 FROM public.staff_profiles sp
      WHERE sp.user_id = auth.uid() AND sp.active = true
    ) THEN
      RAISE EXCEPTION 'Active Staff account required';
    END IF;

    IF NEW.applicant_name IS NULL
       OR length(btrim(NEW.applicant_name)) NOT BETWEEN 1 AND 100
       OR NEW.mobile IS NULL OR NEW.mobile !~ '^[0-9]{10}$'
       OR NEW.service IS NULL
       OR length(btrim(NEW.service)) NOT BETWEEN 1 AND 100
       OR length(coalesce(NEW.address, '')) > 500
       OR length(coalesce(NEW.message, '')) > 1000
    THEN
      RAISE EXCEPTION 'कृपया आवेदन की सही जानकारी भरें';
    END IF;

    v_staff_hash := pg_catalog.encode(extensions.digest(auth.uid()::text, 'sha256'), 'hex');
    v_mobile_hash := pg_catalog.encode(extensions.digest(NEW.mobile, 'sha256'), 'hex');

    IF NOT public.consume_api_rate_limit('staff-application-user', v_staff_hash, 20, 3600) THEN
      RAISE EXCEPTION 'एक घंटे में अधिकतम 20 आवेदन जमा किए जा सकते हैं।';
    END IF;

    IF NOT public.consume_api_rate_limit('staff-application-mobile', v_mobile_hash, 5, 86400) THEN
      RAISE EXCEPTION 'इस मोबाइल नंबर पर आज अधिकतम 5 आवेदन जमा किए जा सकते हैं।';
    END IF;
  END IF;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS guard_staff_application_insert ON public.applications;
CREATE TRIGGER guard_staff_application_insert
BEFORE INSERT ON public.applications
FOR EACH ROW
EXECUTE FUNCTION public.guard_staff_application_insert();

CREATE OR REPLACE FUNCTION public.guard_public_staff_request_insert()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
DECLARE
  v_mobile_hash text;
BEGIN
  IF NEW.full_name IS NULL
     OR length(btrim(NEW.full_name)) NOT BETWEEN 2 AND 100
     OR NEW.mobile IS NULL OR NEW.mobile !~ '^[6-9][0-9]{9}$'
     OR NEW.email IS NULL OR length(btrim(NEW.email)) > 254
     OR NEW.email !~* '^[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}$'
     OR NEW.address IS NULL
     OR length(btrim(NEW.address)) NOT BETWEEN 5 AND 500
     OR length(coalesce(NEW.message, '')) > 1000
     OR NEW.status <> 'Pending'
  THEN
    RAISE EXCEPTION 'कृपया Staff Registration की सही जानकारी भरें';
  END IF;

  v_mobile_hash := pg_catalog.encode(extensions.digest(NEW.mobile, 'sha256'), 'hex');

  IF NOT public.consume_api_rate_limit('public-staff-request-mobile', v_mobile_hash, 3, 86400) THEN
    RAISE EXCEPTION 'इस मोबाइल नंबर से एक दिन में अधिकतम 3 Staff Requests भेजी जा सकती हैं।';
  END IF;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS guard_public_staff_request_insert ON public.staff_requests;
CREATE TRIGGER guard_public_staff_request_insert
BEFORE INSERT ON public.staff_requests
FOR EACH ROW
EXECUTE FUNCTION public.guard_public_staff_request_insert();

REVOKE ALL ON FUNCTION public.guard_staff_application_insert() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.guard_public_staff_request_insert() FROM PUBLIC, anon, authenticated;
