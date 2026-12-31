-- After this moment nobody needs the message any more. Empty means that it is always worth sending.
alter table notifications add column expires_at timestamptz;
