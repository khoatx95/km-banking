-- Messages of notification (SAD-001 Data), with the platform tables of SAD-003.

create table application_status (
    application_id uuid not null,
    status varchar(40) not null,
    status_sequence bigint not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'notification',
    updated_by varchar(100) not null default 'notification',
    constraint pk_application_status primary key (application_id)
);
comment on table application_status is
'[pii] The newest status of each application, to tell which change needs a message (FR-038).';
comment on column application_status.application_id is 'The application';
comment on column application_status.status is 'Status in onboarding';
comment on column application_status.status_sequence is 'Number of the last status applied';
comment on column application_status.created_at is 'When the row was written';
comment on column application_status.updated_at is 'When the row last changed';
comment on column application_status.created_by is 'Who wrote the row';
comment on column application_status.updated_by is 'Who last changed it';

create table message (
    id uuid not null,
    application_id uuid not null,
    kind varchar(30) not null,
    receipt_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'notification',
    updated_by varchar(100) not null default 'notification',
    constraint pk_message primary key (id)
);
create index ix_message_application on message (application_id);
comment on table message is
'[pii] One message about one change of an application; the text follows from the kind (FR-039).';
comment on column message.id is 'Reference of the message at every provider';
comment on column message.application_id is 'The application';
comment on column message.kind is 'Why it is sent';
comment on column message.receipt_at is 'When the app confirmed the push message';
comment on column message.created_at is 'When the change happened here';
comment on column message.updated_at is 'When the row last changed';
comment on column message.created_by is 'Who wrote the row';
comment on column message.updated_by is 'Who last changed it';

create table delivery_attempt (
    message_id uuid not null,
    channel varchar(5) not null,
    attempt_number integer not null,
    state varchar(20) not null,
    due_at timestamptz not null,
    finished_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'notification',
    updated_by varchar(100) not null default 'notification',
    constraint pk_delivery_attempt primary key (message_id, channel, attempt_number),
    constraint fk_delivery_attempt_message foreign key (message_id) references message (id),
    constraint ck_delivery_attempt_channel check (channel in ('PUSH', 'SMS', 'EMAIL'))
);
create index ix_delivery_attempt_due on delivery_attempt (due_at) where state = 'DUE';
comment on table delivery_attempt is
'[pii] Each try to send a message on a channel, and how it ended (FR-038).';
comment on column delivery_attempt.message_id is 'The message';
comment on column delivery_attempt.channel is 'PUSH, SMS or EMAIL';
comment on column delivery_attempt.attempt_number is 'Number of the try on the channel';
comment on column delivery_attempt.state is 'DUE, or how the try ended, in a code';
comment on column delivery_attempt.due_at is 'When it is due; while it runs, until when it is held';
comment on column delivery_attempt.finished_at is 'When it ended';
comment on column delivery_attempt.created_at is 'When the row was written';
comment on column delivery_attempt.updated_at is 'When the row last changed';
comment on column delivery_attempt.created_by is 'Who wrote the row';
comment on column delivery_attempt.updated_by is 'Who last changed it';

create table push_target (
    application_id uuid not null,
    device_token varchar(300) not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'notification',
    updated_by varchar(100) not null default 'notification',
    constraint pk_push_target primary key (application_id)
);
comment on table push_target is
'[pii] Where push messages of each application go, as the app told (FR-038).';
comment on column push_target.application_id is 'The application';
comment on column push_target.device_token is '[pii] Token of the device at the push provider';
comment on column push_target.created_at is 'When the row was written';
comment on column push_target.updated_at is 'When the row last changed';
comment on column push_target.created_by is 'Who wrote the row';
comment on column push_target.updated_by is 'Who last changed it';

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
    delete from delivery_attempt
    where message_id in (select id from message where application_id = target);
    delete from message where application_id = target;
    delete from push_target where application_id = target;
    delete from application_status where application_id = target;
    return true;
end $$;
revoke all on function erase_application(uuid) from public;

-- The runtime role changes only what the service changes.
grant usage on schema public to notification_app, notification_relay;
grant select, insert, update on application_status, message, delivery_attempt, push_target
to notification_app;
grant select, insert, update on retention_state to notification_app;
grant select, insert, delete on inbox_event, outbox_event to notification_app;
grant select, update on audit_sequence to notification_app;
grant execute on function erase_application(uuid) to notification_app;
grant select on outbox_event to notification_relay;
create publication notification_outbox for table outbox_event with (publish = 'insert');
