# Run Apirat Shop on a public server

Everything is prepared, but nothing runs anywhere yet: the server, the domain and the email service cost money and need accounts that only the owner can create.

The money in the shop stays simulated. Nobody can really pay, and customers should be told so.

## What you need

| What | Details |
|---|---|
| A server | Linux with 8 GB of memory, 2 or more processors and 60 GB of disk, from any provider. All containers together use about 4 GB when idle, and an update needs up to 1 GB more for a moment |
| Two host names | One for the shop, one for the login, such as `shop.example.com` and `login.example.com`. Both point to the address of the server (`A` records) |
| An email service | SMTP with a user, a password and STARTTLS (usually port 587). Without it nobody can confirm an account or hear about an order, and no alert arrives |
| Open ports | 80 and 443 for everybody, 22 (SSH) for you. Nothing else |

## Set up the server once

1. Install [Docker Engine with Compose](https://docs.docker.com/engine/install/) and Node.js 20 or newer.
2. Create a user for the deployments that may use Docker (`sudo adduser deploy`, `sudo usermod -aG docker deploy`), and log in as this user.
3. Put the files of this repository into `~/apirat-shop`, for example with `git clone`.
4. Write the settings. This creates new passwords in `.env`:
   ```sh
   node scripts/production.mjs init --shop shop.example.com --login login.example.com --email you@example.com
   ```
5. Open `.env` and fill in `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER` and `SMTP_PASSWORD`. Alerts go to `ALERT_EMAIL`, which is the address from step 4. Put a copy of the file in a safe place: the data cannot be read without its passwords.
6. Start the shop. The first time, the server builds it, which takes a while:
   ```sh
   docker compose up -d --build --wait
   ```
7. Register at the shop like any customer, then make this account the administrator:
   ```sh
   node scripts/production.mjs make-admin <username>
   ```
   Then add an authenticator app for it at `/security`: the pages of admins stay closed without one.
8. Send yourself a test alert. The email comes within a minute:
   ```sh
   docker compose exec alertmanager amtool --alertmanager.url=http://localhost:9093 alert add alertname=Test --annotation='summary="The alerts arrive"'
   ```

There are no test accounts. Do not load the demo data (`seed-demo.mjs`): the passwords of its accounts are in this repository.

## Deploy by itself after every merge

`.github/workflows/deploy.yml` runs after CI has passed on `main`, or by hand under **Actions → Deploy**. It builds the images, stores them in the registry of GitHub, and starts them on the server. It does nothing until `DEPLOY_HOST` exists.

1. Create a key only for this, and allow it on the server:
   ```sh
   ssh-keygen -t ed25519 -f deploy-key -N "" -C github-deploy
   ssh-copy-id -i deploy-key.pub deploy@<server>
   ```
2. In the repository under **Settings → Secrets and variables → Actions**, add:

   | Kind | Name | Value |
   |---|---|---|
   | Secret | `DEPLOY_SSH_KEY` | the content of `deploy-key` |
   | Variable | `DEPLOY_KNOWN_HOSTS` | the output of `ssh-keyscan -t ed25519 <server>` |
   | Variable | `DEPLOY_USER` | `deploy` |
   | Variable | `DEPLOY_HOST` | the address of the server; add it last |

3. Delete `deploy-key` from your computer.
4. To approve every deployment by hand, add yourself as a reviewer under **Settings → Environments → production**.

A user who may use Docker can do everything on the server, so treat the key like the password of the administrator.

## Go back to an earlier version

An update replaces one service after the other while customers go on shopping (`scripts/update.mjs`). When a new version does not become healthy, `scripts/deploy.sh` starts the one before again and the workflow fails. To go back later, run on the server:
```sh
sh scripts/deploy.sh ghcr.io/<owner>/<repository>/ <commit>
```
The version before is still on the server. For an older one, log in to `ghcr.io` first.

Changes of the databases are not undone, and during an update both versions use them. A migration therefore has to suit the version before as well: add first, and remove in a later version.

## Back up

The server makes a backup every night at 03:00 in `backups/auto` and keeps 14 of them, while the shop goes on (`BACKUP_AT` and `BACKUP_KEEP` in `.env`). `docker compose logs backup` tells whether it worked. To make one at once, for example before an update:
```sh
node scripts/database.mjs backup
```
**They are on the same disk as the shop.** Copy the folders to another place regularly, together with `.env`. They hold personal data.

To restore one, copy it back into `backups/` first, stop the shop, and start it again afterwards:
```sh
docker compose stop caddy frontend api-gateway user-service catalog-service inventory-service order-service mock-payment-service keycloak
node scripts/database.mjs restore backups/<time> --replace
docker compose up -d --no-build --wait
```

### Go back to a moment

After a mistake, such as deleted products, the last night may be too long ago. PostgreSQL also writes every change to `backups/pitr`, at the latest a minute later, and the backup of the night adds a copy of the whole server. With both, the databases can be saved as they were at any moment since the oldest copy (`PITR_KEEP`, 7 days). The shop goes on meanwhile:
```sh
node scripts/database.mjs at "2026-12-24 10:29:59+07"
```
This makes `backups/at-<time>`. Restore it as above, which also undoes everything that happened since: orders, payments and new accounts. It has no pictures, so those of today stay. To get back only a few things, read them from the files with `pg_restore` instead.

The folder needs room for 7 compressed copies of the server and all changes of a week. The alert `ChangesNotArchived` says when PostgreSQL cannot write there. This also is on the same disk.

A server that was set up before 2026-12-25 gets it with the next `docker compose up -d --no-build --wait`, which starts PostgreSQL again: the shop stops for a moment.

## Hear about problems

The profile `alerts` runs with the shop: Prometheus looks at every service, the website, Caddy, Keycloak, the database, the storage of the pictures, Redis, Kafka, the backup and how full the disk is, and Alertmanager sends an email to `ALERT_EMAIL` when something needs a person. An email says what is wrong, comes again every 4 hours while it lasts, and another one says when it is over. The rules are in `docker/prometheus/alerts.yml` and `slo.yml`.

The [runbook](docs/runbook.md) says for every alert what to do. When one thing causes others, only the cause arrives: if PostgreSQL is down, no emails about slow pages and waiting events.

Most emails need a decision in the Admin Console: `/admin/dead-letters` for events that failed, `/admin/books` for money or stock that does not agree.

**It runs on the same server as the shop.** When the whole server is gone, no email comes either. Let a service somewhere else ask for `https://<SHOP_HOST>` every few minutes.

The logs of each container take at most 100 MB, then the oldest lines go.

To see the alerts, or to silence one while you repair something, open a tunnel, then http://localhost:9090/alerts or http://localhost:9093:
```sh
ssh -L 9090:localhost:9090 -L 9093:localhost:9093 deploy@<server>
```

A `.env` that was made before 2026-12-25 needs three changes, then `docker compose up -d --no-build --wait`: add `alerts` to `COMPOSE_PROFILES`, `ALERT_EMAIL=<your address>`, and `METRICS_DB_PASSWORD=` with the output of `openssl rand -hex 24`. Without the last one no command of Docker Compose works there.

## Administer the logins

The console of Keycloak cannot be reached from the internet. Open a tunnel, then http://localhost:8180/admin with the user `admin` and `KEYCLOAK_ADMIN_PASSWORD`:
```sh
ssh -L 8180:localhost:8180 deploy@<server>
```

Passkeys belong to `LOGIN_HOST`: when that name changes, everybody has to add theirs again. A Keycloak that was started before 2026-12-24 does not offer them yet: switch on **Enable Passkeys** in the console under **Authentication → Policies → WebAuthn Passwordless Policy**.

Keycloak reads `production/realm.json` and `SMTP_*` only into an empty database. Change the mail server later in the console under **Realm settings → Email**, and also in `.env` for the emails about orders (then `docker compose up -d`).

## Try it on this computer first

With names that end in `.localhost`, Caddy makes its own certificate, and the browser warns about it. Use a copy of the repository in another folder, because the setup uses the same container names and ports as the one for development.

## What is not included

One server means one place that can fail: there is no second server, and an update of PostgreSQL, Kafka, Keycloak or the storage itself stops the shop for a moment. `compose.ha.yaml`, which runs every service, Keycloak and the database twice and Kafka three times, is for the development setup and was not tried together with `compose.production.yaml`. Traces, logs in one place and dashboards (the rest of the profile `monitoring`) are for development and are not started.
