-- Decisions, their inputs and the rules of risk (SAD-001 Data), with the platform tables of SAD-003.

create table risk_decision (
    decision_id uuid not null,
    application_id uuid not null,
    command_id uuid not null,
    outcome varchar(7) not null,
    score integer not null,
    reason_codes varchar(1000) not null,
    decided_at timestamptz not null,
    policy_version varchar(40) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'risk',
    updated_by varchar(100) not null default 'risk',
    constraint pk_risk_decision primary key (decision_id),
    constraint uk_risk_decision_command unique (application_id, command_id),
    constraint ck_risk_decision_outcome check (outcome in ('APPROVE', 'REVIEW', 'REJECT'))
);
comment on table risk_decision is
'[pii] One decision of the rules about an application (FR-029).';
comment on column risk_decision.decision_id is 'The decision';
comment on column risk_decision.application_id is 'The application';
comment on column risk_decision.command_id is 'The command it answered';
comment on column risk_decision.outcome is 'APPROVE, REVIEW or REJECT';
comment on column risk_decision.score is 'Sum of the points of the weak signals';
comment on column risk_decision.reason_codes is 'Why, in codes separated by commas';
comment on column risk_decision.decided_at is 'When it was decided';
comment on column risk_decision.policy_version is 'The approved rules that were applied';
comment on column risk_decision.created_at is 'When the row was written';
comment on column risk_decision.updated_at is 'When the row last changed';
comment on column risk_decision.created_by is 'Who wrote the row';
comment on column risk_decision.updated_by is 'Who last changed it';

create table decision_input (
    decision_id uuid not null,
    ekyc_check_id uuid,
    ekyc_passed boolean,
    adult boolean,
    citizen boolean,
    face_score double precision,
    attack_score double precision,
    text_confidence double precision,
    screening_check_id uuid,
    screening_hit boolean,
    screening_codes varchar(1000),
    sim_owner varchar(11) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'risk',
    updated_by varchar(100) not null default 'risk',
    constraint pk_decision_input primary key (decision_id),
    constraint fk_decision_input_decision foreign key (decision_id)
    references risk_decision (decision_id),
    constraint ck_decision_input_owner check (sim_owner in ('MATCH', 'MISMATCH', 'UNAVAILABLE'))
);
comment on table decision_input is
'[pii] What each decision was made from, so that it can be repeated (FR-029, FR-030).';
comment on column decision_input.decision_id is 'The decision';
comment on column decision_input.ekyc_check_id is 'The eKYC check, when one was read';
comment on column decision_input.ekyc_passed is 'Whether every part of the capture passed';
comment on column decision_input.adult is 'Whether the applicant was 18 or over';
comment on column decision_input.citizen is 'Whether the applicant is a Vietnamese citizen';
comment on column decision_input.face_score is 'Likeness of the selfie and the chip portrait';
comment on column decision_input.attack_score is 'How likely the selfie is an attack';
comment on column decision_input.text_confidence is 'How sure the printed text was read';
comment on column decision_input.screening_check_id is 'The screening, when one was read';
comment on column decision_input.screening_hit is 'Whether anything matched';
comment on column decision_input.screening_codes is 'The kinds of match, separated by commas';
comment on column decision_input.sim_owner is 'MATCH, MISMATCH or UNAVAILABLE';
comment on column decision_input.created_at is 'When the row was written';
comment on column decision_input.updated_at is 'When the row last changed';
comment on column decision_input.created_by is 'Who wrote the row';
comment on column decision_input.updated_by is 'Who last changed it';

create table policy_version (
    policy_version varchar(40) not null,
    content_hash varchar(64) not null,
    approver varchar(200) not null,
    approved_at timestamptz not null,
    face_comfort double precision not null,
    attack_comfort double precision not null,
    text_comfort double precision not null,
    face_points integer not null,
    attack_points integer not null,
    text_points integer not null,
    review_score integer not null,
    reject_score integer not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_policy_version primary key (policy_version)
);
comment on table policy_version is
'[system-managed] Each rule file the service ran with, with its values (SAD-001, FR-029).';
comment on column policy_version.policy_version is 'Version of the file';
comment on column policy_version.content_hash is 'SHA-256 of the file';
comment on column policy_version.approver is 'Who approved it';
comment on column policy_version.approved_at is 'When it was approved';
comment on column policy_version.face_comfort is 'A likeness below this is a weak signal';
comment on column policy_version.attack_comfort is 'An attack score from this is a weak signal';
comment on column policy_version.text_comfort is 'A text confidence below this is a weak signal';
comment on column policy_version.face_points is 'Points of a weak face match';
comment on column policy_version.attack_points is 'Points of a weak liveness result';
comment on column policy_version.text_points is 'Points of a weakly read card';
comment on column policy_version.review_score is 'From this score a person decides';
comment on column policy_version.reject_score is 'From this score the application is rejected';
comment on column policy_version.created_at is 'When the row was written';
comment on column policy_version.updated_at is 'When the row last changed';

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
    delete from decision_input where decision_id in
    (select decision_id from risk_decision where application_id = target);
    delete from risk_decision where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to risk_app, risk_relay;
grant select, insert on risk_decision, decision_input, policy_version to risk_app;
grant select, insert, update on retention_state to risk_app;
grant select, insert, delete on inbox_event, outbox_event to risk_app;
grant select, update on audit_sequence to risk_app;
grant execute on function erase_application(uuid) to risk_app;
grant select on outbox_event to risk_relay;
create publication risk_outbox for table outbox_event with (publish = 'insert');
