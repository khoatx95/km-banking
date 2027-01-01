-- The audit log and its bookkeeping (PRD-003 FR-015 to FR-026, SAD-003).

create table audit_entry (
    entry_position bigint not null,
    event_id uuid not null,
    source_service varchar(40) not null,
    source_sequence bigint not null,
    occurred_at timestamptz not null,
    application_id uuid,
    actor varchar(100) not null,
    action_code varchar(60) not null,
    outcome varchar(40) not null,
    reason_codes varchar(1000) not null,
    rule_version varchar(60),
    reference varchar(100),
    trace_id varchar(64),
    previous_hash char(64) not null,
    entry_hash char(64) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    constraint pk_audit_entry primary key (entry_position, created_at)
) partition by range (created_at);
comment on table audit_entry is
'[system-managed] The audit log: one row per entry, only ever added (PRD-003 FR-017).';
comment on column audit_entry.entry_position is 'Place in the chain, from 1 without gaps';
comment on column audit_entry.event_id is 'Identifier of the audit event';
comment on column audit_entry.source_service is 'Service that wrote the event';
comment on column audit_entry.source_sequence is 'Number of the event in the audit sequence of the source';
comment on column audit_entry.occurred_at is 'When the recorded thing happened';
comment on column audit_entry.application_id is 'Application the entry concerns, when it concerns one';
comment on column audit_entry.actor is 'Staff token subject or service name, never the name of a person';
comment on column audit_entry.action_code is 'What was done, as a code';
comment on column audit_entry.outcome is 'How it ended, as a code';
comment on column audit_entry.reason_codes is 'Reason codes, separated by commas';
comment on column audit_entry.rule_version is 'Version of the rule or model that decided';
comment on column audit_entry.reference is 'Reference to a record elsewhere, never a personal value';
comment on column audit_entry.trace_id is 'Trace of the request that caused the entry';
comment on column audit_entry.previous_hash is 'Hash of the entry before this one';
comment on column audit_entry.entry_hash is 'SHA-256 of the previous hash and the canonical form of this entry';
comment on column audit_entry.created_at is 'When the entry was recorded; the month partitions use it';
comment on column audit_entry.updated_at is 'Equal to created_at: an entry never changes';

create index ix_audit_entry_application on audit_entry (application_id, entry_position desc);
create index ix_audit_entry_actor on audit_entry (actor, entry_position desc);
create index ix_audit_entry_action on audit_entry (action_code, entry_position desc);
create index ix_audit_entry_position on audit_entry (entry_position desc);

-- One partition a month, so that expired months can be removed whole.
do $$
declare
    month_start date := date '2026-12-01';
begin
    while month_start < date '2038-01-01' loop
        execute format(
            'create table %I partition of audit_entry for values from (%L) to (%L)',
            'audit_entry_' || to_char(month_start, 'YYYY_MM'),
            month_start, month_start + interval '1 month'
        );
        month_start := month_start + interval '1 month';
    end loop;
end $$;
create table audit_entry_default partition of audit_entry default;

create table chain_head (
    chain_id smallint not null,
    last_position bigint not null,
    entry_hash char(64) not null,
    recorded_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_chain_head primary key (chain_id),
    constraint ck_chain_head_single check (chain_id = 1)
);
comment on table chain_head is
'[system-managed] The last position of the chain; its row is locked while entries are added.';
comment on column chain_head.chain_id is 'Always 1: there is one chain';
comment on column chain_head.last_position is 'Position of the last entry';
comment on column chain_head.entry_hash is 'Hash of the last entry';
comment on column chain_head.recorded_at is 'When the last entry was recorded';
comment on column chain_head.created_at is 'When the row was written';
comment on column chain_head.updated_at is 'When the row last changed';

create table audit_sequence (
    sequence_id smallint not null,
    last_sequence bigint not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_audit_sequence primary key (sequence_id)
);
comment on table audit_sequence is '[system-managed] The audit sequence of the audit service itself.';
comment on column audit_sequence.sequence_id is 'Always 1: one counter';
comment on column audit_sequence.last_sequence is 'Last number given';
comment on column audit_sequence.created_at is 'When the row was written';
comment on column audit_sequence.updated_at is 'When the row last changed';

create table inbox_event (
    event_id uuid not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_inbox_event primary key (event_id)
);
comment on table inbox_event is
'[system-managed] IDs of the events already recorded, kept 14 days (PRD-003 FR-003).';
comment on column inbox_event.event_id is 'Identifier of the processed event';
comment on column inbox_event.created_at is 'When the event was processed';
comment on column inbox_event.updated_at is 'When the row last changed';

