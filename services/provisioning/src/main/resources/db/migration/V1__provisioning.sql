-- Requests, tries and evidence of provisioning (SAD-001 Data), with the platform tables of SAD-003.

create table provisioning_request (
    application_id uuid not null,
    command_id uuid not null,
    decision_id uuid,
    terms_digest varchar(64),
    screened_at timestamptz,
    state varchar(10) not null,
    customer_reference varchar(100),
    account_reference varchar(100),
    tries integer not null,
    attempts integer not null,
    published bigint not null,
    held_until timestamptz,
    cooling_until timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'provisioning',
    updated_by varchar(100) not null default 'provisioning',
    constraint pk_provisioning_request primary key (application_id),
    constraint ck_provisioning_request_state
    check (state in ('OPEN', 'COMPLETED', 'EXHAUSTED', 'CLOSING', 'CLOSED'))
);
comment on table provisioning_request is
'[pii] The one request of an application to open an account (FR-035, NFR-005).';
comment on column provisioning_request.application_id is 'The application, the reference in core banking';
comment on column provisioning_request.command_id is 'The newest command of onboarding';
comment on column provisioning_request.decision_id is 'The risk decision the command names';
comment on column provisioning_request.terms_digest is 'Digest of the signed terms the command names';
comment on column provisioning_request.screened_at is 'When the last screening ran';
comment on column provisioning_request.state is 'OPEN, COMPLETED, EXHAUSTED, CLOSING or CLOSED';
comment on column provisioning_request.customer_reference is 'Customer record in core banking';
comment on column provisioning_request.account_reference is 'Account in core banking';
comment on column provisioning_request.tries is 'Tries of the newest command';
comment on column provisioning_request.attempts is 'Tries of the request altogether';
comment on column provisioning_request.published is 'Events published about the request';
comment on column provisioning_request.held_until is 'Until when a running try holds it';
comment on column provisioning_request.cooling_until is 'Until when an unanswered creation waits';
comment on column provisioning_request.created_at is 'When the row was written';
comment on column provisioning_request.updated_at is 'When the row last changed';
comment on column provisioning_request.created_by is 'Who wrote the row';
comment on column provisioning_request.updated_by is 'Who last changed it';

create table provisioning_attempt (
    application_id uuid not null,
    attempt_number integer not null,
    command_id uuid not null,
    started_at timestamptz not null,
    finished_at timestamptz,
    outcome varchar(60),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'provisioning',
    updated_by varchar(100) not null default 'provisioning',
    constraint pk_provisioning_attempt primary key (application_id, attempt_number),
    constraint fk_provisioning_attempt_request
    foreign key (application_id) references provisioning_request (application_id)
);
comment on table provisioning_attempt is
'[pii] Each try to open or close an account, and how it ended (FR-037).';
comment on column provisioning_attempt.application_id is 'The application';
comment on column provisioning_attempt.attempt_number is 'Number of the try';
comment on column provisioning_attempt.command_id is 'The command it answered';
comment on column provisioning_attempt.started_at is 'When it started';
comment on column provisioning_attempt.finished_at is 'When it ended';
comment on column provisioning_attempt.outcome is 'How it ended, in a code';
comment on column provisioning_attempt.created_at is 'When the row was written';
comment on column provisioning_attempt.updated_at is 'When the row last changed';
comment on column provisioning_attempt.created_by is 'Who wrote the row';
comment on column provisioning_attempt.updated_by is 'Who last changed it';

create table application_proof (
    application_id uuid not null,
    decision_id uuid,
    decision_outcome varchar(10),
    decided_at timestamptz,
    review_outcome varchar(20),
    reviewed_at timestamptz,
    signed_digest varchar(64),
    signed_at timestamptz,
    voided_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'provisioning',
    updated_by varchar(100) not null default 'provisioning',
    constraint pk_application_proof primary key (application_id)
);
comment on table application_proof is
'[pii] What risk, review and document published about each application (FR-035).';
comment on column application_proof.application_id is 'The application';
comment on column application_proof.decision_id is 'The newest decision of the rules';
comment on column application_proof.decision_outcome is 'APPROVE, REVIEW or REJECT';
comment on column application_proof.decided_at is 'When it was published';
comment on column application_proof.review_outcome is 'The newest answer of the reviewers';
comment on column application_proof.reviewed_at is 'When it was published';
comment on column application_proof.signed_digest is 'Digest of the signed terms';
comment on column application_proof.signed_at is 'When they were signed';
comment on column application_proof.voided_at is 'When a signature was last voided';
comment on column application_proof.created_at is 'When the row was written';
comment on column application_proof.updated_at is 'When the row last changed';
comment on column application_proof.created_by is 'Who wrote the row';
comment on column application_proof.updated_by is 'Who last changed it';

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
    delete from provisioning_attempt where application_id = target;
    delete from provisioning_request where application_id = target;
    delete from application_proof where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to provisioning_app, provisioning_relay;
grant select, insert, update on provisioning_request, provisioning_attempt, application_proof
to provisioning_app;
grant select, insert, update on retention_state to provisioning_app;
grant select, insert, delete on inbox_event, outbox_event to provisioning_app;
grant select, update on audit_sequence to provisioning_app;
grant execute on function erase_application(uuid) to provisioning_app;
grant select on outbox_event to provisioning_relay;
create publication provisioning_outbox for table outbox_event with (publish = 'insert');
