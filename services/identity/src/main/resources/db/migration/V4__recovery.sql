-- The recovery of credentials (PRD-005, SAD-005 Data): the state machine, its commands and timers, the
-- new credential apart from the one in force, and the credentials that were replaced.

create table recovery (
    recovery_id uuid not null,
    subject_id uuid not null,
    application_id uuid not null,
    verification_id uuid not null,
    status varchar(10) not null,
    status_version bigint not null,
    status_since timestamptz not null,
    sign_other_device boolean not null default false,
    sign_repeated boolean not null default false,
    sign_every_case boolean not null default false,
    confirmed_at timestamptz,
    objection_source varchar(8),
    objection_at timestamptz,
    objection_during_wait boolean,
    objection_staff varchar(100),
    consent_id uuid,
    review_outcome varchar(16),
    ended_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_recovery primary key (recovery_id),
    constraint uk_recovery_verification unique (verification_id),
    constraint ck_recovery_status check (
        status in (
            'STARTED', 'CHECKING', 'IN_REVIEW', 'WAITING',
            'COMPLETED', 'REJECTED', 'EXPIRED', 'CANCELLED'
        )
    ),
    constraint ck_recovery_objection check (
        objection_source is null or objection_source in ('CUSTOMER', 'SUPPORT')
    ),
    constraint ck_recovery_review check (
        review_outcome is null or review_outcome in ('APPROVE', 'REJECT', 'MORE_INFORMATION')
    ),
    constraint fk_recovery_subject foreign key (subject_id) references subject (subject_id),
    constraint fk_recovery_binding foreign key (application_id)
    references device_binding (application_id)
);
comment on table recovery is
'[pii] One recovery of the credentials of an application (PRD-005 FR-005).';
comment on column recovery.recovery_id is 'The recovery';
comment on column recovery.subject_id is 'The customer';
comment on column recovery.application_id is 'The application whose credentials are replaced';
comment on column recovery.verification_id is 'The phone verification that started it';
comment on column recovery.status is 'Status of the state machine';
comment on column recovery.status_version is 'Number of the last transition';
comment on column recovery.status_since is 'When the status was reached';
comment on column recovery.sign_other_device is 'Another device had an open recovery';
comment on column recovery.sign_repeated is 'Three recoveries ended without completion';
comment on column recovery.sign_every_case is 'Every recovery went to review then';
comment on column recovery.confirmed_at is 'When an earlier credential confirmed it';
comment on column recovery.objection_source is 'CUSTOMER or SUPPORT';
comment on column recovery.objection_at is 'When it was objected to';
comment on column recovery.objection_during_wait is 'Whether the wait had started';
comment on column recovery.objection_staff is 'Who at support recorded the objection';
comment on column recovery.consent_id is 'Consent recorded by application';
comment on column recovery.review_outcome is 'Decision of the review that is not applied yet';
comment on column recovery.ended_at is 'When it reached a final status';
comment on column recovery.created_at is 'When the row was written';
comment on column recovery.updated_at is 'When the row last changed';
comment on column recovery.created_by is 'The service that wrote the row';
comment on column recovery.updated_by is 'The service that last changed it';

-- At most one open recovery for each customer (PRD-005 FR-008).
create unique index uk_recovery_open on recovery (subject_id)
where status in ('STARTED', 'CHECKING', 'IN_REVIEW', 'WAITING');
create index ix_recovery_application on recovery (application_id, created_at);
create index ix_recovery_subject_ended on recovery (subject_id, ended_at);
create index ix_recovery_unfinished on recovery (ended_at)
where status in ('EXPIRED', 'CANCELLED');

create table recovery_credential (
    recovery_id uuid not null,
    device_key varchar(1024) not null,
    credential_id varchar(1400),
    public_key text,
    sign_count bigint,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_recovery_credential primary key (recovery_id),
    constraint fk_recovery_credential foreign key (recovery_id) references recovery (recovery_id)
);
comment on table recovery_credential is
'[pii] The new device key and passkey, apart from those in force (PRD-005 FR-009).';
comment on column recovery_credential.recovery_id is 'The recovery';
comment on column recovery_credential.device_key is 'Public key of the new device';
comment on column recovery_credential.credential_id is 'Identifier of the new passkey';
comment on column recovery_credential.public_key is 'Attested credential data';
comment on column recovery_credential.sign_count is 'Signature counter';
comment on column recovery_credential.created_at is 'When the row was written';
comment on column recovery_credential.updated_at is 'When the row last changed';
comment on column recovery_credential.created_by is 'Who wrote the row';
comment on column recovery_credential.updated_by is 'Who changed the row';

