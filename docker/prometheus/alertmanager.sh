#!/bin/sh
# Starts Alertmanager on a public server (compose.production.yaml). It cannot read its settings from the environment, so
# this writes them: the mail server and the address from .env, everything else from alertmanager.yml.
set -eu
umask 077

export SMARTHOST="$SMTP_HOST:$SMTP_PORT"
printf '%s' "$SMTP_PASSWORD" > /tmp/smtp-password

awk '
  function quoted(name,   value) {
    value = ENVIRON[name]
    gsub(/\047/, "\047\047", value)
    return "\047" value "\047"
  }
  /^[^ #]/ { replacing = 0 }
  /^global:/ {
    replacing = 1
    print
    print "  smtp_smarthost: " quoted("SMARTHOST")
    print "  smtp_from: " quoted("MAIL_FROM")
    print "  smtp_require_tls: true"
    if (ENVIRON["SMTP_USER"] != "") {
      print "  smtp_auth_username: " quoted("SMTP_USER")
      print "  smtp_auth_password_file: /tmp/smtp-password"
    }
    print ""
  }
  replacing { next }
  /^ *- to:/ {
    sub(/to:.*/, "to: ")
    print $0 quoted("ALERT_EMAIL")
    next
  }
  { print }
' /etc/alertmanager/alertmanager.yml > /tmp/alertmanager.yml

# Alerts that nobody receives are worse than none
if grep -v '^#' /tmp/alertmanager.yml | grep -q 'apirat\.local'; then
  echo "An address of the development setup is left in alertmanager.yml" >&2
  exit 1
fi

exec /bin/alertmanager --config.file=/tmp/alertmanager.yml --storage.path=/alertmanager
