-- Subjects, verifications, devices and passkeys of identity (SAD-001 Data), with the platform tables
-- of SAD-003.

create table subject (
    subject_id uuid not null,
    number_hash varchar(64) not null,
    phone_cipher text not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_subject primary key (subject_id),
    constraint uk_subject_number unique (number_hash)
);
comment on table subject is
'[pii] One customer for each verified phone number (PRD-001 FR-016).';
comment on column subject.subject_id is 'The customer';
comment on column subject.number_hash is 'Keyed hash of the number';
comment on column subject.phone_cipher is 'The number, encrypted';
comment on column subject.created_at is 'When the row was written';
comment on column subject.updated_at is 'When the row last changed';
comment on column subject.created_by is 'The service that wrote the row';
comment on column subject.updated_by is 'The service that last changed it';

create table phone_verification (
    verification_id uuid not null,
    number_hash varchar(64) not null,
    phone_cipher text not null,
    code_hash varchar(64) not null,
    code_cipher text,
    expires_at timestamptz not null,
    claimed_until timestamptz,
    sent_at timestamptz,
    failures smallint not null default 0,
    subject_id uuid,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_phone_verification primary key (verification_id),
    constraint ck_phone_verification_failures check (failures between 0 and 5)
);
comment on table phone_verification is
'[pii] Codes sent to numbers, kept one day (PRD-001 FR-016).';
comment on column phone_verification.verification_id is 'The verification';
comment on column phone_verification.number_hash is 'Keyed hash of the number';
comment on column phone_verification.phone_cipher is 'The number, encrypted';
comment on column phone_verification.code_hash is 'Keyed hash of the code';
comment on column phone_verification.code_cipher is 'The code until it is sent, encrypted';
comment on column phone_verification.expires_at is 'Until when the code counts';
comment on column phone_verification.claimed_until is 'Until when a sender holds it';
comment on column phone_verification.sent_at is 'When the message was sent';
comment on column phone_verification.failures is 'Wrong entries';
comment on column phone_verification.subject_id is 'The customer, once confirmed';
comment on column phone_verification.created_at is 'When the row was written';
comment on column phone_verification.updated_at is 'When the row last changed';
comment on column phone_verification.created_by is 'The service that wrote the row';
comment on column phone_verification.updated_by is 'The service that last changed it';

create table device_binding (
    application_id uuid not null,
    subject_id uuid not null,
    device_key varchar(1024) not null,
    disabled boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_device_binding primary key (application_id),
    constraint fk_device_binding_subject foreign key (subject_id) references subject (subject_id)
);
comment on table device_binding is
'[pii] The device key each application is bound to (PRD-001 FR-017).';
comment on column device_binding.application_id is 'The application';
comment on column device_binding.subject_id is 'The customer';
comment on column device_binding.device_key is 'Public key of the device';
comment on column device_binding.disabled is 'Whether tokens stop';
comment on column device_binding.created_at is 'When the row was written';
comment on column device_binding.updated_at is 'When the row last changed';
comment on column device_binding.created_by is 'The service that wrote the row';
comment on column device_binding.updated_by is 'The service that last changed it';

create table challenge (
    challenge_id uuid not null,
    application_id uuid not null,
    purpose varchar(12) not null,
    challenge_value varchar(64) not null,
    expires_at timestamptz not null,
    used_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_challenge primary key (challenge_id),
    constraint ck_challenge_purpose check (purpose in ('STEP_TOKEN', 'PASSKEY'))
);
comment on table challenge is
'[system-managed] Single-use values that keys sign (PRD-001 FR-017).';
comment on column challenge.challenge_id is 'The challenge';
comment on column challenge.application_id is 'The application';
comment on column challenge.purpose is 'What it may be used for';
comment on column challenge.challenge_value is 'The random value';
comment on column challenge.expires_at is 'Until when it can be used';
comment on column challenge.used_at is 'When it was used';
comment on column challenge.created_at is 'When the row was written';
comment on column challenge.updated_at is 'When the row last changed';

create table credential (
    application_id uuid not null,
    credential_id varchar(1400) not null,
    public_key text not null,
    sign_count bigint not null,
    state varchar(8) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_credential primary key (application_id),
    constraint ck_credential_state check (state in ('INACTIVE', 'ACTIVE', 'DISABLED'))
);
comment on table credential is
'[pii] The passkey of an applicant (PRD-001 FR-019).';
comment on column credential.application_id is 'The application';
comment on column credential.credential_id is 'Identifier of the authenticator';
comment on column credential.public_key is 'Attested credential data';
comment on column credential.sign_count is 'Signature counter';
comment on column credential.state is 'INACTIVE until the account exists';
comment on column credential.created_at is 'When the row was written';
comment on column credential.updated_at is 'When the row last changed';
comment on column credential.created_by is 'The service that wrote the row';
comment on column credential.updated_by is 'The service that last changed it';

