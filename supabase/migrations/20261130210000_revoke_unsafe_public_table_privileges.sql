-- Remove table-level privileges that bypass row-level security.
-- TRUNCATE is not filtered by RLS; REFERENCES and TRIGGER are not needed
-- by browser clients. Keep normal CRUD grants and existing RLS policies intact.
DO $block$
DECLARE
  rel record;
BEGIN
  FOR rel IN
    SELECT c.relname
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = 'public'
      AND c.relkind IN ('r', 'p', 'v', 'm', 'f')
  LOOP
    EXECUTE format(
      'REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.%I FROM PUBLIC, anon, authenticated',
      rel.relname
    );
  END LOOP;
END
$block$;

-- Apply the same restriction to future public-schema tables created by postgres.
ALTER DEFAULT PRIVILEGES IN SCHEMA public
  REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLES
  FROM PUBLIC, anon, authenticated;
