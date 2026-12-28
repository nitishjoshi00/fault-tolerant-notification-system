-- The search for stuck messages runs every minute and should not read the finished ones.
create index notifications_unfinished on notifications (updated_at)
    where status in ('PENDING', 'PROCESSING', 'RETRYING');
