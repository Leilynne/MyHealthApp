"""Recover cancelled CI controllers without depending on the FIFO head's project."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "scripts/ci/reap-shared-task-lock.sh"
FAKE = '''#!/usr/bin/env python3
import json, os, sys
args = sys.argv[1:]
with open(os.environ["CALLS"], "a") as out:
    out.write(json.dumps(args) + "\\n")
scenario = os.environ["SCENARIO"]
owner = "0dae2f0063c2"
if args[0] == "inspect":
    if args[-1] == "epicly-forgejo-ci-lock":
        if scenario == "no-lock": sys.exit(1)
        if scenario == "foreign": owner = "serv-host-job-510"
        print(f"guard-id {owner} 510 repository-quality 1")
    else:
        print("other-owner" if scenario == "foreign-alias" else owner)
elif args[0] == "ps":
    filters = [a for a in args if a.startswith(("id=", "name=", "label="))]
    target = filters[0]
    if target.startswith("id="):
        if scenario == "unavailable": sys.exit(1)
        if scenario in ("running", "paused", "created", "exited"):
            print(f"{owner} {scenario}")
    elif target == "name=^/epicly-ci-510-repository-quality-attempt-1$":
        print("tools-id")
    elif target == "label=com.docker.compose.project=epicly-ci-510-repository-quality-attempt-1":
        print("service-id")
    elif target == "name=^/forgejo-ci-lock$": print("alias-id")
elif args[0] == "stop" and scenario == "stop-failure": sys.exit(1)
'''


class ServLockReaperTest(unittest.TestCase):
    def invoke(self, scenario):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            docker = root / "docker"
            docker.write_text(FAKE)
            docker.chmod(0o755)
            calls = root / "calls"
            env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ["PATH"],
                       CALLS=str(calls), SCENARIO=scenario)
            result = subprocess.run(["bash", str(SCRIPT)], env=env, text=True,
                                    capture_output=True, timeout=10)
            return result, [json.loads(line) for line in calls.read_text().splitlines()]

    def test_absent_or_exited_controller_stops_workload_before_unlocking(self):
        for scenario in ("missing", "exited"):
            with self.subTest(scenario=scenario):
                result, calls = self.invoke(scenario)
                self.assertEqual(0, result.returncode, result.stderr)
                mutations = [call for call in calls if call[0] in ("stop", "rm")]
                self.assertEqual([
                    ["stop", "--timeout", "5", "tools-id"],
                    ["stop", "--timeout", "5", "service-id"],
                    ["rm", "alias-id"], ["rm", "guard-id"],
                ], mutations)
                self.assertFalse(any(call[0] in ("volume", "network") for call in calls))

    def test_live_foreign_or_unverifiable_owners_never_release(self):
        for scenario in ("running", "paused", "created", "foreign", "unavailable", "no-lock"):
            with self.subTest(scenario=scenario):
                _, calls = self.invoke(scenario)
                self.assertFalse(any(call[0] in ("stop", "rm") for call in calls))

    def test_cleanup_failure_or_mismatched_alias_keeps_guard(self):
        for scenario in ("stop-failure", "foreign-alias"):
            with self.subTest(scenario=scenario):
                _, calls = self.invoke(scenario)
                self.assertNotIn(["rm", "guard-id"], calls)
