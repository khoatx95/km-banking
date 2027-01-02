-- The phone verification that started an application; it starts no other one (DEC-043).
alter table application_workflow add column phone_verification_id uuid;
create unique index uk_application_workflow_verification on application_workflow (phone_verification_id)
where phone_verification_id is not null;
comment on column application_workflow.phone_verification_id is
'Phone verification that started the application: an ID of the identity service';
