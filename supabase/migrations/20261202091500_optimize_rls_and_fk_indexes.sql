-- Avoid per-row auth.uid() evaluation in the customer coin-purchase insert policy.
drop policy if exists customer_coin_purchase_insert_own_pending
  on public.customer_coin_purchase_requests;

create policy customer_coin_purchase_insert_own_pending
on public.customer_coin_purchase_requests
for insert to authenticated
with check (
  customer_user_id = (select auth.uid())
  and status = 'pending'
  and verified_amount_inr is null
  and approved_coins is null
  and admin_note is null
  and verified_by is null
  and verified_at is null
  and payment_slip_path is not null
  and payment_slip_path like ((select auth.uid())::text || '/%')
);

-- Cover foreign keys flagged by the database performance advisor.
create index if not exists application_document_request_uploads_uploaded_by_idx
  on public.application_document_request_uploads(uploaded_by);
create index if not exists application_document_requests_requested_by_idx
  on public.application_document_requests(requested_by);
create index if not exists customer_profiles_approved_by_idx
  on public.customer_profiles(approved_by);
