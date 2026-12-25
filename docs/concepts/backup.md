# Does a successful database dump include pictures?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

The shop stores identity and service data in separate databases and image bytes in object storage. A usable backup needs all of them.

```mermaid
flowchart TD
    A["Parallel dumps"] --> B["Scratch reads and picture copy"]
    B --> C["Completed backup folder"]
```

## How it works

[backup.sh · L35–44](../../docker/backup/backup.sh#L35-L44)

```bash
dump_all() {
  jobs=""
  for name in $DATABASES; do
    pg_dump -Fc -f "$1/$name.dump" "$name" &
    jobs="$jobs $!"
  done
  for job in $jobs; do
    wait "$job" || return 1
  done
}
```

The job starts parallel dumps, tests them individually and copies objects. Restore marks a ten-minute tail relative to the latest outbox record for publication again to bridge different snapshot times.

[database.mjs · L141–146](../../scripts/database.mjs#L141-L146)

```javascript
/**
 * Databases saved while the shop was running may differ by the events that were on their way. The ones of the last
 * minutes go out again; whoever has handled one already knows its id.
 */
const RESEND = `UPDATE outbox_events SET published_at = NULL
  WHERE created_at > (SELECT max(created_at) FROM outbox_events) - interval '10 minutes'`;
```

### Going back to a moment

A nightly folder cannot bring back what was written since. On a public server PostgreSQL also archives its log of changes to `backups/pitr`, at the latest a minute after each change, and the nightly job adds a copy of the whole server. `database.mjs at <time>` starts a second, private server from the last copy before that time, repeats the changes up to it and saves the databases of that moment as an ordinary backup folder.

[backup.sh · L125–129](../../docker/backup/backup.sh#L125-L129)

```bash
  tar -xzf "$PITR/base/$base/base.tar.gz" -C "$data" || return 1
  touch "$data/recovery.signal"
  cat >> "$data/postgresql.auto.conf" <<EOF
restore_command = 'gzip -dc $PITR/wal/%f.gz > %p'
recovery_target_time = '$moment+00'
```

The live shop is only read meanwhile. Somebody can look into the result first, and replacing the current data stays a separate step.

## Failure and limits

Separate nightly snapshots are not globally atomic; a folder made for one moment is. It has no pictures. If a file of changes is missing, going past it fails instead of stopping earlier without a word. When archiving fails, PostgreSQL keeps its log until the disk is full, which is why ChangesNotArchived exists. History outside the replay window and external effects need reconciliation. Backups on the same disk share the host failure risk.

## How to check

Read try_restore, the restore connection checks and the backup profile defaults. Confirm the 03:00 schedule and fourteen retained automatic copies. Do not execute restore against a running environment.

Related · [How far back does duplicate protection reach?](retention.md)

---

Previous · [Can the shop keep taking orders after one container dies?](high-availability.md) · Next · [Walkthrough](../concepts.md)
