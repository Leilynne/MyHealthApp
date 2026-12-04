"""Signer isolation and cleanup without access to production credentials."""
import base64
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
DOCKER = r'''#!/bin/bash
printf '%s\n' "$*" >> "$CALLS"
if [[ "$1" == exec && "$*" == *' tar -x '* ]]; then cat >/dev/null; fi
if [[ "$1" == exec && "$*" == *'release_apk.py sign'* && "$SCENARIO" == failed ]]; then exit 7; fi
'''


class SignReleaseTests(unittest.TestCase):
    def invoke(self, scenario):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            scripts = root / "scripts/ci"
            scripts.mkdir(parents=True)
            for name in ["sign-release.sh", "release_apk.py"]:
                shutil.copy(ROOT / "scripts/ci" / name, scripts)
            binary = root / "bin"
            binary.mkdir()
            (binary / "docker").write_text(DOCKER)
            (binary / "docker").chmod(0o755)
            calls = root / "calls"
            environment = dict(os.environ, PATH=str(binary) + os.pathsep + os.environ["PATH"],
                    RELEASE_KEYSTORE_BASE64=base64.b64encode(b"private-fixture").decode(),
                    RELEASE_STORE_PASSWORD="fixture-password", GITHUB_RUN_ID="123",
                    GITHUB_RUN_ATTEMPT="2", SCENARIO=scenario, CALLS=str(calls))
            result = subprocess.run(["bash", "scripts/ci/sign-release.sh"], cwd=root,
                                    env=environment, capture_output=True, text=True, timeout=10)
            return result, calls.read_text().splitlines()

    def test_success_uses_offline_tmpfs_and_read_only_caches_then_removes_signer(self):
        result, calls = self.invoke("success")
        self.assertEqual(0, result.returncode, result.stderr)
        run = next(line for line in calls if line.startswith("run "))
        for argument in ["--network none", "--tmpfs /run/release:",
                         "myhealthapp-gradle-cache:/gradle-cache:ro",
                         "myhealthapp-android-sdk-cache:/android-sdk:ro", "sleep 600", "--rm"]:
            self.assertIn(argument, run)
        self.assertFalse(any("--env" in line for line in calls))
        self.assertNotIn("fixture-password", "\n".join(calls) + result.stdout + result.stderr)
        self.assertNotIn("private-fixture", "\n".join(calls) + result.stdout + result.stderr)
        self.assertTrue(calls[-1].startswith("rm -f myhealthapp-ci-signer-"))

    def test_failed_signature_never_copies_a_release_back_and_cleans_credentials(self):
        result, calls = self.invoke("failed")
        self.assertNotEqual(0, result.returncode)
        self.assertFalse(any(line.startswith("cp ") and ":/work/myhealthapp-release.apk" in line for line in calls))
        self.assertTrue(calls[-1].startswith("rm -f myhealthapp-ci-signer-"))


if __name__ == "__main__":
    unittest.main()
