-- Labour Card service catalog and required customer documents.
-- Idempotent seed; Admin can later adjust coin_fee from the Services section.
insert into public.services(name, description, charge, active, sort_order, coin_fee)
select 'श्रमिक कार्ड', 'उत्तर प्रदेश श्रम विभाग का नया श्रमिक कार्ड आवेदन', 100, true, 0, 100
where not exists (
  select 1 from public.services where lower(trim(name)) = lower('श्रमिक कार्ड')
);

update public.services
set description = 'उत्तर प्रदेश श्रम विभाग का नया श्रमिक कार्ड आवेदन',
    charge = 100,
    coin_fee = 100,
    active = true
where lower(trim(name)) = lower('श्रमिक कार्ड');

insert into public.application_required_documents(service_name, document_name, is_required, active, sort_order)
select 'श्रमिक कार्ड', v.document_name, true, true, v.sort_order
from (values
  ('आधार कार्ड', 1),
  ('बैंक पासबुक', 2),
  ('पासपोर्ट साइज फोटो', 3),
  ('मोबाइल नंबर / संपर्क जानकारी', 4)
) as v(document_name, sort_order)
where not exists (
  select 1
  from public.application_required_documents d
  where d.service_name = 'श्रमिक कार्ड'
    and d.document_name = v.document_name
);
