-- The requests for legal holds are listed by status, the oldest first (PRD-004 FR-022, NFR-007).
create index ix_legal_hold_request_listed on legal_hold_request (requested_at, request_id);
