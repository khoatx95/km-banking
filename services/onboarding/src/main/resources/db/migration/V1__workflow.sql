-- The workflow of each application and the bookkeeping of onboarding (PRD-001, PRD-003, SAD-001,
-- SAD-003). No name, identity number or phone number is stored here.

create table application_workflow (
    application_id uuid not null,
    subject_id uuid not null,
    device_thumbprint char(64) not null,
    workflow_version integer not null,
    status varchar(20) not null,
    status_since timestamptz not null,
    status_sequence bigint not null,
    reason_code varchar(40),
    consents varchar(100) not null,
    passkey_registered boolean not null,
    ekyc_check_id uuid,
    screening_check_id uuid,
    screened_at timestamptz,
    phone_owner varchar(20),
    decision_id uuid,
    decision_made boolean not null,
    signed_terms_digest char(64),
    row_version bigint not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(100) not null,
    updated_by varchar(100) not null,
    constraint pk_application_workflow primary key (application_id),
    constraint ck_application_workflow_status check (
        status in (
            'DRAFT', 'EKYC_PENDING', 'SCREENING_PENDING', 'DECISION_PENDING', 'IN_REVIEW',
            'SIGNING_PENDING', 'PROVISIONING', 'MANUAL_RECOVERY', 'COMPENSATING', 'COMPLETED',
            'REJECTED', 'EXPIRED', 'CANCELLED', 'FAILED'
        )
    )
);
-- One open application for each verified phone number (PRD-001 FR-001).
create unique index uk_application_workflow_open on application_workflow (subject_id)
where status not in ('COMPLETED', 'REJECTED', 'EXPIRED', 'CANCELLED', 'FAILED');
create index ix_application_workflow_status on application_workflow (status, status_since);
comment on table application_workflow is 'Where each application is (PRD-001 FR-002, FR-003).';
comment on column application_workflow.application_id is 'Application';
comment on column application_workflow.subject_id is
'Holder of the verified phone number: an ID of the identity service';
comment on column application_workflow.device_thumbprint is 'SHA-256 of the public key of the bound device';
comment on column application_workflow.workflow_version is 'Workflow version the application started with';
comment on column application_workflow.status is 'Status of the application';
comment on column application_workflow.status_since is 'When the status was entered';
comment on column application_workflow.status_sequence is 'Number of status changes';
comment on column application_workflow.reason_code is 'Neutral reason of the last change';
comment on column application_workflow.consents is 'Purposes of the consents recorded';
comment on column application_workflow.passkey_registered is 'Whether a passkey is registered';
comment on column application_workflow.ekyc_check_id is 'Check of the ekyc service';
comment on column application_workflow.screening_check_id is 'Check of the screening service';
comment on column application_workflow.screened_at is 'When the last screening ended';
comment on column application_workflow.phone_owner is 'Outcome of the SIM owner check';
comment on column application_workflow.decision_id is 'Decision of the risk service';
comment on column application_workflow.decision_made is 'Whether a risk or review decision was made';
comment on column application_workflow.signed_terms_digest is 'Digest of the terms the customer signed';
comment on column application_workflow.row_version is 'Number of changes of the row';
comment on column application_workflow.created_at is 'When the application started';
comment on column application_workflow.updated_at is 'When the row last changed';
comment on column application_workflow.created_by is 'Who started it';
comment on column application_workflow.updated_by is 'Who last changed it';

create table workflow_transition (
    transition_id uuid not null,
    application_id uuid not null,
    from_status varchar(20) not null,
    event_code varchar(60) not null,
    to_status varchar(20),
    ignored_reason varchar(40),
    occurred_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_workflow_transition primary key (transition_id),
    constraint fk_workflow_transition_application
    foreign key (application_id) references application_workflow (application_id)
);
create index ix_workflow_transition_application on workflow_transition (application_id, occurred_at);
comment on table workflow_transition is
'[system-managed] Each status change and each event that changed nothing (PRD-001 FR-007).';
comment on column workflow_transition.transition_id is 'Row';
comment on column workflow_transition.application_id is 'Application';
comment on column workflow_transition.from_status is 'Status before';
comment on column workflow_transition.event_code is 'What happened';
comment on column workflow_transition.to_status is 'Status after, empty when nothing changed';
comment on column workflow_transition.ignored_reason is 'Why nothing changed';
comment on column workflow_transition.occurred_at is 'When it happened';
comment on column workflow_transition.created_at is 'When the row was written';
comment on column workflow_transition.updated_at is 'When the row last changed';

