-- Checks, captures and policies of ekyc (SAD-001 Data), with the platform tables of SAD-003.

create table ekyc_check (
    check_id uuid not null,
    application_id uuid not null,
    command_id uuid not null,
    outcome varchar(12) not null,
    checked_at timestamptz not null,
    policy_version varchar(40) not null,
    reason_codes varchar(1000) not null,
    chip_authentic boolean,
    adult boolean,
    citizen boolean,
    face_score double precision,
    attack_score double precision,
    text_confidence double precision,
    model_versions varchar(1000),
    face_pass double precision,
    face_review double precision,
    attack_review double precision,
    attack_reject double precision,
    text_threshold double precision,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'ekyc',
    updated_by varchar(100) not null default 'ekyc',
    constraint pk_ekyc_check primary key (check_id),
    constraint uk_ekyc_check_command unique (application_id, command_id),
    constraint ck_ekyc_check_outcome check (outcome in ('PASSED', 'INCONCLUSIVE', 'RECAPTURE', 'FAILED'))
);
comment on table ekyc_check is
'[pii] One check of the captures of an application: scores and codes, no image and no data (FR-025).';
comment on column ekyc_check.check_id is 'The check';
comment on column ekyc_check.application_id is 'The application';
comment on column ekyc_check.command_id is 'The command it answered';
comment on column ekyc_check.outcome is 'PASSED, INCONCLUSIVE, RECAPTURE or FAILED';
comment on column ekyc_check.checked_at is 'When it was checked';
comment on column ekyc_check.policy_version is 'The approved thresholds that were applied';
comment on column ekyc_check.reason_codes is 'Why, in codes separated by commas';
comment on column ekyc_check.chip_authentic is 'Whether the security object of the chip is genuine';
comment on column ekyc_check.adult is 'Whether the applicant was 18 or over on the day of submission';
comment on column ekyc_check.citizen is 'Whether the applicant is a Vietnamese citizen';
comment on column ekyc_check.face_score is 'Likeness of the selfie and the portrait of the chip';
comment on column ekyc_check.attack_score is 'How likely the selfie is a presentation attack';
comment on column ekyc_check.text_confidence is 'How sure the vendor read the printed text';
comment on column ekyc_check.model_versions is 'The vendor models, separated by commas';
comment on column ekyc_check.face_pass is 'From this likeness the faces matched';
comment on column ekyc_check.face_review is 'Below this likeness they did not';
comment on column ekyc_check.attack_review is 'From this score a selfie was uncertain';
comment on column ekyc_check.attack_reject is 'From this score it was an attack';
comment on column ekyc_check.text_threshold is 'Below this confidence the text was uncertain';
comment on column ekyc_check.created_at is 'When the row was written';
comment on column ekyc_check.updated_at is 'When the row last changed';
comment on column ekyc_check.created_by is 'Who wrote the row';
comment on column ekyc_check.updated_by is 'Who last changed it';

create table capture_attempt (
    application_id uuid not null,
    attempt_number integer not null,
    check_id uuid not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'ekyc',
    updated_by varchar(100) not null default 'ekyc',
    constraint pk_capture_attempt primary key (application_id, attempt_number),
    constraint fk_capture_attempt_check foreign key (check_id) references ekyc_check (check_id)
);
comment on table capture_attempt is
'[pii] Each capture of an application that did not pass; three of them fail the check (FR-025).';
comment on column capture_attempt.application_id is 'The application';
comment on column capture_attempt.attempt_number is '1 for the first';
comment on column capture_attempt.check_id is 'The check of this capture';
comment on column capture_attempt.created_at is 'When the row was written';
comment on column capture_attempt.updated_at is 'When the row last changed';
comment on column capture_attempt.created_by is 'Who wrote the row';
comment on column capture_attempt.updated_by is 'Who last changed it';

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

create index ix_capture_attempt_check on capture_attempt (check_id);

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
    delete from capture_attempt where application_id = target;
    delete from ekyc_check where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to ekyc_app, ekyc_relay;
grant select, insert on ekyc_check, capture_attempt, policy_version to ekyc_app;
grant select, insert, update on retention_state to ekyc_app;
grant select, insert, delete on inbox_event, outbox_event to ekyc_app;
grant select, update on audit_sequence to ekyc_app;
grant execute on function erase_application(uuid) to ekyc_app;
grant select on outbox_event to ekyc_relay;
create publication ekyc_outbox for table outbox_event with (publish = 'insert');
