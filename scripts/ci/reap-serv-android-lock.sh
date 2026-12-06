#!/usr/bin/env bash
# Independent of runner lifetime; cron invokes this once a minute on serv.
set -euo pipefail
exec 9>/home/hellsingoff/forgejo-runner/.android-lock-reaper.lock
flock -n 9 || exit 0
docker() {
  command docker exec forgejo-runner-docker docker -H unix:///run/user/1000/docker.sock "$@"
}
source /home/hellsingoff/forgejo-runner/android-shared-queue.sh
q_reap_stale
