-- Keep visitor/login activity records only for the 30-day period stated in the Privacy Policy.
-- This job does not touch customer applications, approved final documents, or customer document lockers.
select cron.schedule(
  'sk-site-visitor-session-retention',
  '15 3 * * *',
  $$delete from public.site_visitors where last_seen_at < now() - interval '30 days'$$
);
