#!/usr/bin/env bash
# Run on serv from the uploaded setup directory, not in the production daemon.
set -euo pipefail
mapfile -t settings < <(python3 - "${1:?Path to shared queue JSON is required}" <<'PY'
import json, re, sys
values = json.load(open(sys.argv[1]))
for key in ['CI_SHARED_LOCK_NAME', 'CI_SHARED_LABEL_PREFIX', 'CI_SHARED_TICKET_PREFIX']:
    value = values[key]
    if not re.fullmatch(r'[a-zA-Z0-9][a-zA-Z0-9_.-]*', value):
        sys.exit('Invalid shared queue setting')
    print(value)
PY
)
[ "${#settings[@]}" = 3 ] || exit 1
export CI_SHARED_LOCK_NAME=${settings[0]} CI_SHARED_LABEL_PREFIX=${settings[1]} CI_SHARED_TICKET_PREFIX=${settings[2]}
docker() {
  command docker exec -i forgejo-runner-docker \
    docker --host unix:///run/user/1000/docker.sock "$@"
}
source scripts/ci/shared-queue.sh
GITHUB_RUN_ID=$(date +%s)
export GITHUB_RUN_ID GITHUB_JOB=myhealthapp-image-setup GITHUB_RUN_ATTEMPT=1
owner="myhealthapp-ci-image-setup-$GITHUB_RUN_ID"
ticket=''
interrupted=false
slot_acquired=false
cleanup() {
  local result=$?
  trap - EXIT INT TERM
  if [ "$slot_acquired" = true ] && { [ "$interrupted" = true ] || [ "$result" != 0 ]; }; then
    echo "Setup failed/interrupted; shared reservation retained by $owner. Verify the builder stopped before manual release." >&2
    exit "$result"
  fi
  if [ "$(q_label orchestrator)" = "$owner" ]; then
    q_release || exit 1
  fi
  [ -z "$ticket" ] || docker rm -f "$ticket" >/dev/null 2>&1 || true
  docker rm -f "$owner" >/dev/null 2>&1 || true
  exit "$result"
}
trap cleanup EXIT
trap 'interrupted=true; exit 130' INT
trap 'interrupted=true; exit 143' TERM
docker run --detach --rm --name "$owner" --memory=16m --cpus=0.1 busybox:1.37 sleep infinity >/dev/null
q_acquire
slot_acquired=true
for kind in bootstrap android; do
  image=myhealthapp-ci-job:local
  [ "$kind" != android ] || image=myhealthapp-android-ci:local
  tar -C infra/ci -cf - . | docker build --memory=2304m --file "$kind.Dockerfile" --tag "$image" -
done
echo 'MyHealthApp bootstrap and Android toolchain images built in the shared CI daemon'
