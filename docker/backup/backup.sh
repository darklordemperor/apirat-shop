#!/bin/sh
# Saves all databases and the uploaded pictures while the shop is running.
#
#   backup.sh daily    every day at BACKUP_AT to /backups/auto, and keeps the newest BACKUP_KEEP of them
#   backup.sh once     now, to /backups
#
# Every database is saved as it was at one moment, all of them within the same second. What one service has told the
# others in between is sent again after a restore (scripts/database.mjs), and nobody handles an event twice.
set -eu
umask 077

DATABASES="keycloak_db user_db catalog_db inventory_db order_db payment_db"
METRICS=/tmp/www/metrics
export PGOPTIONS="-c client_min_messages=warning"
export RCLONE_CONFIG_SHOP_TYPE=s3 RCLONE_CONFIG_SHOP_PROVIDER=Other RCLONE_CONFIG=/dev/null

say() {
  echo "$(date '+%F %T') $*"
}

# Restores a file into a database of its own, which nobody uses. A file that cannot be read back is no backup.
try_restore() {
  dropdb --if-exists restore_check \
    && createdb restore_check \
    && pg_restore -d restore_check --no-owner --no-privileges --exit-on-error "$1" \
    && dropdb restore_check
}

# Leaves a folder without ".unfinished" only when everything worked. "set -e" does not count in here, because the
# caller asks whether it worked
backup_to() {
  folder="$1/$(date -u +%Y-%m-%dT%H-%M-%S)"
  mkdir -p "$1"
  rm -rf "$1"/*.unfinished
  mkdir "$folder.unfinished" || return 1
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
  # A shop without pictures leaves no folder
  mkdir -p "$folder.unfinished/pictures"
  mv "$folder.unfinished" "$folder" || return 1
  say "Saved to $folder, $(du -sh "$folder" | cut -f1), $(find "$folder/pictures" -type f | wc -l) pictures"
}

# Only folders with a time as their name, and only in the folder of the daily backups
completed() {
  ls /backups/auto 2>/dev/null | grep -E '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}-[0-9]{2}-[0-9]{2}$' | sort -r
}

delete_old() {
  completed | tail -n "+$((BACKUP_KEEP + 1))" | while read -r old; do
    rm -rf "/backups/auto/$old"
    say "Deleted $old"
  done
}

# When the newest daily backup was made, in seconds, or 0
newest() {
  name=$(completed | head -n 1)
  [ -z "$name" ] && echo 0 && return
  date -u -d "$(echo "$name" | sed -E 's/T(..)-(..)-(..)$/ \1:\2:\3/')" +%s
}

publish_metrics() {
  mkdir -p /tmp/www
  {
    echo "# TYPE apirat_backup_last_success_timestamp_seconds gauge"
    echo "apirat_backup_last_success_timestamp_seconds $(newest)"
    echo "# TYPE apirat_backup_failed gauge"
    echo "apirat_backup_failed $1"
  } > "$METRICS.new"
  mv "$METRICS.new" "$METRICS"
}

seconds_until() {
  now=$(date +%s)
  next=$(date -d "$(date +%F) $1" +%s)
  [ "$next" -gt "$now" ] || next=$((next + 86400))
  echo $((next - now))
}

daily() {
  trap 'exit 0' TERM INT
  publish_metrics 0
  httpd -p 9100 -h /tmp/www
  # The computer may have been off at the time of the last one
  if [ $(($(date +%s) - $(newest))) -lt 86400 ]; then
    pause=$(seconds_until "$BACKUP_AT")
  else
    pause=0
  fi
  while true; do
    say "The next backup is in $((pause / 60)) minutes"
    sleep "$pause" &
    wait $!
    # In a shell of its own, so that a mistake ends this backup and not the next ones
    if (backup_to /backups/auto); then
      delete_old
      publish_metrics 0
      pause=$(seconds_until "$BACKUP_AT")
    else
      say "The backup failed. Trying again in an hour" >&2
      publish_metrics 1
      pause=3600
    fi
  done
}

case "${1:-}" in
  daily) daily ;;
  once) backup_to /backups ;;
  *) echo "Usage: backup.sh daily | once" >&2; exit 2 ;;
esac
