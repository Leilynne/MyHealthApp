#!/usr/bin/env bash
# Neutral protocol names; old variables are normalized during the rolling migration.
CI_SHARED_LOCK_NAME=${CI_SHARED_LOCK_NAME:-forgejo-ci-lock}
CI_SHARED_LABEL_PREFIX=${CI_SHARED_LABEL_PREFIX:-forgejo.ci}
CI_SHARED_TICKET_PREFIX=${CI_SHARED_TICKET_PREFIX:-forgejo-ci-ticket}
case "$CI_SHARED_LOCK_NAME/$CI_SHARED_LABEL_PREFIX/$CI_SHARED_TICKET_PREFIX" in
  forgejo-ci-lock/forgejo.ci/forgejo-ci-ticket|epicly-forgejo-ci-lock/epicly.ci/epicly-ci-ticket) ;;
  *) echo 'Unsupported shared queue protocol; inspect serv configuration' >&2; return 1 ;;
esac
CI_SHARED_LOCK_NAME=forgejo-ci-lock
CI_SHARED_LABEL_PREFIX=forgejo.ci
CI_SHARED_TICKET_PREFIX=forgejo-ci-ticket
q_docker() { docker "$@"; }
# Reap terminal Android workers or the cancelled CI task ahead of this FIFO head.
q_task_reaper=${BASH_SOURCE[0]%/*}/reap-shared-task-lock.sh
q_reap_stale() {
  local guard_id holder state worker_run lock_run neutral_id neutral_owner workers
  read -r guard_id holder lock_run < <(docker inspect --format '{{.Id}} {{index .Config.Labels "epicly.ci.orchestrator"}} {{index .Config.Labels "epicly.ci.run"}}' epicly-forgejo-ci-lock 2>/dev/null) || return 0
  if [[ "$holder" =~ ^[0-9a-f]{12,64}$ ]]; then
    bash "$q_task_reaper"
    return
  fi
  [[ "$holder" =~ ^myhealthapp-ci-build-([0-9]+)-android-quality-attempt-[0-9]+$ ]] || return 0
  [ "${BASH_REMATCH[1]}" = "$lock_run" ] || return 0
  if read -r state worker_run < <(docker inspect --format '{{.State.Status}} {{index .Config.Labels "myhealthapp.ci.run"}}' "$holder" 2>/dev/null); then
    [[ "$state" = exited || "$state" = dead ]] || return 0
    [ "$worker_run" = "$lock_run" ] || return 0
  else
    # A failed inspect alone is not evidence of absence. Require a successful list.
    workers=$(docker ps -aq --filter "name=^/$holder$") || return 0
    [ -z "$workers" ] || return 0
  fi
  if read -r neutral_id neutral_owner < <(docker inspect --format '{{.Id}} {{index .Config.Labels "forgejo.ci.orchestrator"}}' forgejo-ci-lock 2>/dev/null); then
    if [ "$neutral_owner" = "$holder" ]; then
      docker rm "$neutral_id" >/dev/null || return 1
    fi
  fi
  # IDs prevent removal of a new owner's reservation after a competing reaper.
  docker rm "$guard_id" >/dev/null
}
q_label() { docker inspect --format "{{index .Config.Labels \"epicly.ci.$1\"}}" epicly-forgejo-ci-lock 2>/dev/null || true; }
# --- Fair queue for forgejo-ci-lock, shared by all serv projects.
# Keep these copies identical. The legacy lock and labels are compatibility guards
# for old commits: never create an independent queue during a rolling migration.
# Every waiter registers a ticket: a self-expiring container labelled with the time it
# started waiting and with its owner. Only the oldest live ticket may take a free lock,
# so whoever waited longest goes next instead of whoever polls at the right moment.
# A ticket is live while its container runs and its owner container runs; anything else
# is dropped. Callers define q_docker (Docker CLI for the CI daemon) and q_reap_stale
# (removes a lock whose owner has stopped, with that owner's leftovers).
q_running() { [ "$(q_docker inspect --format '{{.State.Running}}' "$1" 2>/dev/null)" = true ]; }

q_head() {
  local stamp name owner
  while read -r stamp name owner; do
    [ -n "$name" ] || continue
    if [ -n "$owner" ] && q_running "$owner"; then
      echo "$name"
      return
    fi
    q_docker rm -f "$name" >/dev/null 2>&1 || true
  done < <(q_docker ps --filter label=epicly.ci.ticket \
    --format '{{.Label "epicly.ci.ticket"}} {{.Names}} {{.Label "epicly.ci.orchestrator"}}' | sort -n -k1,1 -k2,2)
}

# q_acquire OWNER RUN JOB ATTEMPT WAIT_SECONDS POLL_SECONDS: 0 = lock taken, 1 = gave up.
q_acquire_shared() {
  local owner=$1 run=$2 job=$3 attempt=$4 wait=$5 poll=$6
  local ticket="forgejo-ci-ticket-$owner" deadline=$((SECONDS + wait)) announced=false holder holder_run busy stamp
  q_docker rm -f "$ticket" >/dev/null 2>&1 || true
  stamp=$(date +%s%N)
  q_docker run --detach --rm --name "$ticket" \
    --label "forgejo.ci.ticket=$stamp" --label "forgejo.ci.orchestrator=$owner" \
    --label "epicly.ci.ticket=$stamp" --label "epicly.ci.orchestrator=$owner" busybox:1.37 sleep "$((wait + 600))" >/dev/null
  while :; do
    busy=false
    if q_docker inspect epicly-forgejo-ci-lock >/dev/null 2>&1; then
      holder=$(q_docker inspect --format '{{index .Config.Labels "epicly.ci.orchestrator"}}' epicly-forgejo-ci-lock 2>/dev/null || true)
      holder_run=$(q_docker inspect --format '{{index .Config.Labels "epicly.ci.run"}}' epicly-forgejo-ci-lock 2>/dev/null || true)
      if [ -n "$holder" ] && q_running "$holder"; then
        busy=true
      elif [ "$(q_head)" = "$ticket" ]; then
        q_reap_stale
      else
        busy=true
      fi
    fi
    if [ "$busy" = false ] && [ "$(q_head)" = "$ticket" ] &&
      q_docker create --name epicly-forgejo-ci-lock \
        --label "forgejo.ci.run=$run" --label "forgejo.ci.job=$job" \
        --label "forgejo.ci.attempt=$attempt" --label "forgejo.ci.orchestrator=$owner" \
        --label "epicly.ci.run=$run" --label "epicly.ci.job=$job" \
        --label "epicly.ci.attempt=$attempt" --label "epicly.ci.orchestrator=$owner" \
        busybox:1.37 true >/dev/null 2>&1; then
      # The legacy guard is acquired atomically first, including against old clients.
      # A leftover neutral alias is safe to replace only while we own that guard.
      q_docker rm forgejo-ci-lock >/dev/null 2>&1 || true
      if ! q_docker create --name forgejo-ci-lock \
        --label "forgejo.ci.run=$run" --label "forgejo.ci.job=$job" \
        --label "forgejo.ci.attempt=$attempt" --label "forgejo.ci.orchestrator=$owner" \
        busybox:1.37 true >/dev/null; then
        q_docker rm epicly-forgejo-ci-lock >/dev/null 2>&1 || true
        q_docker rm -f "$ticket" >/dev/null 2>&1 || true
        return 1
      fi
      q_docker rm -f "$ticket" >/dev/null 2>&1 || true
      return 0
    fi
    if [ "$SECONDS" -ge "$deadline" ]; then
      q_docker rm -f "$ticket" >/dev/null 2>&1 || true
      return 1
    fi
    if [ "$announced" = false ] && [ "$busy" = true ]; then
      echo "CI run ${holder_run:-?} owns the CI daemon; waiting in the queue"
      announced=true
    fi
    sleep "$poll"
  done
}
# --- end of the fair queue

q_acquire() {
  ticket="forgejo-ci-ticket-$owner"
  q_acquire_shared "$owner" "$GITHUB_RUN_ID" "$GITHUB_JOB" "$GITHUB_RUN_ATTEMPT" \
    "${CI_LOCK_WAIT_SECONDS:-28800}" "${CI_LOCK_POLL_SECONDS:-15}" || return 1
  ticket=''
}
q_release() {
  local guard_id guard_owner neutral_id neutral_owner
  # Remove inspected IDs, never a reused name after a stale-owner race.
  read -r guard_id guard_owner < <(docker inspect --format '{{.Id}} {{index .Config.Labels "epicly.ci.orchestrator"}}' epicly-forgejo-ci-lock 2>/dev/null) || return 0
  [ "$guard_owner" = "$owner" ] || return 0
  if read -r neutral_id neutral_owner < <(docker inspect --format '{{.Id}} {{index .Config.Labels "forgejo.ci.orchestrator"}}' forgejo-ci-lock 2>/dev/null); then
    if [ "$neutral_owner" = "$owner" ]; then
      docker rm "$neutral_id" >/dev/null 2>&1 || true
    fi
  fi
  docker rm "$guard_id" >/dev/null 2>&1 || true
}
