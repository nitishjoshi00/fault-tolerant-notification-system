# Growing it

Not built. This is what I would change, and what would make me do it.

**Losing Postgres.** This is the one part that everything needs. If its disk dies today, the messages of that day are gone up to the last backup, and until it is back nothing is accepted. A second Postgres that gets every change as it happens (a hot standby, with synchronous replication) and takes over by itself closes that gap. A managed database, such as RDS with Multi-AZ, does the same for money.

**Losing a Kafka broker.** Three brokers, `replication.factor=3`, `min.insync.replicas=2`. The producer already uses `acks=all`, so a confirmed ticket is then on two machines at least. The outbox covers the minutes when Kafka is away.

**More messages than three consumers can send.** Raise `app.kafka.partitions` and run more copies of the app. A partition has one consumer per group, so partitions are the ceiling. The rate limit stays right, because all copies share the bucket in Redis.

**Losing Redis.** The rate limiter carries on without it and the money caps refuse. Redis Cluster splits data over machines, which three small buckets don't need. A replica with automatic failover fits better.

**Losing a whole region.** MirrorMaker 2 copies the topics to a second Kafka, and Postgres streams to a replica there. The copies run a little behind, so after a switch some messages arrive twice. The claim in Postgres skips the ones it knows about.

**A much bigger outbox.** Polling every 200 ms is fine here. At thousands a second, Debezium can read the table's changes from the Postgres log instead.