create table workflow_command (
    command_id uuid not null,
    application_id uuid not null,
    step varchar(30) not null,
    sent_count integer not null,
    opened_at timestamptz not null,
    next_send_at timestamptz,
    closed_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_workflow_command primary key (command_id),
    constraint fk_workflow_command_application
    foreign key (application_id) references application_workflow (application_id)
);
-- One open command for each step (SAD-001 Commands and results).
create unique index uk_workflow_command_open on workflow_command (application_id, step)
where closed_at is null;
create index ix_workflow_command_due on workflow_command (next_send_at)
where closed_at is null;
comment on table workflow_command is '[system-managed] Commands sent and whether they were answered.';
comment on column workflow_command.command_id is 'Command, the same in every send';
comment on column workflow_command.application_id is 'Application';
comment on column workflow_command.step is 'Which step';
comment on column workflow_command.sent_count is 'How often it was sent';
comment on column workflow_command.opened_at is 'First send';
comment on column workflow_command.next_send_at is 'When it is sent again';
comment on column workflow_command.closed_at is 'When it was answered or given up';
comment on column workflow_command.created_at is 'When the row was written';
comment on column workflow_command.updated_at is 'When the row last changed';

create table workflow_timer (
    application_id uuid not null,
    timer_kind varchar(20) not null,
    due_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_workflow_timer primary key (application_id, timer_kind),
    constraint fk_workflow_timer_application
    foreign key (application_id) references application_workflow (application_id),
    constraint ck_workflow_timer_kind check (timer_kind in ('DRAFT_EXPIRY', 'STEP_LIMIT', 'SIGNING_LIMIT'))
);
create index ix_workflow_timer_due on workflow_timer (due_at);
comment on table workflow_timer is '[system-managed] Durable timers (PRD-001 FR-005).';
comment on column workflow_timer.application_id is 'Application';
comment on column workflow_timer.timer_kind is 'What the timer limits';
comment on column workflow_timer.due_at is 'When it is due';
comment on column workflow_timer.created_at is 'When the row was written';
comment on column workflow_timer.updated_at is 'When the row last changed';

create table step_request (
    scope_id uuid not null,
    idempotency_key varchar(100) not null,
    fingerprint char(64) not null,
    application_id uuid not null,
    status varchar(20) not null,
    next_action varchar(30) not null,
    reason_code varchar(40),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_step_request primary key (scope_id, idempotency_key)
);
create index ix_step_request_application on step_request (application_id);
comment on table step_request is
'[system-managed] Idempotency keys of steps with the first response (PRD-001 FR-004).';
comment on column step_request.scope_id is 'Application, or the subject for a start';
comment on column step_request.idempotency_key is 'Key of the request';
comment on column step_request.fingerprint is 'SHA-256 of the request';
comment on column step_request.application_id is 'Application of the response';
comment on column step_request.status is 'Status in the first response';
comment on column step_request.next_action is 'Next action in the first response';
comment on column step_request.reason_code is 'Reason in the first response';
comment on column step_request.created_at is 'When the row was written';
comment on column step_request.updated_at is 'When the row last changed';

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
    delete from step_request where application_id = target;
    delete from workflow_timer where application_id = target;
    delete from workflow_command where application_id = target;
    delete from workflow_transition where application_id = target;
    delete from application_workflow where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role cannot change the history.
grant usage on schema public to onboarding_app, onboarding_relay;
grant select, insert, update on application_workflow, retention_state, workflow_command to onboarding_app;
grant select, insert on workflow_transition, step_request to onboarding_app;
grant select, insert, update, delete on workflow_timer to onboarding_app;
grant select, insert, delete on inbox_event, outbox_event to onboarding_app;
grant select, update on audit_sequence to onboarding_app;
grant execute on function erase_application(uuid) to onboarding_app;
grant select on outbox_event to onboarding_relay;
create publication onboarding_outbox for table outbox_event with (publish = 'insert');
