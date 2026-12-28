-- The order screen. Every notification has one row here, and this row is always the truth.
create table notifications (
    id                  uuid primary key,
    recipient           varchar(2000) not null,          -- an email, a phone number, or a browser's push subscription (long)
    channel             varchar(10)   not null,
    subject             varchar(200),
    content             varchar(1000) not null,
    status              varchar(12)   not null,          -- PENDING, PROCESSING, RETRYING, SENT, DLQ
    retry_count         int           not null default 0,
    last_error          varchar(500),
    provider_message_id varchar(200),
    idempotency_key     varchar(80) unique,              -- the same request sent twice becomes one notification
    locked_until        timestamptz,                     -- a consumer that dies gives its claim back when this passes
    created_at          timestamptz   not null default now(),
    updated_at          timestamptz   not null default now(),
    sent_at             timestamptz
);
create index notifications_by_status on notifications (channel, status);
create index notifications_newest on notifications (created_at desc);

-- One line per try, so "what happened to this message?" always has an answer.
create table delivery_attempts (
    id              bigint generated always as identity primary key,
    notification_id uuid        not null references notifications (id) on delete cascade,
    outcome         varchar(12) not null,                -- SENT, FAILED or REJECTED
    error           varchar(500),
    duration_ms     bigint      not null,
    created_at      timestamptz not null default now()
);
create index attempts_of_notification on delivery_attempts (notification_id, id);

-- The outbox: tickets written down but not yet on the rail.
create table outbox (
    id              bigint generated always as identity primary key,
    notification_id uuid        not null references notifications (id) on delete cascade,
    topic           varchar(100) not null,
    created_at      timestamptz not null default now(),
    published_at    timestamptz
);
create index outbox_waiting on outbox (id) where published_at is null;

create table templates (
    code    varchar(50) primary key,
    subject varchar(200),
    body    varchar(1000) not null
);
insert into templates (code, subject, body) values
    ('order-ready', 'Your order is ready, {{name}}', 'Hi {{name}}, order {{order}} is ready to collect.'),
    ('order-late',  'Running a bit late',            'Hi {{name}}, order {{order}} needs {{minutes}} more minutes.');

-- Who was moved to the DLQ, who was put back, and which channel was switched off.
create table audit_log (
    id              bigint generated always as identity primary key,
    action          varchar(40) not null,
    notification_id uuid,
    detail          varchar(500),
    created_at      timestamptz not null default now()
);
