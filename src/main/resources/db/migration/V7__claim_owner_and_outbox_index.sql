-- Whose claim it is. Without a name on it, a consumer that comes back too late could give away the claim of the one after it.
alter table notifications add column claimed_by uuid;
-- Deleting an old notification takes its tickets along. Without this index Postgres read the whole outbox for each one.
create index outbox_of_notification on outbox (notification_id);
