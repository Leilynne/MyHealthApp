"""Check admission and cleanup ordering without starting real Docker work."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
DOCKER = r'''#!/bin/bash
printf 'docker %s\n' "$*" >> "$CALLS"
case "$1" in
  logs) [ "$SCENARIO" != cancelled ] || kill -TERM "$PPID" ;;
  cp) [ "$2" != - ] || cat >/dev/null ;;
  inspect)
    if [[ "$*" == *State.Running* ]]; then
      [ "${@: -1}" != fixture-controller ] && echo false || echo true
    elif [[ "$*" == *State.ExitCode* ]]; then
      [ "$SCENARIO" != build-failed ] && echo 0 || echo 1
    fi ;;
  rm) [ "$SCENARIO" != stop-failed ] ;;
esac
'''
QUEUE = r'''
q_acquire() {
  echo admitted >> "$CALLS"
  [ "$SCENARIO" != admission-failed ] || return 1
  touch "$ADMITTED"
}
q_label() { [ ! -f "$ADMITTED" ] || echo "$owner"; }
q_release() { echo released >> "$CALLS"; }
'''


class AndroidCheckTests(unittest.TestCase):
    def invoke(self, scenario):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            # Keep mutable mock state outside the checkout archived by android-check.sh.
            workspace = directory / "workspace"
            scripts = workspace / "scripts/ci"
            scripts.mkdir(parents=True)
            shutil.copy(ROOT / "scripts/ci/android-check.sh", scripts)
            (scripts / "shared-queue.sh").write_text(QUEUE)
            binary = directory / "bin"
            binary.mkdir()
            (binary / "docker").write_text(DOCKER)
            (binary / "docker").chmod(0o755)
            (binary / "hostname").write_text("#!/bin/sh\necho fixture-controller\n")
            (binary / "hostname").chmod(0o755)
            calls = directory / "calls"
            environment = dict(os.environ, PATH=str(binary) + os.pathsep + os.environ["PATH"],
                               DOCKER_HOST="tcp://isolated:2375", GITHUB_RUN_ID="123",
                               GITHUB_JOB="android-quality", GITHUB_RUN_ATTEMPT="1",
                               SCENARIO=scenario, CALLS=str(calls), ADMITTED=str(directory / "admitted"))
            result = subprocess.run(["bash", "scripts/ci/android-check.sh"], cwd=workspace,
                                    env=environment, capture_output=True, text=True, timeout=10)
            return result, calls.read_text().splitlines()

    def test_sources_and_start_signal_follow_admission_and_both_caches_are_mounted(self):
        result, calls = self.invoke("success")
        self.assertEqual(0, result.returncode, result.stderr)
        admission = calls.index("admitted")
        transfers = [index for index, call in enumerate(calls) if call.startswith("docker cp - ")]
        signals = [index for index, call in enumerate(calls)
                   if call.startswith("docker exec ") and "/tmp/myhealthapp-start" in call]
        self.assertEqual(1, len(transfers))
        self.assertEqual(1, len(signals))
        self.assertLess(admission, transfers[0])
        self.assertLess(transfers[0], signals[0])
        create = next(call for call in calls if call.startswith("docker create "))
        self.assertIn("myhealthapp-ci-job:local", create)
        self.assertIn("myhealthapp-gradle-cache:/gradle-cache", create)
        self.assertIn("myhealthapp-android-sdk-cache:/android-sdk", create)
        self.assertIn("CI_CONTROLLER=fixture-controller", create)
        self.assertIn("DOCKER_HOST=tcp://", create)
        self.assertIn("android_environment.py --", "\n".join(calls))
        self.assertLess(next(i for i, c in enumerate(calls) if c.startswith("docker rm -f ")),
                        calls.index("released"))

    def test_failed_admission_never_copies_sources_or_releases_another_owners_lock(self):
        result, calls = self.invoke("admission-failed")
        self.assertNotEqual(0, result.returncode)
        self.assertFalse(any(call.startswith("docker cp - ") for call in calls))
        self.assertNotIn("released", calls)

    def test_failed_build_still_cleans_up_and_never_publishes_apks(self):
        result, calls = self.invoke("build-failed")
        self.assertNotEqual(0, result.returncode)
        self.assertIn("released", calls)
        self.assertFalse(any(".apk" in call for call in calls))

    def test_failed_worker_stop_retains_reservation(self):
        result, calls = self.invoke("stop-failed")
        self.assertNotEqual(0, result.returncode)
        self.assertNotIn("released", calls)

    def test_cancellation_stops_worker_before_releasing_capacity(self):
        result, calls = self.invoke("cancelled")
        self.assertEqual(143, result.returncode, result.stderr)
        stop = next(index for index, call in enumerate(calls)
                    if call.startswith("docker rm -f myhealthapp-ci-build-"))
        self.assertLess(stop, calls.index("released"))
        self.assertFalse(any(".apk" in call for call in calls))


if __name__ == "__main__":
    unittest.main()
