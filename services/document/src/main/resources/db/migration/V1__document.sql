-- Data keys, files, read grants and signings of the document service (SAD-001 Data, SAD-003 Files), with
-- the platform tables of SAD-003.

create table application_key (
    application_id uuid not null,
    wrapped_key varchar(500),
    closed boolean not null default false,
    status_sequence bigint not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'document',
    updated_by varchar(100) not null default 'document',
    constraint pk_application_key primary key (application_id)
);
comment on table application_key is
'[pii] The wrapped data key of each application, and whether it has ended (DEC-017 Q2).';
comment on column application_key.application_id is 'The application';
comment on column application_key.wrapped_key is 'Data key, wrapped by the key service';
comment on column application_key.closed is 'Whether the application has ended';
comment on column application_key.status_sequence is 'Number of the last status applied';
comment on column application_key.created_at is 'When the row was written';
comment on column application_key.updated_at is 'When the row last changed';
comment on column application_key.created_by is 'Who wrote the row';
comment on column application_key.updated_by is 'Who last changed it';

create table stored_file (
    file_id uuid not null,
    application_id uuid not null,
    file_kind varchar(20) not null,
    media_type varchar(10) not null,
    content_digest varchar(64) not null,
    size_bytes bigint not null,
    uploaded_at timestamptz not null,
    object_key varchar(200),
    object_digest varchar(64),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'document',
    updated_by varchar(100) not null default 'document',
    constraint pk_stored_file primary key (file_id),
    constraint ck_stored_file_size check (size_bytes between 1 and 10485760),
    constraint ck_stored_file_object check ((object_key is null) = (object_digest is null))
);
comment on table stored_file is
'[pii] One file of an application; its content is encrypted in the object store (PRD-001 FR-020).';
comment on column stored_file.file_id is 'The file';
comment on column stored_file.application_id is 'The application';
comment on column stored_file.file_kind is 'What the file is';
comment on column stored_file.media_type is 'Type told from the content';
comment on column stored_file.content_digest is 'SHA-256 of the content';
comment on column stored_file.size_bytes is 'Length of the content';
comment on column stored_file.uploaded_at is 'When it arrived';
comment on column stored_file.object_key is 'Where the encrypted content is, once the store holds it';
comment on column stored_file.object_digest is 'SHA-256 of the encrypted content, which backups check';
comment on column stored_file.created_at is 'When the row was written';
comment on column stored_file.updated_at is 'When the row last changed';
comment on column stored_file.created_by is 'Who wrote the row';
comment on column stored_file.updated_by is 'Who last changed it';

create table read_grant (
    grant_hash varchar(64) not null,
    application_id uuid not null,
    file_id uuid not null,
    reader varchar(40) not null,
    purpose varchar(60) not null,
    expires_at timestamptz not null,
    used_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'document',
    updated_by varchar(100) not null default 'document',
    constraint pk_read_grant primary key (grant_hash),
    constraint fk_read_grant_file foreign key (file_id) references stored_file (file_id)
);
comment on table read_grant is
'[pii] The right to read one file once (PRD-001 FR-021).';
comment on column read_grant.grant_hash is 'SHA-256 of the secret of the grant';
comment on column read_grant.application_id is 'The application';
comment on column read_grant.file_id is 'The file';
comment on column read_grant.reader is 'The service that may read';
comment on column read_grant.purpose is 'Why it reads';
comment on column read_grant.expires_at is 'When the grant ends';
comment on column read_grant.used_at is 'When it was used';
comment on column read_grant.created_at is 'When the row was written';
comment on column read_grant.updated_at is 'When the row last changed';
comment on column read_grant.created_by is 'Who wrote the row';
comment on column read_grant.updated_by is 'Who last changed it';

create table signing (
    application_id uuid not null,
    command_id uuid not null,
    terms_version varchar(40) not null,
    terms_digest varchar(64) not null,
    signing_state varchar(10) not null,
    operation_id uuid not null,
    provider_reference varchar(100),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'document',
    updated_by varchar(100) not null default 'document',
    constraint pk_signing primary key (application_id, command_id),
    constraint uk_signing_operation unique (operation_id),
    constraint ck_signing_state check (signing_state in ('STARTED', 'DECLINED', 'CONFIRMED', 'SIGNED', 'VOIDED'))
);
comment on table signing is
'[pii] One signing of the terms (PRD-001 FR-022).';
comment on column signing.application_id is 'The application';
comment on column signing.command_id is 'The command it answers';
comment on column signing.terms_version is 'Version of the terms';
comment on column signing.terms_digest is 'SHA-256 of the terms that the customer saw';
comment on column signing.signing_state is 'How far the signing is';
comment on column signing.operation_id is 'Operation of integration that started it';
comment on column signing.provider_reference is 'Reference of the provider';
comment on column signing.created_at is 'When the row was written';
comment on column signing.updated_at is 'When the row last changed';
comment on column signing.created_by is 'Who wrote the row';
comment on column signing.updated_by is 'Who last changed it';

create table pending_deletion (
    object_key varchar(200) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_pending_deletion primary key (object_key)
);
comment on table pending_deletion is
'[system-managed] Objects that nothing refers to any more and that the object store still holds.';
comment on column pending_deletion.object_key is 'Where the object is';
comment on column pending_deletion.created_at is 'When the object was left';
comment on column pending_deletion.updated_at is 'When the row last changed';

create table policy_version (
    policy_version varchar(40) not null,
    content_hash varchar(64) not null,
    approver varchar(200) not null,
    approved_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_policy_version primary key (policy_version)
);
comment on table policy_version is
'[system-managed] Each version of the terms the service ran with (SAD-001 Versioned policies).';
comment on column policy_version.policy_version is 'Version of the terms';
comment on column policy_version.content_hash is 'SHA-256 of the terms';
comment on column policy_version.approver is 'Who approved it';
comment on column policy_version.approved_at is 'When it was approved';
comment on column policy_version.created_at is 'When the row was written';
comment on column policy_version.updated_at is 'When the row last changed';


create index ix_stored_file_application on stored_file (application_id);
create index ix_read_grant_file on read_grant (file_id);
create index ix_signing_confirmed on signing (updated_at) where signing_state = 'CONFIRMED';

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

-- Removes the records of an application whose period has ended and that is not held. The wrapped data
-- key goes first, so that nothing in the object store can be read any more; its objects are deleted
-- afterwards. Nothing else may delete the history of an application.
create function erase_application(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
begin
    update retention_state set erased_at = now(), updated_at = now()
    where application_id = target and erased_at is null and not legal_hold
    and coalesce(closed_ends_at, status_ends_at) <= now();
    if not found then
        return false;
    end if;
    delete from application_key where application_id = target;
    insert into pending_deletion (object_key)
    select object_key from stored_file where application_id = target and object_key is not null;
    delete from read_grant where application_id = target;
    delete from signing where application_id = target;
    delete from stored_file where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to document_app, document_relay;
grant select, insert on policy_version to document_app;
grant select, insert, update on application_key, stored_file, read_grant, signing to document_app;
grant select, insert, delete on pending_deletion to document_app;
grant select, insert, update on retention_state to document_app;
grant select, insert, delete on inbox_event, outbox_event to document_app;
grant select, update on audit_sequence to document_app;
grant execute on function erase_application(uuid) to document_app;
grant select on outbox_event to document_relay;
create publication document_outbox for table outbox_event with (publish = 'insert');
