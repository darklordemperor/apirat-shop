#!/bin/sh
# Runs on the server: `sh scripts/deploy.sh <image prefix> <image tag>`. Starts that version, and the one before again
# when the new one does not become healthy. Changes of the databases stay, so they must suit the version before too.
set -eu
cd "$(dirname "$0")/.."

[ -f .env ] || { echo "No .env here. Run scripts/production.mjs first, see DEPLOY.md" >&2; exit 1; }

current() { sed -n "s/^$1=//p" .env; }

use() {
  sed -i -e "s|^IMAGE_PREFIX=.*|IMAGE_PREFIX=$1|" -e "s|^IMAGE_TAG=.*|IMAGE_TAG=$2|" .env
}

old_prefix=$(current IMAGE_PREFIX)
old_tag=$(current IMAGE_TAG)

use "$1" "$2"
if ! docker compose pull --quiet; then
  use "$old_prefix" "$old_tag"
  echo "The images of $2 could not be loaded. Nothing changed" >&2
  exit 1
fi
if docker compose up -d --no-build --remove-orphans --wait --wait-timeout 600; then
  # Keeps the version before, to go back to
  docker image ls --filter "reference=$1*" --format '{{.Repository}}:{{.Tag}}' |
    grep -v -e ":$2\$" -e ":$old_tag\$" | xargs -r docker image rm > /dev/null
  echo "Running $2"
  exit 0
fi

docker compose logs --tail 50 >&2
use "$old_prefix" "$old_tag"
echo "$2 did not become healthy. Starting $old_tag again" >&2
docker compose up -d --no-build --remove-orphans --wait --wait-timeout 600 >&2
exit 1
