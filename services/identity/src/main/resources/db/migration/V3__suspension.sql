-- Suspension of credentials, the purpose of a phone verification and the authentication challenge
-- (SAD-005 Data).

alter table phone_verification add column purpose varchar(10) not null default 'ONBOARDING';
alter table phone_verification add constraint ck_phone_verification_purpose
check (purpose in ('ONBOARDING', 'RECOVERY'));
comment on column phone_verification.purpose is 'What the verification may be used for';

alter table challenge alter column purpose type varchar(20);
alter table challenge drop constraint ck_challenge_purpose;
alter table challenge add constraint ck_challenge_purpose
check (purpose in ('STEP_TOKEN', 'PASSKEY', 'AUTHENTICATION'));

create table credential_suspension (
    suspension_id uuid not null,
    application_id uuid not null,
    cause varchar(8) not null,
    actor varchar(100) not null,
    reason_code varchar(30) not null,
    started_at timestamptz not null,
    ended_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_credential_suspension primary key (suspension_id),
    constraint ck_credential_suspension_cause check (cause in ('CUSTOMER', 'SUPPORT', 'RECOVERY')),
    constraint fk_credential_suspension_binding foreign key (application_id)
    references device_binding (application_id)
);
comment on table credential_suspension is
'[pii] Why the credentials of an application do not work (PRD-005 FR-001 to FR-004).';
comment on column credential_suspension.suspension_id is 'The suspension';
comment on column credential_suspension.application_id is 'The application';
comment on column credential_suspension.cause is 'CUSTOMER, SUPPORT or RECOVERY';
comment on column credential_suspension.actor is 'Who asked for it';
comment on column credential_suspension.reason_code is 'Why, as a code';
comment on column credential_suspension.started_at is 'When it took effect';
comment on column credential_suspension.ended_at is 'When a replacement ended it';
comment on column credential_suspension.created_at is 'When the row was written';
comment on column credential_suspension.updated_at is 'When the row last changed';
comment on column credential_suspension.created_by is 'The service that wrote the row';
comment on column credential_suspension.updated_by is 'The service that last changed it';

-- At most one open suspension for each cause, so that the causes stay independent.
create unique index uk_credential_suspension_open on credential_suspension (application_id, cause)
where ended_at is null;

create table step_request (
    scope_id uuid not null,
    idempotency_key varchar(100) not null,
    fingerprint varchar(100) not null,
    response varchar(200) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_step_request primary key (scope_id, idempotency_key)
);
comment on table step_request is
'[system-managed] Idempotency keys of steps with the first response (PRD-005 FR-027).';
comment on column step_request.scope_id is 'The phone verification or recovery of the step';
comment on column step_request.idempotency_key is 'Key of the request';
comment on column step_request.fingerprint is 'Keyed hash of the request';
comment on column step_request.response is 'The first response';
comment on column step_request.created_at is 'When the row was written';
comment on column step_request.updated_at is 'When the row last changed';

create index ix_step_request_age on step_request (created_at);

create or replace function erase_application(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
begin
    update retention_state set erased_at = now(), updated_at = now()
    where application_id = target and erased_at is null and not legal_hold
    and coalesce(closed_ends_at, status_ends_at) <= now();
    if not found then
        return false;
    end if;
    delete from challenge where application_id = target;
    delete from credential where application_id = target;
    delete from phone_owner_check where application_id = target;
    delete from credential_suspension where application_id = target;
    with gone as (
        delete from device_binding where application_id = target returning subject_id
    )
    delete from subject
    where subject_id in (select gone.subject_id from gone)
    and not exists (
        select 1 from device_binding as other
        where other.subject_id = subject.subject_id and other.application_id <> target
    );
    return true;
end $$;

-- A suspension is only added: no operation of the service ends one.
grant select, insert on credential_suspension to identity_app;
grant select, insert, delete on step_request to identity_app;
-- A change of credentials or suspensions locks the customer first, which needs this privilege.
grant update (updated_at) on subject to identity_app;
