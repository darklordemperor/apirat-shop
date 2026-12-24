#!/bin/sh
# Redis with a standby (compose.ha.yaml). They know each other by address: a name leads nowhere as soon as its
# container stops, and looking for it would keep the sentinels busy for longer than they may be silent.
set -eu
me=$(hostname -i)

# The main one, as the sentinels say; nothing while there are none
main() {
  for sentinel in $SENTINELS; do
    redis-cli -h "$sentinel" -p 26379 -t 1 sentinel get-master-addr-by-name shop 2>/dev/null | head -n 1 | grep . && return
  done
  true
}

# The logins are in memory only. If this was the main one, the other one still has them and takes over in a moment
main=$(main)
for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
  [ "$main" = "$me" ] || break
  sleep 1
  main=$(main)
done
if [ -z "$main" ]; then
  main=$(getent hosts redis | awk '{ print $1; exit }')
fi

set -- --requirepass "$REDIS_PASSWORD" --masterauth "$REDIS_PASSWORD" --save "" \
  --maxmemory 128mb --maxmemory-policy volatile-lru
if [ -n "$main" ] && [ "$main" != "$me" ]; then
  set -- "$@" --replicaof "$main" 6379
fi
exec redis-server "$@"
