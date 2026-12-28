-- A hash of the request that came with an Idempotency-Key. The same key with a different request is refused.
alter table notifications add column request_hash varchar(64);
