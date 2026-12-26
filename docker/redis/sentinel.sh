#!/bin/sh
# Watches both Redis. Two of the three sentinels have to agree before the standby takes over.
set -eu
export REDISCLI_AUTH="$REDIS_PASSWORD"

# The one that has a copy, or the only one that thinks it is the main one
find_main() {
  for wanted in 'connected_slaves:[1-9]' 'role:master'; do
    for name in redis redis-standby; do
      replication=$(redis-cli -h "$name" -t 1 info replication 2>/dev/null) || continue
      if echo "$replication" | grep -q role:master && echo "$replication" | grep -q "$wanted"; then
        getent hosts "$name" | awk '{ print $1; exit }'
        return
      fi
    done
  done
}

main=$(find_main)
while [ -z "$main" ]; do
  sleep 1
  main=$(find_main)
done
cat > /tmp/sentinel.conf <<END
port 26379
sentinel monitor shop $main 6379 2
sentinel auth-pass shop $REDIS_PASSWORD
sentinel down-after-milliseconds shop 3000
sentinel failover-timeout shop 10000
END
exec redis-sentinel /tmp/sentinel.conf