create table recovery_transition (
    transition_id uuid not null,
    recovery_id uuid not null,
    status_version bigint not null,
    from_status varchar(10) not null,
    event_name varchar(45) not null,
    to_status varchar(10),
    occurred_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_recovery_transition primary key (transition_id),
    constraint fk_recovery_transition foreign key (recovery_id) references recovery (recovery_id)
);
comment on table recovery_transition is
'[system-managed] The history of each recovery, with results that changed nothing.';
comment on column recovery_transition.transition_id is 'The entry';
comment on column recovery_transition.recovery_id is 'The recovery';
comment on column recovery_transition.status_version is 'Version of the recovery after the event';
comment on column recovery_transition.from_status is 'Status before';
comment on column recovery_transition.event_name is 'What happened';
comment on column recovery_transition.to_status is 'Status after; empty when the event had no effect';
comment on column recovery_transition.occurred_at is 'When';
comment on column recovery_transition.created_at is 'When the row was written';
comment on column recovery_transition.updated_at is 'When the row last changed';

create index ix_recovery_transition on recovery_transition (recovery_id, status_version);

create table recovery_command (
    command_id uuid not null,
    recovery_id uuid not null,
    step varchar(12) not null,
    sent_count integer not null,
    opened_at timestamptz not null,
    next_send_at timestamptz,
    closed_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_recovery_command primary key (command_id),
    constraint ck_recovery_command_step check (step in ('OWNER_CHECK', 'EKYC_CHECK', 'REVIEW')),
    constraint fk_recovery_command foreign key (recovery_id) references recovery (recovery_id)
);
comment on table recovery_command is
'[system-managed] Commands of a recovery and whether they were answered.';
comment on column recovery_command.command_id is 'Command, the same in every send';
comment on column recovery_command.recovery_id is 'The recovery';
comment on column recovery_command.step is 'Which step';
comment on column recovery_command.sent_count is 'How often it was sent';
comment on column recovery_command.opened_at is 'When it was first sent';
comment on column recovery_command.next_send_at is 'When it is sent again';
comment on column recovery_command.closed_at is 'When it was answered or given up';
comment on column recovery_command.created_at is 'When the row was written';
comment on column recovery_command.updated_at is 'When the row last changed';

-- One open command for each step.
create unique index uk_recovery_command_open on recovery_command (recovery_id, step)
where closed_at is null;
create index ix_recovery_command_due on recovery_command (next_send_at)
where closed_at is null;

create table recovery_timer (
    recovery_id uuid not null,
    kind varchar(13) not null,
    due_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_recovery_timer primary key (recovery_id, kind),
    constraint ck_recovery_timer_kind check (kind in ('START_EXPIRY', 'CHECK_LIMIT', 'REPLACEMENT')),
    constraint fk_recovery_timer foreign key (recovery_id) references recovery (recovery_id)
);
comment on table recovery_timer is
'[system-managed] Durable timers of the recoveries (PRD-005 FR-027).';
comment on column recovery_timer.recovery_id is 'The recovery';
comment on column recovery_timer.kind is 'START_EXPIRY, CHECK_LIMIT or REPLACEMENT';
comment on column recovery_timer.due_at is 'When it fires';
comment on column recovery_timer.created_at is 'When the row was written';
comment on column recovery_timer.updated_at is 'When the row last changed';

create index ix_recovery_timer_due on recovery_timer (due_at);

create table recovery_check (
    recovery_id uuid not null,
    submission bigint not null,
    owner_outcome varchar(12),
    ekyc_outcome varchar(12),
    ekyc_check_id uuid,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_recovery_check primary key (recovery_id, submission),
    constraint fk_recovery_check foreign key (recovery_id) references recovery (recovery_id)
);
comment on table recovery_check is
'[pii] Results of the checks, one row for each submission (SAD-005 Data).';
comment on column recovery_check.recovery_id is 'The recovery';
comment on column recovery_check.submission is 'Version of the recovery at the submission';
comment on column recovery_check.owner_outcome is 'MATCH, MISMATCH or UNAVAILABLE';
comment on column recovery_check.ekyc_outcome is 'PASSED, INCONCLUSIVE, RECAPTURE or FAILED';
comment on column recovery_check.ekyc_check_id is 'The check in ekyc';
comment on column recovery_check.created_at is 'When the row was written';
comment on column recovery_check.updated_at is 'When the row last changed';
comment on column recovery_check.created_by is 'The service that wrote the row';
comment on column recovery_check.updated_by is 'The service that last changed it';

