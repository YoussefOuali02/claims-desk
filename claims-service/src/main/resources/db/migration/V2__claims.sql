create table claim (
    id             bigint generated always as identity primary key,
    policy_id      bigint         not null references policy (id),
    owner_id       bigint         not null references user_account (id),
    incident_date  date           not null,
    description    varchar(2000)  not null,
    claimed_amount numeric(12, 2) not null,
    status         varchar(20)    not null,
    created_at     timestamptz    not null,
    version        bigint         not null
);
create index claim_owner on claim (owner_id);

create table claim_history (
    id       bigint generated always as identity primary key,
    claim_id bigint        not null references claim (id),
    status   varchar(20)   not null,
    note     varchar(2000),
    actor    varchar(60)   not null,
    at       timestamptz   not null
);
create index claim_history_claim on claim_history (claim_id);

create table claim_file (
    id           bigint generated always as identity primary key,
    claim_id     bigint       not null references claim (id),
    storage_key  varchar(40)  not null unique,
    name         varchar(200) not null,
    content_type varchar(40)  not null,
    size         bigint       not null
);
create index claim_file_claim on claim_file (claim_id);
