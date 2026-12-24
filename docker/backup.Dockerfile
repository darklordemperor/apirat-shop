FROM postgres:18-alpine
# rclone copies the pictures, httpd of busybox-extras tells Prometheus when the last backup was made
RUN apk upgrade --no-cache && apk add --no-cache busybox-extras rclone tzdata
COPY docker/backup/backup.sh /backup.sh
ENTRYPOINT ["sh", "/backup.sh"]
