-- Customer data, consent and the bookkeeping of the application service (PRD-001 FR-013 to FR-015,
-- PRD-003 FR-001 to FR-004 and FR-022, SAD-001, SAD-003).

create table application_record (
    application_id uuid not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_application_record primary key (application_id)
);
comment on table application_record is
'[system-managed] One row for each application; it is locked while the application changes.';
comment on column application_record.application_id is 'Application';
comment on column application_record.created_at is 'When the row was written';
comment on column application_record.updated_at is 'When the row last changed';

create table consent (
    consent_id uuid not null,
    application_id uuid not null,
    purpose varchar(30) not null,
    text_version varchar(40) not null,
    recorded_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(100) not null,
    updated_by varchar(100) not null,
    constraint pk_consent primary key (consent_id),
    constraint uk_consent_purpose unique (application_id, purpose, text_version),
    constraint fk_consent_application foreign key (application_id) references application_record (application_id),
    constraint ck_consent_purpose check (
        purpose in ('DATA_PROCESSING', 'IDENTITY_DOCUMENT', 'BIOMETRIC', 'NATIONAL_ID_DATA')
    )
);
create index ix_consent_application on consent (application_id, recorded_at, consent_id);
comment on table consent is 'Consent of a customer with its purpose, text version and time (PRD-001 FR-014).';
comment on column consent.consent_id is 'Identifier of the consent';
comment on column consent.application_id is 'Application';
comment on column consent.purpose is 'What was consented to';
comment on column consent.text_version is 'Version of the text the customer saw';
comment on column consent.recorded_at is 'When the consent was recorded';
comment on column consent.created_at is 'When the row was written';
comment on column consent.updated_at is 'When the row last changed';
comment on column consent.created_by is 'Service that recorded it';
comment on column consent.updated_by is 'Service that last changed the row';

create table customer_data_version (
    application_id uuid not null,
    version_number integer not null,
    data_source varchar(10) not null,
    payload bytea not null,
    recorded_at timestamptz not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(100) not null,
    updated_by varchar(100) not null,
    constraint pk_customer_data_version primary key (application_id, version_number),
    constraint fk_customer_data_version_application
    foreign key (application_id) references application_record (application_id),
    constraint ck_customer_data_version_number check (version_number > 0),
    constraint ck_customer_data_version_source check (data_source in ('CHIP', 'OCR', 'CUSTOMER'))
);
comment on table customer_data_version is
'Each change of the customer data as a new version; rows are never changed (PRD-001 FR-013).';
comment on column customer_data_version.application_id is 'Application';
comment on column customer_data_version.version_number is 'Number of the version, from 1';
comment on column customer_data_version.data_source is 'Where the change came from';
comment on column customer_data_version.payload is
'Every known value with its source, encrypted with AES-256-GCM (PRD-003 FR-004)';
comment on column customer_data_version.recorded_at is 'When the version was recorded';
comment on column customer_data_version.created_at is 'When the row was written';
comment on column customer_data_version.updated_at is 'When the row last changed';
comment on column customer_data_version.created_by is 'Service that made the change';
comment on column customer_data_version.updated_by is 'Service that last changed the row';

create table request_key (
    application_id uuid not null,
    idempotency_key varchar(100) not null,
    fingerprint char(64) not null,
    result_reference varchar(64) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_request_key primary key (application_id, idempotency_key)
);
comment on table request_key is
'[system-managed] Idempotency keys used, kept with the application (PRD-001 FR-004).';
comment on column request_key.application_id is 'Application';
comment on column request_key.idempotency_key is 'Key of the request';
comment on column request_key.fingerprint is 'Keyed digest of the request';
comment on column request_key.result_reference is 'Record the request produced or found';
comment on column request_key.created_at is 'When the request ran';
comment on column request_key.updated_at is 'When the row last changed';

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

-- Removes the customer data of an application whose period has ended and that is not held. Nothing
-- else may delete or change a consent or a version of the data.
create function erase_application(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
begin
    update retention_state set erased_at = now(), updated_at = now()
    where application_id = target and erased_at is null and not legal_hold
    and coalesce(closed_ends_at, status_ends_at) <= now();
    if not found then
        return false;
    end if;
    delete from request_key where application_id = target;
    delete from consent where application_id = target;
    delete from customer_data_version where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role adds consents and versions and reads them; it can neither change nor delete one.
grant usage on schema public to application_app, application_relay;
grant select, insert, update on application_record, retention_state to application_app;
grant select, insert on consent, customer_data_version to application_app;
grant select, insert, delete on request_key, inbox_event, outbox_event to application_app;
grant select, update on audit_sequence to application_app;
grant execute on function erase_application(uuid) to application_app;
grant select on outbox_event to application_relay;
create publication application_outbox for table outbox_event with (publish = 'insert');