create table source_state (
    source_service varchar(40) not null,
    complete_sequence bigint not null default 0,
    highest_sequence bigint not null default 0,
    reported_at timestamptz,
    missing_since timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_source_state primary key (source_service)
);
comment on table source_state is
'[system-managed] How far the audit sequence of each service has arrived (PRD-003 FR-020).';
comment on column source_state.source_service is 'Service';
comment on column source_state.complete_sequence is 'Highest number up to which nothing is missing';
comment on column source_state.highest_sequence is 'Highest number heard of';
comment on column source_state.reported_at is 'When the last checkpoint arrived';
comment on column source_state.missing_since is 'When the current gap was first seen';
comment on column source_state.created_at is 'When the row was written';
comment on column source_state.updated_at is 'When the row last changed';

create table pending_sequence (
    source_service varchar(40) not null,
    source_sequence bigint not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_pending_sequence primary key (source_service, source_sequence)
);
comment on table pending_sequence is '[system-managed] Numbers that arrived above a gap.';
comment on column pending_sequence.source_service is 'Service';
comment on column pending_sequence.source_sequence is 'Number that arrived';
comment on column pending_sequence.created_at is 'When the row was written';
comment on column pending_sequence.updated_at is 'When the row last changed';

create table legal_hold_request (
    request_id uuid not null,
    application_id uuid not null,
    hold_change varchar(10) not null,
    reason_code varchar(40) not null,
    case_reference varchar(60) not null,
    requested_by varchar(100) not null,
    requested_at timestamptz not null,
    confirmed_by varchar(100),
    confirmed_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    created_by varchar(100) not null,
    updated_by varchar(100) not null,
    constraint pk_legal_hold_request primary key (request_id),
    constraint ck_legal_hold_request_change check (hold_change in ('PLACE', 'LIFT')),
    constraint ck_legal_hold_request_two_people check (confirmed_by is null or confirmed_by <> requested_by)
);
create unique index uk_legal_hold_request_waiting on legal_hold_request (application_id, hold_change)
where confirmed_at is null;
comment on table legal_hold_request is 'Requests to place or lift a legal hold, by two people (PRD-003 FR-026).';
comment on column legal_hold_request.request_id is 'Identifier of the request';
comment on column legal_hold_request.application_id is 'Application the hold concerns';
comment on column legal_hold_request.hold_change is 'PLACE or LIFT';
comment on column legal_hold_request.reason_code is 'Why, as a code';
comment on column legal_hold_request.case_reference is 'Number of the case outside this system';
comment on column legal_hold_request.requested_by is 'Token subject of the person who asked';
comment on column legal_hold_request.requested_at is 'When it was asked';
comment on column legal_hold_request.confirmed_by is 'Token subject of the second person';
comment on column legal_hold_request.confirmed_at is 'When it was confirmed';
comment on column legal_hold_request.created_at is 'When the row was written';
comment on column legal_hold_request.updated_at is 'When the row last changed';
comment on column legal_hold_request.created_by is 'Who wrote the row';
comment on column legal_hold_request.updated_by is 'Who last changed the row';

create table legal_hold_service (
    request_id uuid not null,
    service varchar(40) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_legal_hold_service primary key (request_id, service),
    constraint fk_legal_hold_service_request foreign key (request_id) references legal_hold_request (request_id)
);
comment on table legal_hold_service is '[system-managed] Services that have applied a confirmed change.';
comment on column legal_hold_service.request_id is 'Request';
comment on column legal_hold_service.service is 'Service that applied it';
comment on column legal_hold_service.created_at is 'When the row was written';
comment on column legal_hold_service.updated_at is 'When the row last changed';

create table retention_state (
    application_id uuid not null,
    ends_at timestamptz,
    legal_hold boolean not null default false,
    erasure_completed_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_retention_state primary key (application_id)
);
comment on table retention_state is
'[system-managed] When the records of each application end, and its hold (PRD-003 FR-022).';
comment on column retention_state.application_id is 'Application';
comment on column retention_state.ends_at is 'End of the record period; empty while the account is open';
comment on column retention_state.legal_hold is 'Whether a confirmed hold keeps the records';
comment on column retention_state.erasure_completed_at is 'When every service had confirmed the erasure';
comment on column retention_state.created_at is 'When the row was written';
comment on column retention_state.updated_at is 'When the row last changed';

