"""Exercise the actual worker entrypoint when its controller disappears."""
import os
from pathlib import Path
import shlex
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class WorkerAdmissionTests(unittest.TestCase):
    def invoke(self, controller, admitted=False, expired=False):
        source = (ROOT / "scripts/ci/android-check.sh").read_text()
        command = source.split('  "$image" bash -ec ', 1)[1].split(' >/dev/null\ndocker start', 1)[0]
        entrypoint = shlex.split(command)[0]
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            signal = directory / "start"
            calls = directory / "calls"
            entrypoint = entrypoint.replace("/tmp/myhealthapp-start", str(signal))
            binaries = {
                "docker": '#!/bin/sh\necho inspect >> "$CALLS"\n'
                          '[ "$CONTROLLER_STATE" != unavailable ] || exit 1\n'
                          'echo "$CONTROLLER_STATE"\n',
                "sleep": '#!/bin/sh\ntouch "$START_SIGNAL"\n',
                "timeout": '#!/bin/sh\ncase "$1" in\n'
                           '10s) shift; exec "$@" ;;\n'
                           '*) echo build >> "$CALLS" ;;\nesac\n',
            }
            for name, body in binaries.items():
                path = directory / name
                path.write_text(body)
                path.chmod(0o755)
            if admitted:
                signal.touch()
            environment = dict(os.environ, PATH=str(directory) + os.pathsep + os.environ["PATH"],
                               CI_CONTROLLER="fixture-controller", CONTROLLER_STATE=controller,
                               CALLS=str(calls), START_SIGNAL=str(signal),
                               CI_LOCK_WAIT_SECONDS="-600" if expired else "2400")
            result = subprocess.run(["bash", "-ec", entrypoint], env=environment,
                                    capture_output=True, text=True, timeout=5)
            return result, calls.read_text().splitlines() if calls.exists() else []

    def test_orphaned_waiter_exits_without_starting_build(self):
        for state in ("false", "unavailable"):
            with self.subTest(state=state):
                result, calls = self.invoke(state)
                self.assertEqual(125, result.returncode, result.stderr)
                self.assertEqual(["inspect"], calls)

    def test_live_controller_can_admit_worker(self):
        result, calls = self.invoke("true")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(["inspect", "build"], calls)

    def test_admitted_worker_keeps_running_without_controller(self):
        result, calls = self.invoke("unavailable", admitted=True)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(["build"], calls)

    def test_wait_deadline_still_prevents_build(self):
        result, calls = self.invoke("true", expired=True)
        self.assertEqual(124, result.returncode, result.stderr)
        self.assertEqual([], calls)
