-- Cases, assignments and proposals of review (SAD-001 Data), with the platform tables of SAD-003.

create table review_case (
    case_id uuid not null,
    application_id uuid not null,
    command_id uuid not null,
    decision_id uuid,
    priority varchar(6) not null,
    risk_reasons varchar(1000) not null,
    status varchar(8) not null,
    opened_at timestamptz not null,
    due_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'review',
    updated_by varchar(100) not null default 'review',
    constraint pk_review_case primary key (case_id),
    constraint uk_review_case_command unique (application_id, command_id),
    constraint ck_review_case_priority check (priority in ('HIGH', 'NORMAL')),
    constraint ck_review_case_status check (status in ('OPEN', 'PROPOSED', 'DECIDED', 'CLOSED'))
);
create index ix_review_case_queue on review_case (priority, opened_at, case_id)
where status in ('OPEN', 'PROPOSED');
comment on table review_case is
'[pii] One application that people decide about (FR-032).';
comment on column review_case.case_id is 'The case';
comment on column review_case.application_id is 'The application';
comment on column review_case.command_id is 'The command of onboarding it answers';
comment on column review_case.decision_id is 'The risk decision behind it';
comment on column review_case.priority is 'HIGH or NORMAL; HIGH sorts first';
comment on column review_case.risk_reasons is 'Why the rules sent it, in codes';
comment on column review_case.status is 'OPEN, PROPOSED, DECIDED or CLOSED';
comment on column review_case.opened_at is 'When it was opened';
comment on column review_case.due_at is 'From when on it is late (NFR-009)';
comment on column review_case.created_at is 'When the row was written';
comment on column review_case.updated_at is 'When the row last changed';
comment on column review_case.created_by is 'Who wrote the row';
comment on column review_case.updated_by is 'Who last changed it';

create table case_assignment (
    assignment_id uuid not null,
    case_id uuid not null,
    reviewer varchar(100) not null,
    assigned_at timestamptz not null,
    released_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'review',
    updated_by varchar(100) not null default 'review',
    constraint pk_case_assignment primary key (assignment_id),
    constraint fk_case_assignment_case foreign key (case_id) references review_case (case_id)
);
-- One reviewer at a time.
create unique index uk_case_assignment_open on case_assignment (case_id)
where released_at is null;
create index ix_case_assignment_case on case_assignment (case_id);
comment on table case_assignment is
'[pii] Who held each case and when (FR-032).';
comment on column case_assignment.assignment_id is 'The assignment';
comment on column case_assignment.case_id is 'The case';
comment on column case_assignment.reviewer is 'Subject of the token of the reviewer';
comment on column case_assignment.assigned_at is 'When the case was taken';
comment on column case_assignment.released_at is 'When it was given up';
comment on column case_assignment.created_at is 'When the row was written';
comment on column case_assignment.updated_at is 'When the row last changed';
comment on column case_assignment.created_by is 'Who wrote the row';
comment on column case_assignment.updated_by is 'Who last changed it';

create table case_proposal (
    proposal_id uuid not null,
    case_id uuid not null,
    reason_code varchar(40) not null,
    proposer varchar(100) not null,
    proposed_at timestamptz not null,
    confirmer varchar(100),
    agreed boolean,
    answered_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'review',
    updated_by varchar(100) not null default 'review',
    constraint pk_case_proposal primary key (proposal_id),
    constraint fk_case_proposal_case foreign key (case_id) references review_case (case_id),
    constraint ck_case_proposal_two_people check (confirmer is null or confirmer <> proposer)
);
-- One proposal waits for an answer at a time.
create unique index uk_case_proposal_open on case_proposal (case_id)
where answered_at is null;
create index ix_case_proposal_case on case_proposal (case_id);
comment on table case_proposal is
'[pii] Each proposed outcome and the answer of a second person (FR-033).';
comment on column case_proposal.proposal_id is 'The proposal';
comment on column case_proposal.case_id is 'The case';
comment on column case_proposal.reason_code is 'The reason, which names the outcome';
comment on column case_proposal.proposer is 'Subject of the person who proposed';
comment on column case_proposal.proposed_at is 'When';
comment on column case_proposal.confirmer is 'Subject of the person who answered';
comment on column case_proposal.agreed is 'Whether that person confirmed it';
comment on column case_proposal.answered_at is 'When';
comment on column case_proposal.created_at is 'When the row was written';
comment on column case_proposal.updated_at is 'When the row last changed';
comment on column case_proposal.created_by is 'Who wrote the row';
comment on column case_proposal.updated_by is 'Who last changed it';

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
    delete from case_proposal where case_id in
    (select case_id from review_case where application_id = target);
    delete from case_assignment where case_id in
    (select case_id from review_case where application_id = target);
    delete from review_case where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to review_app, review_relay;
grant select, insert, update on review_case, case_assignment, case_proposal to review_app;
grant select, insert, update on retention_state to review_app;
grant select, insert, delete on inbox_event, outbox_event to review_app;
grant select, update on audit_sequence to review_app;
grant execute on function erase_application(uuid) to review_app;
grant select on outbox_event to review_relay;
create publication review_outbox for table outbox_event with (publish = 'insert');
