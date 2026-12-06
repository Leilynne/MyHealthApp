"""Check mixed-version queue admission and ownership without a Docker daemon."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
QUEUE = ROOT / "scripts/ci/shared-queue.sh"
FAKE = r'''
docker() {
  printf '%s\n' "$*" >>"$CALLS"
  case "$1" in
    inspect)
      local name=${@: -1}
      if [ "${2:-}" = --format ]; then
        if [[ "$3" == *'.Id'* ]]; then
          if [ "$name" = epicly-forgejo-ci-lock ]; then
            echo "guard-id ${GUARD_OWNER:-fixture-owner}"
          else
            echo "neutral-id ${NEUTRAL_OWNER:-fixture-owner}"
          fi
        elif [[ "$3" == *'State.Running'* ]]; then echo true
        elif [[ "$3" == *orchestrator* ]]; then echo fixture-owner
        else echo 412; fi
      elif [ "$name" = epicly-forgejo-ci-lock ] && [ "$SCENARIO" = busy ]; then return 0
      else return 1; fi ;;
    ps) echo '1 forgejo-ci-ticket-fixture-owner fixture-owner' ;;
    create)
      if [ "$3" = epicly-forgejo-ci-lock ] && [ "$SCENARIO" = race ]; then return 1; fi
      if [ "$3" = forgejo-ci-lock ] && [ "$SCENARIO" = alias-failure ]; then return 1; fi ;;
  esac
}
'''


class SharedQueueTests(unittest.TestCase):
    def invoke(self, scenario="idle", action="q_acquire", extra=None):
        with tempfile.TemporaryDirectory() as directory:
            log = Path(directory) / "calls"
            env = dict(os.environ, SHARED_QUEUE=str(QUEUE), CALLS=str(log),
                       SCENARIO=scenario, GITHUB_RUN_ID="412", GITHUB_JOB="android-quality",
                       GITHUB_RUN_ATTEMPT="1", CI_LOCK_WAIT_SECONDS="0", **(extra or {}))
            script = ('set -euo pipefail\nsource "$SHARED_QUEUE"\n' + FAKE
                      + '\nowner=fixture-owner\nticket=\n' + action + '\n')
            result = subprocess.run(["bash", "-c", script], env=env,
                                    capture_output=True, text=True, timeout=5)
            return result, log.read_text().splitlines() if log.exists() else []

    def test_neutral_alias_requires_the_legacy_guard_first(self):
        result, calls = self.invoke()
        self.assertEqual(0, result.returncode, result.stderr)
        creates = [call.split()[2] for call in calls if call.startswith("create ")]
        self.assertEqual(["epicly-forgejo-ci-lock", "forgejo-ci-lock"], creates)
        ticket = next(call for call in calls if call.startswith("run "))
        self.assertIn("forgejo.ci.ticket=", ticket)
        self.assertIn("epicly.ci.ticket=", ticket)

    def test_live_legacy_owner_and_lost_guard_race_block_new_admission(self):
        for scenario in ("busy", "race"):
            with self.subTest(scenario=scenario):
                result, calls = self.invoke(scenario)
                self.assertEqual(1, result.returncode)
                self.assertFalse(any(call.startswith("create --name forgejo-ci-lock ") for call in calls))
                self.assertNotIn("rm epicly-forgejo-ci-lock", calls)

    def test_alias_failure_releases_only_the_guard_we_acquired(self):
        result, calls = self.invoke("alias-failure")
        self.assertEqual(1, result.returncode)
        self.assertIn("rm epicly-forgejo-ci-lock", calls)

    def test_release_uses_inspected_ids_and_keeps_other_owners(self):
        result, calls = self.invoke(action="q_release")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(["rm neutral-id", "rm guard-id"], [call for call in calls if call.startswith("rm ")])
        result, calls = self.invoke(action="q_release", extra={"GUARD_OWNER": "other-owner"})
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertFalse(any(call.startswith("rm ") for call in calls))
        result, calls = self.invoke(action="q_release", extra={"NEUTRAL_OWNER": "other-owner"})
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(["rm guard-id"], [call for call in calls if call.startswith("rm ")])

    def test_reaper_removes_only_verified_terminal_android_owners(self):
        fake = r'''
docker() {
  printf '%s\n' "$*" >> "$CALLS"
  case "$1" in
    inspect)
      case "${@: -1}" in
        epicly-forgejo-ci-lock) echo "guard-id ${HOLDER} 507" ;;
        forgejo-ci-lock) echo "neutral-id ${ALIAS_OWNER:-$HOLDER}" ;;
        *) [[ "$STATE" != unavailable && "$STATE" != missing ]] || return 1
           echo "$STATE ${WORKER_RUN:-507}" ;;
      esac ;;
    ps) [ "$STATE" != unavailable ] || return 1
        [ "$STATE" = missing ] || echo worker-id ;;
  esac
}
'''
        holder = "myhealthapp-ci-build-507-android-quality-attempt-1"
        scenarios = [("exited", holder, "507", ["rm neutral-id", "rm guard-id"]),
                     ("running", holder, "507", []),
                     ("unavailable", holder, "507", []),
                     ("missing", holder, "507", ["rm neutral-id", "rm guard-id"]),
                     ("exited", holder, "508", []),
                     ("exited", "foreign-worker", "507", [])]
        for state, owner, run, expected in scenarios:
            with self.subTest(state=state, owner=owner, run=run), tempfile.TemporaryDirectory() as directory:
                log = Path(directory) / "calls"
                env = dict(os.environ, CALLS=str(log), HOLDER=owner, STATE=state, WORKER_RUN=run)
                script = 'set -euo pipefail\nsource "' + str(QUEUE) + '"\n' + fake + '\nq_reap_stale'
                result = subprocess.run(["bash", "-c", script], env=env, capture_output=True, text=True, timeout=5)
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertEqual(expected, [line for line in log.read_text().splitlines() if line.startswith("rm ")])

    def test_legacy_configuration_is_normalized_without_an_independent_queue(self):
        result, calls = self.invoke(extra={"CI_SHARED_LOCK_NAME": "epicly-forgejo-ci-lock",
                                           "CI_SHARED_LABEL_PREFIX": "epicly.ci",
                                           "CI_SHARED_TICKET_PREFIX": "epicly-ci-ticket"})
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertTrue(any(call.startswith("create --name forgejo-ci-lock ") for call in calls))
        result, calls = self.invoke(extra={"CI_SHARED_LOCK_NAME": "independent-lock"})
        self.assertNotEqual(0, result.returncode)
        self.assertEqual([], calls)

    def test_discovery_reads_neutral_metadata(self):
        source = (QUEUE.read_text().split("# --- Fair queue", 1)[0])
        result = subprocess.run(["python3", str(ROOT / "scripts/ci/read-serv-queue.py")],
                                input=source, capture_output=True, text=True, check=True)
        self.assertEqual({"CI_SHARED_LOCK_NAME": "forgejo-ci-lock",
                          "CI_SHARED_LABEL_PREFIX": "forgejo.ci",
                          "CI_SHARED_TICKET_PREFIX": "forgejo-ci-ticket"}, json.loads(result.stdout))
