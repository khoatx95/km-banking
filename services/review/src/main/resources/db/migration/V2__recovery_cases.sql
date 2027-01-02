-- Cases about a recovery of credentials (PRD-005 FR-018, SAD-005), and when their records end.

alter table review_case add column recovery_id uuid;
alter table review_case add column check_id uuid;
alter table review_case add column objection_source varchar(8);
alter table review_case add column objection_at timestamptz;
alter table review_case add column objection_during_wait boolean;
alter table review_case add column objection_staff varchar(100);
alter table review_case add constraint ck_review_case_recovery
check ((recovery_id is null) = (check_id is null));
alter table review_case add constraint ck_review_case_objection
check (
    objection_source is null
    or (
        objection_source in ('CUSTOMER', 'SUPPORT')
        and objection_at is not null and objection_during_wait is not null
    )
);
create index ix_review_case_recovery on review_case (recovery_id) where recovery_id is not null;
comment on column review_case.command_id is 'The command of onboarding or identity it answers';
comment on column review_case.risk_reasons is 'Why the rules sent it, in codes';
comment on column review_case.recovery_id is 'The recovery; none for a case about an application';
comment on column review_case.check_id is 'The eKYC check of the recovery';
comment on column review_case.objection_source is 'CUSTOMER or SUPPORT; none without an objection';
comment on column review_case.objection_at is 'When the objection was made';
comment on column review_case.objection_during_wait is 'Whether the wait had started';
comment on column review_case.objection_staff is 'Who at support recorded it';

create table recovery_state (
    recovery_id uuid not null,
    application_id uuid not null,
    ended boolean not null default false,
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
'[system-managed] The last status of each recovery, and when its records end (FR-029).';
comment on column recovery_state.recovery_id is 'The recovery';
comment on column recovery_state.application_id is 'Its application';
comment on column recovery_state.ended is 'Whether the recovery takes no decision any more';
comment on column recovery_state.ends_at is
'30 days after an expiry or cancellation; none when the records end with the application';
comment on column recovery_state.status_sequence is 'Number of the last status applied';
comment on column recovery_state.erased_at is 'When the records were erased';
comment on column recovery_state.created_at is 'When the row was written';
comment on column recovery_state.updated_at is 'When the row last changed';

-- Removes the cases of a recovery whose period has ended, unless a hold keeps the application.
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
    delete from case_proposal where case_id in
    (select case_id from review_case where recovery_id = target);
    delete from case_assignment where case_id in
    (select case_id from review_case where recovery_id = target);
    delete from review_case where recovery_id = target;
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
    delete from case_proposal where case_id in
    (select case_id from review_case where application_id = target);
    delete from case_assignment where case_id in
    (select case_id from review_case where application_id = target);
    delete from review_case where application_id = target;
    delete from recovery_state where application_id = target;
    return true;
end $$;

grant select, insert, update on recovery_state to review_app;
grant execute on function erase_recovery(uuid) to review_app;
