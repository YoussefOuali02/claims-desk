-- Messages waiting to be published to Kafka. A row is written in the same transaction as the change
-- that caused it, so a claim and its message are saved together or not at all.
create table outbox (
    id          bigint generated always as identity primary key,
    topic       text        not null,
    message_key text        not null,
    payload     text        not null,
    created_at  timestamptz not null,
    sent_at     timestamptz
);

create index outbox_unsent on outbox (id) where sent_at is null;

-- One row per time the AI service was asked to read a claim.
create table claim_reading (
    request_id   uuid primary key,
    claim_id     bigint      not null references claim (id),
    reading      int         not null,
    status       text        not null check (status in ('WAITING', 'DONE', 'FAILED', 'OFF')),
    failure      text,
    result       text,
    requested_at timestamptz not null,
    completed_at timestamptz,
    unique (claim_id, reading)
);
