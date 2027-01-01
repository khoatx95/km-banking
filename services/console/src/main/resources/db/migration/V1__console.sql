-- Sessions of staff and sign-ins under way (PRD-004 FR-013, SAD-004). No data of a customer.

create table staff_session (
    id_hash bytea not null,
    subject varchar(64) not null,
    display_name varchar(200) not null,
    role_names varchar(100) not null,
    form_token varchar(64) not null,
    access_token bytea not null,
    refresh_token bytea not null,
    access_expires_at timestamptz not null,
    authenticated_at timestamptz not null,
    last_seen_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'console',
    updated_by varchar(100) not null default 'console',
    constraint pk_staff_session primary key (id_hash)
);
comment on table staff_session is
'[pii] One session of a member of staff, until sign-out or expiry.';
comment on column staff_session.id_hash is 'SHA-256 of the value of the session cookie';
comment on column staff_session.subject is 'The person in Keycloak';
comment on column staff_session.display_name is 'The name shown on the pages';
comment on column staff_session.role_names is 'The roles of the console, comma separated';
comment on column staff_session.form_token is 'What every form of the session carries';
comment on column staff_session.access_token is 'The access token, encrypted with AES-256-GCM';
comment on column staff_session.refresh_token is 'The refresh token, encrypted with AES-256-GCM';
comment on column staff_session.access_expires_at is 'Until when the access token holds';
comment on column staff_session.authenticated_at is 'When the person gave their credentials';
comment on column staff_session.last_seen_at is 'The last request of the session';
comment on column staff_session.created_at is 'When the row was written';
comment on column staff_session.updated_at is 'When the row last changed';
comment on column staff_session.created_by is 'Who wrote the row';
comment on column staff_session.updated_by is 'Who last changed it';

create table sign_in_attempt (
    state_hash bytea not null,
    verifier bytea not null,
    nonce bytea not null,
    started_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    created_by varchar(100) not null default 'console',
    updated_by varchar(100) not null default 'console',
    constraint pk_sign_in_attempt primary key (state_hash)
);
comment on table sign_in_attempt is
'One sign-in under way, kept at most 5 minutes and used once.';
comment on column sign_in_attempt.state_hash is 'SHA-256 of the state of the sign-in';
comment on column sign_in_attempt.verifier is 'The PKCE verifier, encrypted with AES-256-GCM';
comment on column sign_in_attempt.nonce is 'What the ID token repeats, encrypted with AES-256-GCM';
comment on column sign_in_attempt.started_at is 'When the sign-in started';
comment on column sign_in_attempt.created_at is 'When the row was written';
comment on column sign_in_attempt.updated_at is 'When the row last changed';
comment on column sign_in_attempt.created_by is 'Who wrote the row';
comment on column sign_in_attempt.updated_by is 'Who last changed it';

-- The runtime role changes only what the service changes.
grant usage on schema public to console_app;
grant select, insert, update, delete on staff_session to console_app;
grant select, insert, delete on sign_in_attempt to console_app;
