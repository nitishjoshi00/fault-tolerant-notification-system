-- People who log in and send. A demo account needs no address, and nothing it sends ever leaves the server.
create table accounts (
    id         uuid primary key,
    email      varchar(254) unique,
    name       varchar(30) not null,
    demo       boolean     not null default false,
    created_at timestamptz not null default now()
);

-- Who an account may write to. Nobody gets more than one invitation until they answer YES themselves.
create table receivers (
    id         uuid primary key,
    account_id uuid        not null references accounts (id) on delete cascade,
    name       varchar(30) not null,
    channel    varchar(10) not null,
    address    varchar(2000),                  -- empty for push until that person's own browser says yes
    answer     varchar(10) not null,           -- INVITED, YES, NO or BOUNCED
    invite     varchar(24) not null unique,    -- the secret part of their link, for YES today and STOP next year
    removed    boolean     not null default false, -- off the list, but remembered: adding them again sends no second invitation
    created_at timestamptz not null default now(),
    unique (account_id, channel, address)
);
create index receivers_of_account on receivers (account_id, created_at);

-- One message to several people. Each of them still gets a row and an outbox ticket of their own.
create table mailings (
    id           uuid primary key,
    account_id   uuid          not null references accounts (id) on delete cascade,
    subject      varchar(100),
    content      varchar(1000) not null,
    request_key  varchar(80)   not null,
    request_hash varchar(64)   not null,
    created_at   timestamptz   not null default now(),
    unique (account_id, request_key)           -- two people may use the same key, one person may not
);
create index mailings_of_account on mailings (account_id, created_at desc);

alter table notifications add column mailing_id uuid references mailings (id) on delete cascade;
-- Not a foreign key, on purpose. If the receiver is deleted while a message waits, the id has to stay:
-- "this receiver is gone" means don't send, and an empty column would mean "nobody to ask".
alter table notifications add column receiver_id uuid;
alter table notifications add column simulated boolean not null default false;
create index notifications_of_mailing on notifications (mailing_id) where mailing_id is not null;
create index notifications_by_receipt on notifications (provider_message_id) where provider_message_id is not null;

-- Addresses that came back, or whose owner pressed "spam". Only a hash, because all we need is "is it this one?".
create table bounced_addresses (
    address_hash varchar(64) primary key,
    reason       varchar(200) not null,
    created_at   timestamptz  not null default now()
);

insert into templates (code, subject, body) values
    ('invite', '{{sender}} would like to send you messages',
     '{{sender}} would like to send you messages. Yes or no? {{link}}');