create table recovery_challenge (
    challenge_id uuid not null,
    recovery_id uuid not null,
    purpose varchar(8) not null,
    challenge_value varchar(64) not null,
    expires_at timestamptz not null,
    used_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint pk_recovery_challenge primary key (challenge_id),
    constraint ck_recovery_challenge_purpose check (purpose in ('TOKEN', 'PASSKEY', 'CONFIRM', 'OBJECT')),
    constraint fk_recovery_challenge foreign key (recovery_id) references recovery (recovery_id)
);
comment on table recovery_challenge is
'[system-managed] Single-use values that a key signs for a recovery (PRD-005 FR-007).';
comment on column recovery_challenge.challenge_id is 'The challenge';
comment on column recovery_challenge.recovery_id is 'The recovery';
comment on column recovery_challenge.purpose is 'What it may be used for';
comment on column recovery_challenge.challenge_value is 'The random value';
comment on column recovery_challenge.expires_at is 'Until when it can be used';
comment on column recovery_challenge.used_at is 'When it was used';
comment on column recovery_challenge.created_at is 'When the row was written';
comment on column recovery_challenge.updated_at is 'When the row last changed';

create index ix_recovery_challenge on recovery_challenge (recovery_id, purpose, created_at);

create table revoked_credential (
    value_hash varchar(64) not null,
    application_id uuid not null,
    recovery_id uuid not null,
    revoked_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'identity',
    updated_by varchar(100) not null default 'identity',
    constraint pk_revoked_credential primary key (value_hash)
);
comment on table revoked_credential is
'[pii] Device keys and passkeys that were replaced and never work again (PRD-005 FR-020).';
comment on column revoked_credential.value_hash is 'Keyed hash of the device key or passkey';
comment on column revoked_credential.application_id is 'The application';
comment on column revoked_credential.recovery_id is 'The recovery that replaced it';
comment on column revoked_credential.revoked_at is 'When';
comment on column revoked_credential.created_at is 'When the row was written';
comment on column revoked_credential.updated_at is 'When the row last changed';
comment on column revoked_credential.created_by is 'Who wrote the row';
comment on column revoked_credential.updated_by is 'Who changed the row';

create index ix_revoked_credential_application on revoked_credential (application_id);

-- A new device key or passkey is compared with those in force.
create index ix_device_binding_key on device_binding (device_key);
create index ix_credential_identifier on credential (credential_id);

-- Removes an expired or cancelled recovery 30 days after its end, unless a hold keeps the application
-- (PRD-005 FR-029).
create function erase_recovery(target uuid) returns boolean
language plpgsql security definer set search_path = public as $$
begin
    perform 1 from recovery r
    where r.recovery_id = target and r.status in ('EXPIRED', 'CANCELLED')
    and r.ended_at <= now() - interval '30 days'
    and not exists (
        select 1 from retention_state as h
        where h.application_id = r.application_id and h.legal_hold
    )
    for update;
    if not found then
        return false;
    end if;
    delete from recovery_credential where recovery_id = target;
    delete from recovery_transition where recovery_id = target;
    delete from recovery_command where recovery_id = target;
    delete from recovery_timer where recovery_id = target;
    delete from recovery_check where recovery_id = target;
    delete from recovery_challenge where recovery_id = target;
    delete from recovery where recovery_id = target;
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
    delete from recovery_credential where recovery_id in (select recovery_id from recovery where application_id = target);
    delete from recovery_transition where recovery_id in (select recovery_id from recovery where application_id = target);
    delete from recovery_command where recovery_id in (select recovery_id from recovery where application_id = target);
    delete from recovery_timer where recovery_id in (select recovery_id from recovery where application_id = target);
    delete from recovery_check where recovery_id in (select recovery_id from recovery where application_id = target);
    delete from recovery_challenge where recovery_id in (select recovery_id from recovery where application_id = target);
    delete from recovery where application_id = target;
    delete from revoked_credential where application_id = target;
    delete from challenge where application_id = target;
    delete from credential where application_id = target;
    delete from phone_owner_check where application_id = target;
    delete from credential_suspension where application_id = target;
    with gone as (
        delete from device_binding where application_id = target returning subject_id
    )
    delete from subject
    where subject_id in (select gone.subject_id from gone)
    and not exists (
        select 1 from device_binding as other
        where other.subject_id = subject.subject_id and other.application_id <> target
    );
    return true;
end $$;

grant select, insert, update on recovery, recovery_check, recovery_challenge to identity_app;
grant select, insert, update on recovery_command to identity_app;
grant select, insert, update, delete on recovery_credential, recovery_timer to identity_app;
grant select, insert on recovery_transition, revoked_credential to identity_app;
grant execute on function erase_recovery(uuid) to identity_app;
-- The replacement, and only it, ends a suspension; the end of a recovery ends its own.
grant update (ended_at, updated_at, updated_by) on credential_suspension to identity_app;
