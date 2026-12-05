begin;

-- Payable state changes must go through the audited Admin RPC.
-- SECURITY DEFINER trigger/RPC functions continue to write as their owner;
-- authenticated clients (including Admin UI sessions) can only read rows
-- permitted by RLS. This prevents direct REST updates from bypassing audit.
revoke insert, update, delete on public.staff_fee_payables from anon, authenticated;
grant select on public.staff_fee_payables to authenticated;

commit;
