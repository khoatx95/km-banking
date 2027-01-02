-- When a number was confirmed, so that the confirmation counts only for a short time (DEC-043).
alter table phone_verification add column confirmed_at timestamptz;
update phone_verification set confirmed_at = updated_at
where subject_id is not null;
comment on column phone_verification.confirmed_at is 'When the code was confirmed';
