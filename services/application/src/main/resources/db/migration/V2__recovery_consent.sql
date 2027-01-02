-- The consent to the identity check of a recovery, bound to one recovery (PRD-005 FR-010,
-- SAD-005 Contracts).

alter table consent add column recovery_id uuid;
comment on column consent.recovery_id is 'The recovery that the consent is for, and no other one';

alter table consent drop constraint ck_consent_purpose;
alter table consent add constraint ck_consent_purpose check (
    purpose in ('DATA_PROCESSING', 'IDENTITY_DOCUMENT', 'BIOMETRIC', 'NATIONAL_ID_DATA', 'RECOVERY')
);
alter table consent add constraint ck_consent_recovery check (
    (purpose = 'RECOVERY') = (recovery_id is not null)
);

-- Once for each purpose and text version, and for a recovery once for each recovery as well.
alter table consent drop constraint uk_consent_purpose;
alter table consent add constraint uk_consent_purpose
unique nulls not distinct (application_id, purpose, text_version, recovery_id);
