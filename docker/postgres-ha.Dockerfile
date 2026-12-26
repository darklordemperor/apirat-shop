# PostgreSQL that Patroni looks after, and etcd, where Patroni notes which one is the main one: see compose.ha.yaml
FROM postgres:18-alpine
# gosu changes the user, which is not needed here, and has known vulnerabilities
RUN rm /usr/local/bin/gosu
RUN apk upgrade --no-cache && apk add --no-cache etcd etcd-ctl python3 \
    && python3 -m venv /opt/patroni \
    && /opt/patroni/bin/pip install --no-cache-dir "patroni[etcd3]==4.1.6" "psycopg[binary]==3.3.11" \
    && /opt/patroni/bin/pip uninstall -y pip \
    && ln -s /opt/patroni/bin/patronictl /usr/local/bin/patronictl \
    && install -d -o postgres -g postgres -m 700 /var/lib/etcd
COPY docker/postgres/patroni.yml /etc/patroni.yml
COPY docker/postgres/patroni.sh /patroni.sh
COPY docker/postgres/init-multi-db.sh /init-multi-db.sh
ENV PATRONICTL_CONFIG_FILE=/etc/patroni.yml
USER postgres
ENTRYPOINT ["sh", "/patroni.sh"]
