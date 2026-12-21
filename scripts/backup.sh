#!/usr/bin/env bash
# Dumps both databases of the production stack into ./backups and removes dumps older than
# KEEP_DAYS. With BACKUP_BUCKET set in .env, the dumps are also copied to that S3/R2 bucket.
#
#   ./scripts/backup.sh
#   COMPOSE_FILE=docker-compose.yaml ./scripts/backup.sh     another stack
#   15 3 * * * cd /path/to/project && ./scripts/backup.sh >> backups/backup.log 2>&1     nightly, cron
set -euo pipefail
cd "$(dirname "$0")/.."

export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yaml}"
KEEP_DAYS="${KEEP_DAYS:-14}"
stamp="$(date -u +%Y%m%d-%H%M%S)"

umask 077
mkdir -p backups
trap 'rm -f backups/*.partial' EXIT

# .env is not sourced: values such as "Name <mail@host>" are valid for compose but not for a shell
env_value() {
    [ -f .env ] || return 0
    sed -n "s/^$1=//p" .env | tail -n 1 | tr -d '\r' | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'\$/\1/"
}

# A dump gets its final name only when it is complete
docker compose exec -T postgres pg_dump -U postgres -d postgres --format=custom \
    > "backups/postgres-$stamp.dump.partial"
mv "backups/postgres-$stamp.dump.partial" "backups/postgres-$stamp.dump"

docker compose exec -T mongo sh -c \
    'mongodump --quiet -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" \
     --authenticationDatabase admin --db projectm --archive --gzip' \
    > "backups/mongo-$stamp.archive.gz.partial"
mv "backups/mongo-$stamp.archive.gz.partial" "backups/mongo-$stamp.archive.gz"

bucket="${BACKUP_BUCKET:-$(env_value BACKUP_BUCKET)}"
if [ -n "$bucket" ]; then
    endpoint="${S3_ENDPOINT:-$(env_value S3_ENDPOINT)}"
    key="${S3_ACCESS_KEY:-$(env_value S3_ACCESS_KEY)}"
    secret="${S3_SECRET_KEY:-$(env_value S3_SECRET_KEY)}"
    for file in "postgres-$stamp.dump" "mongo-$stamp.archive.gz"; do
        # The keys go through stdin, so they do not show up in the process list
        printf 'user = "%s:%s"\n' "$key" "$secret" | curl --config - \
            --fail --silent --show-error --output /dev/null \
            --aws-sigv4 "aws:amz:auto:s3" \
            --header "x-amz-content-sha256: $(sha256sum "backups/$file" | cut -d' ' -f1)" \
            --upload-file "backups/$file" "$endpoint/$bucket/backups/$file"
    done
fi

find backups -maxdepth 1 -type f \( -name 'postgres-*.dump' -o -name 'mongo-*.archive.gz' \) \
    -mtime "+$KEEP_DAYS" -delete

echo "Backup $stamp is complete"
