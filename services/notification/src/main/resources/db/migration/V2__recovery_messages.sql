-- Messages about suspensions and recoveries, and the push target that waits for a replacement
-- (PRD-005 FR-024 to FR-026, SAD-005 Messages).

alter table message add column recovery_id uuid;
alter table message add column all_at_once boolean not null default false;
create index ix_message_recovery on message (recovery_id) where recovery_id is not null;
comment on column message.recovery_id is 'The recovery that the message is about';
comment on column message.all_at_once is
'Whether every channel is used at once, without waiting for the app to confirm the push message';

create table recovery (
    recovery_id uuid not null,
    application_id uuid,
    status varchar(20),
    status_sequence bigint not null default 0,
    push_token varchar(300),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'notification',
    updated_by varchar(100) not null default 'notification',
    constraint pk_recovery primary key (recovery_id)
);
create index ix_recovery_application on recovery (application_id);
create index ix_recovery_waiting on recovery (recovery_id) where status = 'WAITING';
comment on table recovery is
'[pii] The newest status of each recovery and where its new device takes push messages.';
comment on column recovery.recovery_id is 'The recovery';
comment on column recovery.application_id is 'The application, once identity has told it';
comment on column recovery.status is 'Status in identity';
comment on column recovery.status_sequence is 'Number of the last status applied';
comment on column recovery.push_token is '[pii] Token of the new device, used after the replacement';
comment on column recovery.created_at is 'When the row was written';
comment on column recovery.updated_at is 'When the row last changed';
comment on column recovery.created_by is 'Who wrote the row';
comment on column recovery.updated_by is 'Who last changed it';

create or replace function erase_application(target uuid) returns boolean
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
    delete from recovery where application_id = target;
    return true;
end $$;

grant select, insert, update, delete on recovery to notification_app;
grant delete on push_target to notification_app;