create table phone_owner_check (
    application_id uuid not null,
    command_id uuid not null,
    outcome varchar(12) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_phone_owner_check primary key (application_id)
);
comment on table phone_owner_check is
'[pii] Who a number is registered to (PRD-001 FR-018).';
comment on column phone_owner_check.application_id is 'The application';
comment on column phone_owner_check.command_id is 'The command that was answered';
comment on column phone_owner_check.outcome is 'MATCH, MISMATCH or UNAVAILABLE';
comment on column phone_owner_check.created_at is 'When the row was written';
comment on column phone_owner_check.updated_at is 'When the row last changed';
comment on column phone_owner_check.created_by is 'The service that wrote the row';
comment on column phone_owner_check.updated_by is 'The service that last changed it';

create index ix_phone_verification_number on phone_verification (number_hash, created_at);
create index ix_phone_verification_unsent on phone_verification (created_at) where code_cipher is not null;
create index ix_phone_verification_age on phone_verification (created_at);
create index ix_device_binding_subject on device_binding (subject_id);
create index ix_challenge_application on challenge (application_id, purpose, created_at);

create table retention_state (
    application_id uuid not null,
    status_ends_at timestamptz,
    closed_ends_at timestamptz,
    status_sequence bigint not null default 0,
    legal_hold boolean not null default false,
    hold_sequence bigint not null default 0,
    erased_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_retention_state primary key (application_id)
);
create index ix_retention_state_due on retention_state (coalesce(closed_ends_at, status_ends_at))
where erased_at is null and not legal_hold;
comment on table retention_state is
'[system-managed] When the records of each application end, and its hold (PRD-003 FR-022).';
comment on column retention_state.application_id is 'Application';
comment on column retention_state.status_ends_at is 'End of the period from the status of the application';
comment on column retention_state.closed_ends_at is 'End of the period from the closing of the account';
comment on column retention_state.status_sequence is 'Number of the last status applied';
comment on column retention_state.legal_hold is 'Whether a confirmed hold keeps the records';
comment on column retention_state.hold_sequence is 'Number of the last change of the hold applied';
comment on column retention_state.erased_at is 'When the records were erased';
comment on column retention_state.created_at is 'When the row was written';
comment on column retention_state.updated_at is 'When the row last changed';

create table inbox_event (
    event_id uuid not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_inbox_event primary key (event_id)
);
comment on table inbox_event is
'[system-managed] IDs of the events already processed, kept 14 days (PRD-003 FR-003).';
comment on column inbox_event.event_id is 'Identifier of the processed event';
comment on column inbox_event.created_at is 'When the event was processed';
comment on column inbox_event.updated_at is 'When the row last changed';

create table outbox_event (
    id uuid not null,
    topic varchar(120) not null,
    message_key varchar(64) not null,
    payload text not null,
    sequence_number bigint not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_outbox_event primary key (id)
);
comment on table outbox_event is
'[system-managed] Events to publish; rows are only inserted and Debezium reads them (PRD-003 FR-002).';
comment on column outbox_event.id is 'Identifier of the event';
comment on column outbox_event.topic is 'Topic the event goes to';
comment on column outbox_event.message_key is 'Application ID';
comment on column outbox_event.payload is 'The CloudEvents envelope and data as JSON';
comment on column outbox_event.sequence_number is 'Number of the event';
comment on column outbox_event.created_at is 'When the event was written';
comment on column outbox_event.updated_at is 'When the row last changed';

create table audit_sequence (
    sequence_id smallint not null,
    last_sequence bigint not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_audit_sequence primary key (sequence_id),
    constraint ck_audit_sequence_single check (sequence_id = 1)
);
comment on table audit_sequence is
'[system-managed] The number of the audit events, without gaps (PRD-003 FR-020).';
comment on column audit_sequence.sequence_id is 'Always 1: one counter';
comment on column audit_sequence.last_sequence is 'Last number given';
comment on column audit_sequence.created_at is 'When the row was written';
comment on column audit_sequence.updated_at is 'When the row last changed';

insert into audit_sequence (sequence_id, last_sequence) values (1, 0);

-- Removes the records of an application whose period has ended and that is not held. Nothing else may
-- delete the history of an application.
create function erase_application(target uuid) returns boolean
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
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to identity_app, identity_relay;
grant select, insert, update, delete on phone_verification to identity_app;
grant select, insert, update on device_binding, challenge, credential, phone_owner_check to identity_app;
grant select, insert on subject to identity_app;
grant select, insert, update on retention_state to identity_app;
grant select, insert, delete on inbox_event, outbox_event to identity_app;
grant select, update on audit_sequence to identity_app;
grant execute on function erase_application(uuid) to identity_app;
grant select on outbox_event to identity_relay;
create publication identity_outbox for table outbox_event with (publish = 'insert');
