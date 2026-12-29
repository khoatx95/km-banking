-- Operations at providers, their callbacks and the bookkeeping of the integration service
-- (PRD-002 FR-005, FR-011, FR-019, FR-020; PRD-003 FR-001 to FR-004 and FR-022; SAD-002, SAD-003).
-- No data sent to or received from a provider is stored here.

create table provider_operation (
    operation_id uuid not null,
    application_id uuid not null,
    operation_name varchar(30) not null,
    safe_to_repeat boolean not null,
    provider_name varchar(40) not null,
    caller varchar(100) not null,
    caller_reference varchar(100) not null,
    outcome varchar(20),
    provider_reference varchar(200),
    attempts integer not null default 0,
    duration_ms bigint,
    started_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_provider_operation primary key (operation_id),
    constraint ck_provider_operation_attempts check (attempts >= 0),
    constraint ck_provider_operation_outcome check (
        outcome in ('SUCCEEDED', 'DECLINED', 'INVALID_REQUEST', 'UNAVAILABLE', 'OUTCOME_UNKNOWN')
    )
);
-- One operation that cannot be repeated for each reference of a caller.
create unique index uk_provider_operation_once
on provider_operation (operation_name, caller, caller_reference)
where not safe_to_repeat;
create index ix_provider_operation_application on provider_operation (application_id);
create index ix_provider_operation_reference
on provider_operation (provider_name, provider_reference)
where provider_reference is not null;
create index ix_provider_operation_running on provider_operation (started_at)
where outcome is null;
comment on table provider_operation is
'[system-managed] One row for each operation at a provider, without the data of the operation.';
comment on column provider_operation.operation_id is 'Operation';
comment on column provider_operation.application_id is 'Application';
comment on column provider_operation.operation_name is 'Which operation of which adapter';
comment on column provider_operation.safe_to_repeat is 'Whether the request may be sent again';
comment on column provider_operation.provider_name is 'Provider that was called';
comment on column provider_operation.caller is 'Calling service';
comment on column provider_operation.caller_reference is 'Reference the caller gave';
comment on column provider_operation.outcome is 'Outcome; empty while the call runs';
comment on column provider_operation.provider_reference is 'Reference the provider gave';
comment on column provider_operation.attempts is 'Requests made';
comment on column provider_operation.duration_ms is 'How long the operation took';
comment on column provider_operation.started_at is 'When the operation started';
comment on column provider_operation.created_at is 'When the row was written';
comment on column provider_operation.updated_at is 'When the row last changed';

create table provider_callback (
    provider_name varchar(40) not null,
    callback_id varchar(100) not null,
    operation_id uuid not null,
    outcome varchar(20) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_provider_callback primary key (provider_name, callback_id),
    constraint fk_provider_callback_operation
    foreign key (operation_id) references provider_operation (operation_id),
    constraint ck_provider_callback_outcome check (outcome in ('SUCCEEDED', 'DECLINED'))
);
create index ix_provider_callback_operation on provider_callback (operation_id);
comment on table provider_callback is
'[system-managed] The provider callbacks accepted, so that a repeated one has no effect.';
comment on column provider_callback.provider_name is 'Provider that called';
comment on column provider_callback.callback_id is 'Identifier the provider gave the callback';
comment on column provider_callback.operation_id is 'Operation that ended';
comment on column provider_callback.outcome is 'Result of the signing';
comment on column provider_callback.created_at is 'When the callback was received';
comment on column provider_callback.updated_at is 'When the row last changed';

-- Numbers the result events; audit events have their own numbering without gaps.
create sequence result_event_sequence;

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

-- Removes the operations of an application whose period has ended and that is not held. Nothing
-- else may delete one.
create function erase_application(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
begin
    update retention_state set erased_at = now(), updated_at = now()
    where application_id = target and erased_at is null and not legal_hold
    and coalesce(closed_ends_at, status_ends_at) <= now();
    if not found then
        return false;
    end if;
    delete from provider_callback where operation_id in (
        select o.operation_id from provider_operation o where o.application_id = target
    );
    delete from provider_operation where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role records operations and callbacks; it cannot delete one.
grant usage on schema public to integration_app, integration_relay;
grant select, insert, update on provider_operation, retention_state to integration_app;
grant select, insert on provider_callback to integration_app;
grant select, insert, delete on inbox_event, outbox_event to integration_app;
grant select, update on audit_sequence to integration_app;
grant usage on sequence result_event_sequence to integration_app;
grant execute on function erase_application(uuid) to integration_app;
grant select on outbox_event to integration_relay;
create publication integration_outbox for table outbox_event with (publish = 'insert');
