-- Files of a recovery of credentials, and when the records of a recovery end (PRD-005 FR-010,
-- FR-029, SAD-005 Files of a recovery and Records).

alter table stored_file add column recovery_id uuid;
create index ix_stored_file_recovery on stored_file (recovery_id) where recovery_id is not null;
comment on column stored_file.recovery_id is
'The recovery that the file was captured for; none for a file of the application';

create table recovery_state (
    recovery_id uuid not null,
    application_id uuid not null,
    ends_at timestamptz,
    status_sequence bigint not null default 0,
    erased_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_recovery_state primary key (recovery_id)
);
create index ix_recovery_state_application on recovery_state (application_id);
create index ix_recovery_state_due on recovery_state (ends_at)
where erased_at is null and ends_at is not null;
comment on table recovery_state is
'[system-managed] When the records of each recovery end before those of its application (FR-029).';
comment on column recovery_state.recovery_id is 'The recovery';
comment on column recovery_state.application_id is 'Its application';
comment on column recovery_state.ends_at is
'30 days after an expiry or cancellation; none when the records end with the application';
comment on column recovery_state.status_sequence is 'Number of the last status applied';
comment on column recovery_state.erased_at is 'When the records were erased';
comment on column recovery_state.created_at is 'When the row was written';
comment on column recovery_state.updated_at is 'When the row last changed';

-- Removes the files of a recovery whose period has ended, unless a hold keeps the application. The
-- key of the application stays: its other files remain.
create function erase_recovery(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
declare
    owner_application uuid;
    held boolean;
begin
    select application_id into owner_application from recovery_state
    where recovery_id = target and erased_at is null and ends_at <= now()
    for update;
    if not found then
        return false;
    end if;
    select legal_hold into held from retention_state
    where application_id = owner_application for update;
    if coalesce(held, false) then
        return false;
    end if;
    insert into pending_deletion (object_key)
    select object_key from stored_file where recovery_id = target and object_key is not null;
    delete from read_grant
    where file_id in (select file_id from stored_file where recovery_id = target);
    delete from stored_file where recovery_id = target;
    update recovery_state set erased_at = now(), updated_at = now() where recovery_id = target;
    return true;
end $$;
revoke all on function erase_recovery(uuid) from public;

create or replace function erase_application(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
begin
    update retention_state set erased_at = now(), updated_at = now()
    where application_id = target and erased_at is null and not legal_hold
    and coalesce(closed_ends_at, status_ends_at) <= now();
    if not found then
        return false;
    end if;
    delete from application_key where application_id = target;
    insert into pending_deletion (object_key)
    select object_key from stored_file where application_id = target and object_key is not null;
    delete from read_grant where application_id = target;
    delete from signing where application_id = target;
    delete from stored_file where application_id = target;
    delete from recovery_state where application_id = target;
    return true;
end $$;

grant select, insert, update on recovery_state to document_app;
grant execute on function erase_recovery(uuid) to document_app;
