# Does a successful database dump include pictures?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

The shop stores identity and service data in separate databases and image bytes in object storage. A usable backup needs all of them.

```mermaid
flowchart TD
    A["Parallel dumps"] --> B["Scratch reads and picture copy"]
    B --> C["Completed backup folder"]
```

## How it works

[backup.sh · L36–49](../../docker/backup/backup.sh#L36-L49)

```bash
jobs=""
for name in $DATABASES; do
  pg_dump -Fc -f "$folder.unfinished/$name.dump" "$name" &
  jobs="$jobs $!"
done
for job in $jobs; do
  wait "$job" || return 1
done
for name in $DATABASES; do
  try_restore "$folder.unfinished/$name.dump" || return 1
done
# The shop creates it with its first picture
rclone mkdir --quiet "shop:$S3_BUCKET" || return 1
rclone copy --quiet "shop:$S3_BUCKET" "$folder.unfinished/pictures" || return 1
```

The job starts parallel dumps, tests them individually and copies objects. Restore marks a ten-minute tail relative to the latest outbox record for publication again to bridge different snapshot times.

[database.mjs · L122–127](../../scripts/database.mjs#L122-L127)

```javascript
/**
 * Databases saved while the shop was running may differ by the events that were on their way. The ones of the last
 * minutes go out again; whoever has handled one already knows its id.
 */
const RESEND = `UPDATE outbox_events SET published_at = NULL
  WHERE created_at > (SELECT max(created_at) FROM outbox_events) - interval '10 minutes'`;
```

## Failure and limits

Separate snapshots are not globally atomic. History outside the replay window and external effects need reconciliation. Backups on the same disk share the host failure risk.

## How to check

Read try_restore, the restore connection checks and the backup profile defaults. Confirm the 03:00 schedule and fourteen retained automatic copies. Do not execute restore against a running environment.

Related · [How far back does duplicate protection reach?](retention.md)

---

Previous · [Can the shop keep taking orders after one container dies?](high-availability.md) · Next · [Walkthrough](../concepts.md)
