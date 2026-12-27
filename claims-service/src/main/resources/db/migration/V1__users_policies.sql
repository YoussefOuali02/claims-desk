create table user_account (
    id            bigint generated always as identity primary key,
    username      varchar(60)  not null unique,
    password_hash varchar(100) not null,
    role          varchar(20)  not null
);

create table policy (
    id         bigint generated always as identity primary key,
    number     varchar(20)  not null unique,
    holder_id  bigint       not null references user_account (id),
    address    varchar(200) not null,
    start_date date         not null,
    end_date   date         not null
);
