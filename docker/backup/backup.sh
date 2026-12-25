#!/bin/sh
# Saves all databases and the uploaded pictures while the shop is running.
#
#   backup.sh daily    every day at BACKUP_AT to /backups/auto, and keeps the newest BACKUP_KEEP of them
#   backup.sh once     now, to /backups
#   backup.sh at <time>    the databases as they were at that moment, to /backups/at-<time>
#
# The last one works where PostgreSQL also archives every change (compose.production.yaml). For it, "daily" copies the
# whole server too, and keeps PITR_KEEP of those copies in /backups/pitr with the changes since the oldest one.
#
# Every database is saved as it was at one moment, all of them within the same second. What one service has told the
# others in between is sent again after a restore (scripts/database.mjs), and nobody handles an event twice.
set -eu
umask 077

DATABASES="keycloak_db user_db catalog_db inventory_db order_db payment_db"
METRICS=/tmp/www/metrics
PITR=/backups/pitr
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

# All databases of the server at PGHOST, into a folder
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

now() {
  date -u +%Y-%m-%dT%H-%M-%S
}

# Leaves a folder without ".unfinished" only when everything worked. "set -e" does not count in here, because the
# caller asks whether it worked
backup_to() {
  folder="$1/$(now)"
  mkdir -p "$1"
  rm -rf "$1"/*.unfinished
  mkdir "$folder.unfinished" || return 1
  dump_all "$folder.unfinished" || return 1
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

# Only folders with a time as their name, the newest first
completed() {
  ls "$1" 2>/dev/null | grep -E '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}-[0-9]{2}-[0-9]{2}$' | sort -r
}

delete_old() {
  completed "$1" | tail -n "+$(($2 + 1))" | while read -r old; do
    rm -rf "${1:?}/$old"
    say "Deleted $1/$old"
  done
}

# Copies the files of the whole server. Its folder is named after the end: from then on every moment can be reached
copy_server() {
  [ "$(psql -d postgres -Atc 'SHOW archive_mode')" = on ] || return 0
  mkdir -p "$PITR/base" || return 1
  rm -rf "$PITR"/base/*.unfinished
  copy="$PITR/base/$(now).unfinished"
  pg_basebackup -D "$copy" -Ft -z -X none --checkpoint=fast --no-password || return 1
  pg_verifybackup --no-parse-wal "$copy" > /dev/null || return 1
  mv "$copy" "$PITR/base/$(now)" || return 1
  delete_old "$PITR/base" "$PITR_KEEP"
  oldest=$(completed "$PITR/base" | tail -n 1)
  # It says which file of changes comes first. Those before are of no use any more
  first=$(tar -xzOf "$PITR/base/$oldest/base.tar.gz" backup_label | sed -n 's/^START WAL LOCATION: .*(file \([0-9A-F]*\))$/\1/p')
  [ -n "$first" ] || return 1
  pg_archivecleanup -x .gz "$PITR/wal" "$first" || return 1
  say "Every moment since $oldest can be brought back, $(du -sh "$PITR" | cut -f1)"
}

# Starts a second server in here from the last copy before the moment, repeats the changes up to it, and saves its
# databases. The real one goes on and is only read
save_as_at() {
  moment=$(date -u -d "$1" '+%F %T')
  name=$(echo "$moment" | sed 's/ /T/; s/:/-/g')
  base=$(completed "$PITR/base" | awk -v at="$name" '$0 <= at { print; exit }')
  if [ -z "$base" ]; then
    echo "Nothing goes back to $moment UTC. The first moment is $(completed "$PITR/base" | tail -n 1)" >&2
    return 1
  fi
  # The last changes are still in a file that is not full. A change after the moment shows that nothing is missing
  file=$(psql -d postgres -Atc 'SELECT pg_current_xact_id()' -c 'SELECT pg_walfile_name(pg_switch_wal())' | tail -n 1) || file=
  if [ -n "$file" ]; then
    for _ in $(seq 60); do
      [ -e "$PITR/wal/$file.gz" ] && break
      sleep 1
    done
  else
    say "PostgreSQL does not answer, so only what it has archived is there" >&2
  fi

  data=/tmp/server
  rm -rf "$data"
  mkdir -m 700 "$data" || return 1
  say "Repeating the changes from $base to $moment UTC"
  tar -xzf "$PITR/base/$base/base.tar.gz" -C "$data" || return 1
  touch "$data/recovery.signal"
  cat >> "$data/postgresql.auto.conf" <<EOF
restore_command = 'gzip -dc $PITR/wal/%f.gz > %p'
recovery_target_time = '$moment+00'
recovery_target_action = 'promote'
hot_standby = off
archive_mode = off
listen_addresses = ''
unix_socket_directories = '/tmp'
EOF
  pg_ctl start -D "$data" -l /tmp/server.log > /dev/null || true
  # It lets nobody in before it has reached the moment, and ends when it cannot reach it
  until psql -h /tmp -d postgres -qAtc 'SELECT 1' > /dev/null 2>&1; do
    if ! pg_ctl status -D "$data" > /dev/null; then
      tail -n 5 /tmp/server.log >&2
      return 1
    fi
    sleep 1
  done
  folder="/backups/at-$name"
  rm -rf "$folder.unfinished"
  mkdir "$folder.unfinished" || return 1
  (export PGHOST=/tmp && dump_all "$folder.unfinished") || return 1
  pg_ctl stop -D "$data" -m immediate > /dev/null
  rm -rf "$folder"
  mv "$folder.unfinished" "$folder" || return 1
  say "Saved to $folder"
}

# When the newest daily backup was made, in seconds, or 0
newest() {
  name=$(completed /backups/auto | head -n 1)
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
  saved=no
  while true; do
    say "The next backup is in $((pause / 60)) minutes"
    sleep "$pause" &
    wait $!
    # In a shell of its own, so that a mistake ends this backup and not the next ones
    if [ "$saved" = no ] && (backup_to /backups/auto); then
      delete_old /backups/auto "$BACKUP_KEEP"
      saved=yes
    fi
    if [ "$saved" = yes ] && (copy_server); then
      saved=no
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
  at) save_as_at "${2:?a time}" ;;
  *) echo "Usage: backup.sh daily | once | at <time>" >&2; exit 2 ;;
esac
