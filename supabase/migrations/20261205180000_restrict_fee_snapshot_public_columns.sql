begin;

-- Customers and staff may read only the public receipt amounts.
-- Internal allocation columns must never be exposed through PostgREST table reads.
revoke select on table public.application_fee_snapshots from anon, authenticated;
grant select (
  application_id,
  government_fee,
  platform_fee,
  total_fee,
  captured_at
) on table public.application_fee_snapshots to authenticated;

-- Admin-only SECURITY DEFINER RPCs retain access to the full row and its
-- internal allocation fields; the browser does not need direct column access.

commit;
