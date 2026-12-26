FROM postgres:19-alpine
# gosu starts the database server, which does not run here, and has known vulnerabilities
RUN rm /usr/local/bin/gosu
# rclone copies the pictures, httpd of busybox-extras tells Prometheus when the last backup was made
RUN apk upgrade --no-cache && apk add --no-cache busybox-extras rclone tzdata
COPY docker/backup/backup.sh /backup.sh
USER postgres
ENTRYPOINT ["sh", "/backup.sh"]
