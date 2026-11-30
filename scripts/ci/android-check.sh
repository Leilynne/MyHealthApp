#!/usr/bin/env bash
set -euo pipefail
source scripts/ci/shared-queue.sh
: "${DOCKER_HOST:?An isolated CI Docker daemon is required}"
: "${GITHUB_RUN_ID:?}" "${GITHUB_JOB:?}" "${GITHUB_RUN_ATTEMPT:?}"
[[ "$GITHUB_RUN_ID" =~ ^[0-9]+$ && "$GITHUB_RUN_ATTEMPT" =~ ^[0-9]+$ && "$GITHUB_JOB" =~ ^[a-zA-Z0-9_-]+$ ]] || exit 1

# As on serv, use the job network gateway to avoid idle TCP connection drops.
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
docker info >/dev/null
controller=$(hostname)
controller_running=$(docker inspect --format '{{.State.Running}}' "$controller")
[ "$controller_running" = true ] || exit 1

key="$GITHUB_RUN_ID-$GITHUB_JOB-attempt-$GITHUB_RUN_ATTEMPT"
worker="myhealthapp-ci-build-$key"
owner="$worker"
ticket=''
cleanup() {
  local result=$?
  trap - EXIT INT TERM
  # Release shared capacity only after the heavy worker has stopped.
  if docker inspect "$worker" >/dev/null 2>&1; then
    docker rm -f "$worker" >/dev/null || exit 1
  fi
  if [ "$(q_label orchestrator)" = "$owner" ]; then
    q_release || exit 1
  fi
  [ -z "$ticket" ] || docker rm -f "$ticket" >/dev/null 2>&1 || true
  exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# Reuse the generic image that already runs this Forgejo job. All environment
# preparation happens INSIDE the queue-owning worker, after admission.
image=myhealthapp-ci-job:local
docker image inspect "$image" >/dev/null
docker create --name "$worker" --memory=2304m --cpus=2 \
  --workdir /workspace \
  --env "DOCKER_HOST=$DOCKER_HOST" --env "CI_CONTROLLER=$controller" \
  --env "CI_LOCK_WAIT_SECONDS=${CI_LOCK_WAIT_SECONDS:-2400}" \
  --env GRADLE_USER_HOME=/gradle-cache --env ANDROID_HOME=/android-sdk \
  --label myhealthapp.ci.worker=true --label "myhealthapp.ci.run=$GITHUB_RUN_ID" \
  --volume myhealthapp-gradle-cache:/gradle-cache \
  --volume myhealthapp-android-sdk-cache:/android-sdk \
  "$image" bash -ec '
    deadline=$((SECONDS + ${CI_LOCK_WAIT_SECONDS:-2400} + 600))
    while [ ! -f /tmp/myhealthapp-start ]; do
      [ "$SECONDS" -lt "$deadline" ] || exit 124
      # Before admission a live worker alone does not mean its waiter still exists.
      # Fail closed on an unavailable daemon too: no build has started yet.
      running=$(timeout 10s docker inspect --format "{{.State.Running}}" "$CI_CONTROLLER") || exit 125
      [ "$running" = true ] || exit 125
      sleep 1
    done
    exec timeout --kill-after=30s 5400 python3 scripts/ci/android_environment.py -- \
      ./gradlew --no-daemon --max-workers=1 \
      "-Dorg.gradle.jvmargs=-Xmx1280m -Dfile.encoding=UTF-8" \
      :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
  ' >/dev/null
docker start "$worker" >/dev/null
# The actual worker owns the lock. If the runner disappears, other projects
# still see a live owner until Gradle exits; then their existing stale-lock
# reaper may safely release it. Before admission, an orphan exits within one poll
# (plus the bounded Docker query); after admission, Gradle keeps the reservation.
q_acquire
tar --exclude=.git --exclude=.gradle --exclude='*/build' --exclude=local.properties \
  --exclude='.env*' --exclude='*.keystore' --exclude='*.jks' -cf - . | \
  docker cp - "$worker:/workspace"
docker exec "$worker" touch /tmp/myhealthapp-start
docker logs --follow "$worker"
[ "$(docker inspect --format '{{.State.Running}}' "$worker")" = false ] || exit 1
result=$(docker inspect --format '{{.State.ExitCode}}' "$worker")
mkdir -p dist
docker cp "$worker:/workspace/app/build/reports" dist/reports || true
docker cp "$worker:/workspace/app/build/test-results" dist/test-results || true
[ "$result" = 0 ] || exit "$result"
docker cp "$worker:/workspace/app/build/outputs/apk/debug/app-debug.apk" dist/myhealthapp-debug.apk
docker cp "$worker:/workspace/app/build/outputs/apk/release/app-release-unsigned.apk" dist/myhealthapp-release-unsigned.apk
