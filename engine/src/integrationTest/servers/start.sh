#!/bin/sh
# Starts the test servers and writes a rclone.conf for them. Usage: start.sh <rclone> <rclone.conf>
# Stop them with: docker compose -f engine/src/integrationTest/servers/compose.yml down -v
set -eu
rclone=$(realpath "$1")
conf=$(realpath -m "$2")
cd "$(dirname "$0")"
# Every source of the official images limits downloads per address, and CI shares its addresses with others.
# linuxserver publishes the same SFTP image in two places. Each line is one attempt: official images, SFTP image.
for sources in 'docker.io/library ghcr.io/linuxserver' 'public.ecr.aws/docker/library docker.io/linuxserver' \
  'mirror.gcr.io/library ghcr.io/linuxserver' none; do
  if [ "$sources" = none ]; then echo "The images could not be loaded"; exit 1; fi
  export OFFICIAL_IMAGES="${sources% *}" LINUXSERVER_IMAGES="${sources#* }"
  docker compose pull --quiet --policy missing && break
  # The other images have only one source, which may be overloaded for a moment.
  sleep 30
done
docker compose up -d

occ() { docker compose exec -T -u www-data nextcloud php occ "$@"; }
echo "Waiting for Nextcloud"
i=0
until occ status 2>/dev/null | grep -q 'installed: true'; do
  i=$((i + 1))
  if [ $i -gt 120 ]; then docker compose logs --tail 50 nextcloud; exit 1; fi
  sleep 1
done
# An app password, as the app will use it. Its check is also much faster than that of the login password.
password=$(occ user:auth-tokens:add --no-interaction --name tests tester | tail -1)
# The tests also log in wrongly, which would soon lock out all of them.
occ config:system:set auth.bruteforce.protection.enabled --value=false --type=boolean > /dev/null
# Nextcloud can leave a lock behind when it fails. The tests cannot wait an hour for it to expire.
occ config:system:set filelocking.ttl --value=30 --type=integer > /dev/null
# The example files of a new account only cost time.
occ config:system:set skeletondirectory --value= > /dev/null

obscure() { printf '%s' "$1" | "$rclone" obscure -; }
cat > "$conf" <<CONF
[nextcloud]
type = webdav
url = http://127.0.0.1:8080/remote.php/dav/files/tester
vendor = nextcloud
user = tester
pass = $(obscure "$password")

[sftp]
type = sftp
host = 127.0.0.1
port = 2222
known_hosts_file = none
user = tester
pass = $(obscure only-for-tests)

[smbserver]
type = smb
host = 127.0.0.1
port = 4445
user = tester
pass = $(obscure only-for-tests)

[smb]
type = alias
remote = smbserver:files

[s3server]
type = s3
provider = Other
endpoint = http://127.0.0.1:9000
access_key_id = tester
secret_access_key = only-for-tests

[s3]
type = alias
remote = s3server:bucket
CONF
for remote in nextcloud sftp smb s3; do
  i=0
  until "$rclone" --config "$conf" --retries 1 --low-level-retries 1 lsf "$remote:" > /dev/null 2>&1; do
    i=$((i + 1))
    if [ $i -gt 10 ]; then "$rclone" --config "$conf" lsf "$remote:" || true; echo "$remote is not reachable"; exit 1; fi
    sleep 1
  done
  echo "$remote is ready"
done
