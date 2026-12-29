-- Screening checks, identity numbers, the blocklist and policies of screening (SAD-001 Data), with the
-- platform tables of SAD-003.

create table screening_check (
    screening_id uuid not null,
    application_id uuid not null,
    command_id uuid not null,
    outcome varchar(5) not null,
    screened_at timestamptz not null,
    policy_version varchar(40) not null,
    list_versions varchar(1000) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'screening',
    updated_by varchar(100) not null default 'screening',
    constraint pk_screening_check primary key (screening_id),
    constraint uk_screening_check_command unique (application_id, command_id),
    constraint ck_screening_check_outcome check (outcome in ('CLEAR', 'HIT'))
);
comment on table screening_check is
'[pii] One screening of one application (PRD-001 FR-026, FR-027).';
comment on column screening_check.screening_id is 'The check';
comment on column screening_check.application_id is 'The application';
comment on column screening_check.command_id is 'The command it answered';
comment on column screening_check.outcome is 'CLEAR or HIT';
comment on column screening_check.screened_at is 'When the lists were searched';
comment on column screening_check.policy_version is 'The approved thresholds that were applied';
comment on column screening_check.list_versions is 'Each searched list with its version';
comment on column screening_check.created_at is 'When the row was written';
comment on column screening_check.updated_at is 'When the row last changed';
comment on column screening_check.created_by is 'Who wrote the row';
comment on column screening_check.updated_by is 'Who last changed it';

create table possible_match (
    screening_id uuid not null,
    match_number integer not null,
    match_source varchar(20) not null,
    list_name varchar(200) not null,
    list_version varchar(100) not null,
    score double precision not null,
    topic varchar(100) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'screening',
    updated_by varchar(100) not null default 'screening',
    constraint pk_possible_match primary key (screening_id, match_number),
    constraint fk_possible_match_check foreign key (screening_id) references screening_check (screening_id)
);
comment on table possible_match is
'[pii] What a screening found; lists and scores, never a name (PRD-002 FR-015).';
comment on column possible_match.screening_id is 'The check';
comment on column possible_match.match_number is 'Order within the check';
comment on column possible_match.match_source is 'Where it comes from';
comment on column possible_match.list_name is 'The list that matched';
comment on column possible_match.list_version is 'The version of that list';
comment on column possible_match.score is 'How close the match is';
comment on column possible_match.topic is 'Kind of entry';
comment on column possible_match.created_at is 'When the row was written';
comment on column possible_match.updated_at is 'When the row last changed';
comment on column possible_match.created_by is 'Who wrote the row';
comment on column possible_match.updated_by is 'Who last changed it';

create table identity_hash (
    application_id uuid not null,
    number_hash varchar(64),
    closed boolean not null default false,
    status_sequence bigint not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'screening',
    updated_by varchar(100) not null default 'screening',
    constraint pk_identity_hash primary key (application_id)
);
comment on table identity_hash is
'[pii] The keyed identity number of each application, and whether it is open (PRD-001 FR-027).';
comment on column identity_hash.application_id is 'The application';
comment on column identity_hash.number_hash is 'Keyed hash of the identity number, once screened';
comment on column identity_hash.closed is 'Whether the application has ended';
comment on column identity_hash.status_sequence is 'Number of the last status applied';
comment on column identity_hash.created_at is 'When the row was written';
comment on column identity_hash.updated_at is 'When the row last changed';
comment on column identity_hash.created_by is 'Who wrote the row';
comment on column identity_hash.updated_by is 'Who last changed it';

create table blocklist_import (
    import_id uuid not null,
    list_version bigint generated always as identity,
    proposed_by varchar(100) not null,
    approved_by varchar(100),
    approved_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'screening',
    updated_by varchar(100) not null default 'screening',
    constraint pk_blocklist_import primary key (import_id),
    constraint uk_blocklist_import_version unique (list_version),
    constraint ck_blocklist_import_two_people check (approved_by <> proposed_by)
);
comment on table blocklist_import is
'[personal-staff] Versions of the blocklist and the two people behind each (SAD-001 Versioned policies).';
comment on column blocklist_import.import_id is 'The import';
comment on column blocklist_import.list_version is 'Number of the version';
comment on column blocklist_import.proposed_by is 'Subject of the person who proposed it';
comment on column blocklist_import.approved_by is 'Subject of the person who approved it';
comment on column blocklist_import.approved_at is 'When it was approved';
comment on column blocklist_import.created_at is 'When the row was written';
comment on column blocklist_import.updated_at is 'When the row last changed';
comment on column blocklist_import.created_by is 'Who wrote the row';
comment on column blocklist_import.updated_by is 'Who last changed it';

create table blocklist_entry (
    import_id uuid not null,
    number_hash varchar(64) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'screening',
    updated_by varchar(100) not null default 'screening',
    constraint pk_blocklist_entry primary key (import_id, number_hash),
    constraint fk_blocklist_entry_import foreign key (import_id) references blocklist_import (import_id)
);
comment on table blocklist_entry is
'[pii] One listed identity number, as a keyed hash.';
comment on column blocklist_entry.import_id is 'The import';
comment on column blocklist_entry.number_hash is 'Keyed hash of the identity number';
comment on column blocklist_entry.created_at is 'When the row was written';
comment on column blocklist_entry.updated_at is 'When the row last changed';
comment on column blocklist_entry.created_by is 'Who wrote the row';
comment on column blocklist_entry.updated_by is 'Who last changed it';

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
'[system-managed] Each policy file the service ran with (SAD-001 Versioned policies).';
comment on column policy_version.policy_version is 'Version of the file';
comment on column policy_version.content_hash is 'SHA-256 of the file';
comment on column policy_version.approver is 'Who approved it';
comment on column policy_version.approved_at is 'When it was approved';
comment on column policy_version.created_at is 'When the row was written';
comment on column policy_version.updated_at is 'When the row last changed';

create index ix_screening_check_application on screening_check (application_id);
create index ix_identity_hash_number on identity_hash (number_hash) where not closed;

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
    delete from possible_match
    where screening_id in (select screening_id from screening_check where application_id = target);
    delete from screening_check where application_id = target;
    delete from identity_hash where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to screening_app, screening_relay;
grant select, insert on screening_check, possible_match, blocklist_entry, policy_version to screening_app;
grant select, insert, update on identity_hash, blocklist_import to screening_app;
grant select, insert, update on retention_state to screening_app;
grant select, insert, delete on inbox_event, outbox_event to screening_app;
grant select, update on audit_sequence to screening_app;
grant execute on function erase_application(uuid) to screening_app;
grant select on outbox_event to screening_relay;
create publication screening_outbox for table outbox_event with (publish = 'insert');
