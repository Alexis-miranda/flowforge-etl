#!/bin/sh
# Uploads deploy/demo-data/*.csv through the API as the bootstrap ADMIN, once.
# Runs in the "seed" service of docker-compose.yml.
set -eu

API=http://api:8080

if [ "${FLOWFORGE_SEED_DEMO_DATA:-true}" != "true" ]; then
  echo "seed: FLOWFORGE_SEED_DEMO_DATA is not true, nothing to do"
  exit 0
fi

# -K - reads the credentials from stdin, so they never appear in the process list.
credentials() {
  printf 'user = "%s:%s"\n' "$FLOWFORGE_ADMIN_USERNAME" "$FLOWFORGE_ADMIN_PASSWORD"
}

history=$(credentials | curl -fsS -K - "$API/api/executions?page=0&size=1")
case "$history" in
  *'"totalItems":0'*) ;;
  *) echo "seed: executions already exist, skipping"; exit 0 ;;
esac

for file in /demo-data/*.csv; do
  name=$(basename "$file")
  status=$(credentials | curl -sS -K - -o /tmp/response -w '%{http_code}' \
    -X POST "$API/api/uploads" \
    -H "X-File-Name: $name" -H "Content-Type: text/csv" \
    --data-binary "@$file")
  case "$status" in
    202) echo "seed: queued $name" ;;
    409) echo "seed: $name was already loaded" ;;
    *)   echo "seed: $name failed with HTTP $status: $(cat /tmp/response)"; exit 1 ;;
  esac
done
