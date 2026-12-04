#!/usr/bin/env bash
set -euo pipefail
: "${RELEASE_KEYSTORE_BASE64:?Release keystore secret is required}"
: "${RELEASE_STORE_PASSWORD:?Release password secret is required}"
: "${GITHUB_RUN_ID:?}" "${GITHUB_RUN_ATTEMPT:?}"
[[ "$GITHUB_RUN_ID" =~ ^[0-9]+$ && "$GITHUB_RUN_ATTEMPT" =~ ^[0-9]+$ ]] || exit 1

# Use the same isolated daemon gateway as the build job.
gateway=$(python3 - <<'PY'
import socket, struct
for line in open('/proc/net/route').read().splitlines()[1:]:
    fields = line.split()
    if fields[1] == '00000000':
        print(socket.inet_ntoa(struct.pack('<L', int(fields[2], 16))))
        break
PY
)
[[ "$gateway" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || exit 1
export DOCKER_HOST="tcp://$gateway:2375"
signer="myhealthapp-ci-signer-$GITHUB_RUN_ID-attempt-$GITHUB_RUN_ATTEMPT"
cleanup() {
  local result=$?
  trap - EXIT INT TERM
  docker rm -f "$signer" >/dev/null 2>&1 || { echo 'Could not remove signing container' >&2; exit 1; }
  exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# No network, source checkout or writable caches. Secrets only live in tmpfs.
# Auto-removal after ten minutes also covers loss of the runner process.
docker run --detach --rm --name "$signer" --network none --memory=256m --cpus=1 \
  --workdir /work --tmpfs /run/release:rw,noexec,nosuid,size=2m,mode=0700 \
  --volume myhealthapp-gradle-cache:/gradle-cache:ro \
  --volume myhealthapp-android-sdk-cache:/android-sdk:ro \
  myhealthapp-ci-job:local sleep 600 >/dev/null
docker cp scripts/ci/release_apk.py "$signer:/work/release_apk.py"
docker cp infra/ci/release-signing.json "$signer:/work/release-signing.json"
docker cp dist/android-signing-tools.json "$signer:/work/android-signing-tools.json"
docker cp dist/myhealthapp-release-unsigned.apk "$signer:/work/unsigned.apk"
python3 scripts/ci/release_apk.py secret-archive | docker exec -i "$signer" tar -x -C /run/release
docker exec "$signer" python3 /work/release_apk.py sign /work/unsigned.apk \
  /work/myhealthapp-release.apk /work/release-signing.json /work/android-signing-tools.json \
  /run/release /work/release-verification.json
docker cp "$signer:/work/myhealthapp-release.apk" dist/myhealthapp-release.apk
docker cp "$signer:/work/release-verification.json" dist/release-verification.json
