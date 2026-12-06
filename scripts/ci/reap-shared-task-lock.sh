#!/usr/bin/env bash
# Called only by the FIFO head: recover reservations owned by cancelled CI tasks.
# Preserve workspaces and volumes; only stop the dead controller's isolated workload.
set -euo pipefail
ci_docker() {
    docker "$@"
}
reap_stale_task_lock() {
    local guard owner run job attempt owners id state project tools services alias alias_owner
    read -r guard owner run job attempt < <(ci_docker inspect --format '{{.Id}} {{index .Config.Labels "epicly.ci.orchestrator"}} {{index .Config.Labels "epicly.ci.run"}} {{index .Config.Labels "epicly.ci.job"}} {{index .Config.Labels "epicly.ci.attempt"}}' epicly-forgejo-ci-lock 2>/dev/null) || return 0
    [[ "$owner" =~ ^[0-9a-f]{12,64}$ ]] || return 0
    [[ "$run" =~ ^[0-9]+$ ]] || return 0
    [[ "$job" =~ ^[a-zA-Z0-9_-]+$ ]] || return 0
    [[ -z "$attempt" || "$attempt" =~ ^[0-9]+$ ]] || return 0
    # Successful inventory distinguishes a missing controller from a Docker/API failure.
    owners=$(ci_docker ps -a --no-trunc --filter "id=$owner" --format '{{.ID}} {{.State}}') || return 1
    while read -r id state; do
        [ -n "$id" ] || continue
        [[ "$state" = exited || "$state" = dead ]] || return 0
    done <<< "$owners"
    for project in epicly-ci myhealth-ci everything-ci everything-client-ci; do
        project+="-$run-$job"
        [ -z "$attempt" ] || project+="-attempt-$attempt"
        # Stop exec processes before Compose services: an orphan exec can recreate them.
        tools=$(ci_docker ps -aq --filter "name=^/$project$") || return 1
        for id in $tools; do
            ci_docker stop --timeout 5 "$id" >/dev/null || return 1
        done
        services=$(ci_docker ps -aq --filter "label=com.docker.compose.project=$project") || return 1
        for id in $services; do
            ci_docker stop --timeout 5 "$id" >/dev/null || return 1
        done
    done
    alias=$(ci_docker ps -aq --filter 'name=^/forgejo-ci-lock$') || return 1
    if [ -n "$alias" ]; then
        alias_owner=$(ci_docker inspect --format '{{index .Config.Labels "forgejo.ci.orchestrator"}}' "$alias") || return 1
        [ "$alias_owner" = "$owner" ] || return 0
        ci_docker rm "$alias" >/dev/null || return 1
    fi
    # A concurrent cleaner may already have removed this ID; never remove by reused name.
    ci_docker rm "$guard" >/dev/null || return 1
    echo "Released stale shared CI reservation: run=$run job=$job attempt=$attempt owner=$owner"
}
reap_stale_task_lock