create table erasure_confirmation (
    application_id uuid not null,
    service varchar(40) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_erasure_confirmation primary key (application_id, service)
);
comment on table erasure_confirmation is '[system-managed] Services that erased an application.';
comment on column erasure_confirmation.application_id is 'Application';
comment on column erasure_confirmation.service is 'Service that erased it';
comment on column erasure_confirmation.created_at is 'When the row was written';
comment on column erasure_confirmation.updated_at is 'When the row last changed';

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
comment on column outbox_event.sequence_number is 'Number per topic and application';
comment on column outbox_event.created_at is 'When the event was written';
comment on column outbox_event.updated_at is 'When the row last changed';

create table event_sequence (
    topic varchar(120) not null,
    message_key varchar(64) not null,
    last_sequence bigint not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_event_sequence primary key (topic, message_key)
);
comment on table event_sequence is '[system-managed] Last number of each topic and application.';
comment on column event_sequence.topic is 'Topic';
comment on column event_sequence.message_key is 'Application ID';
comment on column event_sequence.last_sequence is 'Last number given';
comment on column event_sequence.created_at is 'When the row was written';
comment on column event_sequence.updated_at is 'When the row last changed';

create table removed_period (
    period date not null,
    first_position bigint not null,
    last_position bigint not null,
    last_hash char(64) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_removed_period primary key (period)
);
comment on table removed_period is
'[system-managed] Months removed from the log, with the hash the chain continues from (FR-024).';
comment on column removed_period.period is 'First day of the removed month';
comment on column removed_period.first_position is 'First position removed';
comment on column removed_period.last_position is 'Last position removed';
comment on column removed_period.last_hash is 'Hash of the last removed entry';
comment on column removed_period.created_at is 'When the month was removed';
comment on column removed_period.updated_at is 'When the row last changed';

insert into chain_head (chain_id, last_position, entry_hash, recorded_at)
values (1, 0, repeat('0', 64), timestamptz '1970-01-01 00:00:00+00');
insert into audit_sequence (sequence_id, last_sequence) values (1, 0);

-- Removes, oldest first, the whole months older than the record period in which every application has
-- ended without a hold. The caller cannot choose a later limit, and nothing else may delete entries.
create function remove_ended_periods(requested_before timestamptz) returns setof date
language plpgsql security definer set search_path = public as $$
declare
    cutoff timestamptz := least(requested_before, now() - interval '1827 days');
    month_table record;
    month_start date;
    needed boolean;
    first_removed bigint;
    last_removed bigint;
    hash_removed char(64);
begin
    for month_table in
        select child.relname as name
        from pg_inherits
        inner join pg_class as child on pg_inherits.inhrelid = child.oid
        where pg_inherits.inhparent = 'audit_entry'::regclass and child.relname ~ '^audit_entry_[0-9]{4}_[0-9]{2}$'
        order by child.relname
    loop
        month_start := to_date(right(month_table.name, 7), 'YYYY_MM');
        exit when month_start + interval '1 month' > cutoff;
        execute format(
            'select exists (select 1 from %I e where e.application_id is not null and not exists ('
            'select 1 from retention_state r where r.application_id = e.application_id '
            'and r.ends_at <= now() and not r.legal_hold))', month_table.name
        ) into needed;
        exit when needed;
        execute format('select min(entry_position), max(entry_position) from %I', month_table.name)
        into first_removed, last_removed;
        if last_removed is not null then
            execute format('select entry_hash from %I where entry_position = %s', month_table.name, last_removed)
            into hash_removed;
            insert into removed_period (period, first_position, last_position, last_hash)
            values (month_start, first_removed, last_removed, hash_removed);
            return next month_start;
        end if;
        execute format('drop table %I', month_table.name);
    end loop;
end $$;
revoke all on function remove_ended_periods(timestamptz) from public;

-- The runtime role adds entries and reads them; it can neither change nor delete one.
grant usage on schema public to audit_app, audit_retention, audit_relay;
grant select, insert on audit_entry to audit_app;
grant select, update on chain_head, audit_sequence to audit_app;
grant select, insert, delete on inbox_event, pending_sequence, outbox_event to audit_app;
grant select, insert, update on source_state, legal_hold_request, retention_state, event_sequence to audit_app;
grant select, insert on legal_hold_service, erasure_confirmation to audit_app;
grant select on removed_period to audit_app;
grant execute on function remove_ended_periods(timestamptz) to audit_retention;
grant select on outbox_event to audit_relay;
create publication audit_outbox for table outbox_event with (publish = 'insert');
