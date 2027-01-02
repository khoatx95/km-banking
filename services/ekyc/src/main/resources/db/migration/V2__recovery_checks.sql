-- Checks of the captures of a recovery of credentials, and when the records of a recovery end
-- (PRD-005 FR-011 to FR-014 and FR-029, SAD-005 Records).

alter table ekyc_check add column recovery_id uuid;
alter table ekyc_check add column onboarding_face_score double precision;
alter table ekyc_check add column onboarding_face_pass double precision;
alter table ekyc_check add column onboarding_face_review double precision;
create index ix_ekyc_check_recovery on ekyc_check (recovery_id) where recovery_id is not null;
comment on column ekyc_check.recovery_id is 'The recovery; none for a check of onboarding';
comment on column ekyc_check.onboarding_face_score is
'Likeness of the new selfie and the selfie of the onboarding';
comment on column ekyc_check.onboarding_face_pass is 'From this likeness those two matched';
comment on column ekyc_check.onboarding_face_review is 'Below this likeness they did not';

create table recovery_capture_attempt (
    recovery_id uuid not null,
    attempt_number integer not null,
    application_id uuid not null,
    check_id uuid not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'ekyc',
    updated_by varchar(100) not null default 'ekyc',
    constraint pk_recovery_capture_attempt primary key (recovery_id, attempt_number),
    constraint fk_recovery_capture_attempt_check foreign key (check_id)
    references ekyc_check (check_id)
);
create index ix_recovery_capture_attempt_check on recovery_capture_attempt (check_id);
create index ix_recovery_capture_attempt_application on recovery_capture_attempt (application_id);
comment on table recovery_capture_attempt is
'[pii] Each capture of a recovery that did not pass; three of them fail the check (FR-014).';
comment on column recovery_capture_attempt.recovery_id is 'The recovery';
comment on column recovery_capture_attempt.attempt_number is '1 for the first';
comment on column recovery_capture_attempt.application_id is 'Its application';
comment on column recovery_capture_attempt.check_id is 'The check of this capture';
comment on column recovery_capture_attempt.created_at is 'When the row was written';
comment on column recovery_capture_attempt.updated_at is 'When the row last changed';
comment on column recovery_capture_attempt.created_by is 'Who wrote the row';
comment on column recovery_capture_attempt.updated_by is 'Who last changed it';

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

-- Removes the checks of a recovery whose period has ended, unless a hold keeps the application.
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
    delete from recovery_capture_attempt where recovery_id = target;
    delete from ekyc_check where recovery_id = target;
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
    delete from capture_attempt where application_id = target;
    delete from recovery_capture_attempt where application_id = target;
    delete from ekyc_check where application_id = target;
    delete from recovery_state where application_id = target;
    return true;
end $$;

grant select, insert on recovery_capture_attempt to ekyc_app;
grant select, insert, update on recovery_state to ekyc_app;
grant execute on function erase_recovery(uuid) to ekyc_app;
