# What to do when an alert arrives

[README](../README.md) · [Deployment](../DEPLOY.md#hear-about-problems) · [How to investigate](concepts/incident-triage.md)

Every alert has a section here, and CI checks that none is missing (`scripts/check-runbook.mjs`). The commands are for the server, in the folder with `.env`. During development add `--profile app`.

Start every time with these two:
```sh
docker compose ps -a
docker compose logs --since 30m <service>
```
Events that wait are not lost, so there is time to look for the cause first. Never change balances, stock or events in the database by hand.

An alert that only follows from another one is held back while that one lasts (`inhibit_rules` in `docker/prometheus/alertmanager.yml`). http://localhost:9093 shows those too, under **Inhibited**.

## Something does not run

### ServiceDown
Nobody answers as this service. `docker compose ps -a` tells whether it ended, restarts again and again, or is unhealthy. Start it with `docker compose up -d --no-build --wait <service>`. If it broke with an update, go back to the version before ([DEPLOY.md](../DEPLOY.md#go-back-to-an-earlier-version)). Without `caddy` or `frontend` the shop is closed, without `keycloak` nobody can log in, and without `storage` pictures are missing.

### InstanceLost
Fewer containers of a service run than in the last hour. The others do the work, so customers notice nothing yet. Read the log of the one that ended, then start it as above. After running with fewer on purpose this ends by itself within an hour.

### InfrastructureDown
- `postgres`: nothing can be saved. Read its log first. A full disk is the usual reason: see `DiskAlmostFull`. Services answer with 503 and events wait until it is back.
- `redis`: everybody is logged out, and nobody can log in.
- `kafka`: orders are accepted but do not become payable. Events wait in the outbox and go out by themselves afterwards.
- `blackbox-exporter`: only the watching of `frontend`, `keycloak`, `storage` and `caddy` has stopped. Start it again.

### KafkaCopiesMissing
Only with `compose.ha.yaml`. One of the three Kafkas is away or behind. Everything goes on, but do not restart another one now.

### DatabaseStandbyMissing
Only with `compose.ha.yaml`. The main PostgreSQL goes on alone, so nobody could take over. `docker compose exec postgres patronictl list` shows both; start the one that is missing.

## Something is about to run out

### DiskAlmostFull
When the disk is full, PostgreSQL stops. `df -h` and `docker system df` show what is large. Old images go with `docker image prune -a`, which keeps those in use. If `backups/pitr/wal` is large, see `ChangesNotArchived` and `BackupFailing`: old changes are deleted only after a good backup. Never delete a volume or something in the folder of PostgreSQL.

### MemoryAlmostFull
The service still uses more than 85% of its memory after cleaning up. Look at the heap on http://localhost:3300/d/health if the dashboards run. If it grows without end since a new version, go back. A restart gives time but is no solution.

### DatabaseConnectionsUsedUp
Requests of one service wait for a connection. Usually some statements are slow or wait for each other:
```sh
docker compose exec postgres psql -U postgres -c "SELECT pid, datname, state, wait_event_type, now() - xact_start AS since, left(query, 80) FROM pg_stat_activity WHERE state <> 'idle' ORDER BY since DESC NULLS LAST LIMIT 10"
```
PostgreSQL ends a statement after 30 seconds by itself.

### PostgresConnectionsUsedUp
The same command shows who has them. Every container of a service takes 10 of the 200. Look for containers that were left over from an update.

### RedisMemoryAlmostFull
It holds the logins. Above its limit it ends the logins that were unused for the longest time. Many new sessions within a short time can be a robot: look at the requests in the log of `api-gateway`. Otherwise raise `--maxmemory` in `compose.yaml`.

## Customers notice it

### ServerErrors
Search the log of the named service for `ERROR`. Each answer to a customer carries a `requestId`, and the same id is in the logs of all services. If it began with an update, go back.

### SlowAnswers
Look for slow statements as under `DatabaseConnectionsUsedUp`. The dashboard http://localhost:3300/d/health lists the slowest requests and queries.

### SlowCheckouts
Customers wait before they can pay. The order is accepted and waits for `inventory-service`: is it running, and is it behind (`EventsWaitInKafka`)?

### BrowserErrors
Scripts fail in the browsers of customers. The log of `api-gateway` has the message with file and line. After an update, some still use the files of the old version for a while.

### PagesFailOnServer
The web server could not render a page. The browser tries again, so the page may still appear. The log of `api-gateway` has the reason, often a service that did not answer.

### GoalAtRiskNow
Much more goes wrong than promised, and it goes on right now. The label says which goal: `requests`, `speed` or `checkouts`. Treat it like `ServerErrors`, `SlowAnswers` or `SlowCheckouts`.

### GoalAtRisk
The same, but slower: for hours a bit too much has gone wrong. It can wait until the morning, not until next week.

## Events and jobs

### OutboxStuck
A service cannot hand its events to Kafka. Is Kafka running? If it is, the log of the service says why. Nothing is lost.

### EventsWaitInKafka
A service reads its events more slowly than they arrive, or does not read at all. It may be stopped or wait for the database. If one event is tried again and again, its log repeats the same error.

### DeadLettersWaiting
The service gave up on an event. `/admin/dead-letters` shows it with the reason. Repair the cause first, then choose **Replay**. Discard an event only when its effect is not wanted any more: a discarded refund or stock change never happens. After 14 days replaying is refused, because the event could count twice.

### JobFailing
The log of the service has the error under the name of the job. It is tried again at its next time.

## Money and stock

Nothing here is corrected by itself. Find out what happened before you change anything.

### RefundsGivenUp
The payment provider refused a refund again and again. The customer sees it under the order and can try again or take the money into the wallet. The log of `mock-payment-service` has the reason.

### WalletsMismatched
The balance of a wallet is not the sum of its entries. This must never happen. The log of `mock-payment-service` names the check. Make a backup before anything else (`node scripts/database.mjs backup`), because it is evidence, and compare `wallet_entries` with the payments of that person.

### StockMismatched
The stock of a variant does not fit its reservations or its history. The log of `inventory-service` says which. The seller may sell more than there is, so tell them.

### BooksDiffer
The payment or stock of an order is not what `order-service` expected. `/admin/books` lists each difference. Often an event is still in `/admin/dead-letters`; replaying it solves both.

### BooksNotCompared
The nightly comparison has not reached this service for two days. Look in the log of `order-service` for the job at 03:30, and whether events wait in Kafka.

## Backups

### BackupMissing
No good backup for 36 hours. Is the container `backup` running? `docker compose logs backup` tells when the next one is due.

### BackupFailing
The log of `backup` has the reason, and it tries again every hour. A backup that cannot be read back counts as failed too. Often the disk is full.

### ChangesNotArchived
PostgreSQL cannot write to `backups/pitr`. It keeps the changes until it can, which fills the disk. Usually the folder is missing, belongs to somebody else or the disk is full. `docker compose up -d --no-build --force-recreate postgres` creates the folder again and closes the shop for a moment.
