-- The acceptance of the terms before they are signed (PRD-004 FR-010, SAD-004).

-- One acceptance for each stay in SIGNING_PENDING, which status_sequence names. Rows are only inserted.
create table terms_acceptance (
    application_id uuid not null,
    status_sequence bigint not null,
    terms_version varchar(40) not null,
    terms_digest char(64) not null,
    accepted_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_terms_acceptance primary key (application_id, status_sequence),
    constraint fk_terms_acceptance_application
    foreign key (application_id) references application_workflow (application_id)
);
comment on table terms_acceptance is
'[system-managed] The terms that a customer accepted before signing (PRD-004 FR-010).';
comment on column terms_acceptance.application_id is 'Application';
comment on column terms_acceptance.status_sequence is 'Number of the status in which the terms were accepted';
comment on column terms_acceptance.terms_version is 'Version of the accepted terms';
comment on column terms_acceptance.terms_digest is 'SHA-256 of the accepted terms';
comment on column terms_acceptance.accepted_at is 'When the customer accepted';
comment on column terms_acceptance.created_at is 'When the row was written';
comment on column terms_acceptance.updated_at is 'When the row last changed';

-- The acceptances are erased with the application.
create or replace function erase_application(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
begin
    update retention_state set erased_at = now(), updated_at = now()
    where application_id = target and erased_at is null and not legal_hold
    and coalesce(closed_ends_at, status_ends_at) <= now();
    if not found then
        return false;
    end if;
    delete from step_request where application_id = target;
    delete from workflow_timer where application_id = target;
    delete from workflow_command where application_id = target;
    delete from workflow_transition where application_id = target;
    delete from terms_acceptance where application_id = target;
    delete from application_workflow where application_id = target;
    return true;
end $$;

grant select, insert on terms_acceptance to onboarding_app;
