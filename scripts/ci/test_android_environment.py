"""Environment contracts with real fixture archives and no external downloads."""
import hashlib
import io
import json
import os
from pathlib import Path
import tarfile
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import android_environment as subject


class AndroidEnvironmentTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        (self.root / "gradle").mkdir()
        (self.root / "infra/ci").mkdir(parents=True)
        self.criteria = self.root / "gradle/gradle-daemon-jvm.properties"
        self.criteria.write_text("toolchainVersion=17\ntoolchainVendor=ADOPTIUM\n")
        jdk = io.BytesIO()
        with tarfile.open(fileobj=jdk, mode="w:gz") as archive:
            for name, content in [("jdk/bin/java", b"#!/bin/sh\nexit 0\n"),
                                  ("jdk/release", b'JAVA_VERSION="17.0.21"\n')]:
                member = tarfile.TarInfo(name)
                member.size, member.mode = len(content), 0o755
                archive.addfile(member, io.BytesIO(content))
        self.jdk = jdk.getvalue()
        tools = io.BytesIO()
        with zipfile.ZipFile(tools, "w") as archive:
            archive.writestr("cmdline-tools/bin/sdkmanager", '''#!/bin/sh
sdk=${1#--sdk_root=}
mkdir -p "$sdk/licenses"
echo accepted > "$sdk/licenses/android-sdk-license"
''')
        self.tools = tools.getvalue()
        self.config = self.root / "infra/ci/android-commandline-tools.json"
        self.config.write_text(json.dumps({"url": "https://fixture/tools.zip",
                                          "sha256": hashlib.sha256(self.tools).hexdigest()}))
        self.environment = dict(os.environ, GRADLE_USER_HOME=str(self.root / "gradle-cache"),
                                ANDROID_HOME=str(self.root / "sdk"))
        self.urls = []

    def urlopen(self, url, **kwargs):
        self.assertEqual("MyHealthApp-CI/1.0", url.get_header("User-agent"))
        url = url.full_url
        self.urls.append(url)
        if url.startswith("https://api.adoptium.net/"):
            metadata = [{"binary": {"package": {"link": "https://fixture/jdk.tar.gz",
                                               "checksum": hashlib.sha256(self.jdk).hexdigest()}}}]
            return io.BytesIO(json.dumps(metadata).encode())
        return io.BytesIO(self.jdk if url.endswith("jdk.tar.gz") else self.tools)

    def test_cold_prepare_installs_and_warm_prepare_reuses_both_caches(self):
        with patch.object(subject.urllib.request, "urlopen", side_effect=self.urlopen):
            first = subject.prepare(self.root, self.environment)
            self.assertEqual(3, len(self.urls))
            self.assertTrue(os.access(Path(first["JAVA_HOME"]) / "bin/java", os.X_OK))
            self.assertEqual(first["ANDROID_HOME"], first["ANDROID_SDK_ROOT"])
            self.urls.clear()
            second = subject.prepare(self.root, self.environment)
            self.assertEqual(first, second)
            self.assertEqual([], self.urls)

    def test_changed_gradle_jvm_criteria_selects_another_installation(self):
        with patch.object(subject.urllib.request, "urlopen", side_effect=self.urlopen):
            first = subject.prepare_jdk(self.root, self.root / "cache")
            self.criteria.write_text("toolchainVersion=21\ntoolchainVendor=ADOPTIUM\n")
            second = subject.prepare_jdk(self.root, self.root / "cache")
            self.assertNotEqual(first, second)
            self.assertTrue(any("/latest/21/" in url for url in self.urls))

    def test_bad_checksum_never_becomes_a_cache_hit(self):
        config = json.loads(self.config.read_text())
        config["sha256"] = "0" * 64
        self.config.write_text(json.dumps(config))
        with patch.object(subject.urllib.request, "urlopen", side_effect=self.urlopen):
            with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                subject.prepare_sdk_tools(self.root, self.root / "sdk")
        self.assertFalse(list((self.root / "sdk").rglob(".complete")))

    def test_failed_license_acceptance_stops_before_gradle(self):
        import subprocess
        with patch.object(subject.urllib.request, "urlopen", side_effect=self.urlopen):
            with patch.object(subject.subprocess, "run", wraps=subject.subprocess.run) as run:
                # Keep the real tar invocation, fail only the license step.
                real_run = run._mock_wraps
                def invoke(command, **kwargs):
                    if command[0].endswith("sdkmanager"):
                        raise subprocess.CalledProcessError(1, command)
                    return real_run(command, **kwargs)
                run.side_effect = invoke
                with self.assertRaises(subprocess.CalledProcessError):
                    subject.prepare(self.root, self.environment)

    def test_missing_or_unsupported_jvm_criteria_fails_without_downloading(self):
        self.criteria.write_text("toolchainVersion=17\ntoolchainVendor=OTHER\n")
        with patch.object(subject.urllib.request, "urlopen") as network:
            with self.assertRaisesRegex(ValueError, "toolchainVendor"):
                subject.prepare_jdk(self.root, self.root / "cache")
            network.assert_not_called()
        self.criteria.unlink()
        with self.assertRaises(FileNotFoundError):
            subject.prepare_jdk(self.root, self.root / "cache")

    def test_no_op_license_command_is_not_considered_a_ready_environment(self):
        with patch.object(subject.urllib.request, "urlopen", side_effect=self.urlopen):
            subject.prepare_jdk(self.root, Path(self.environment["GRADLE_USER_HOME"]))
            tools = subject.prepare_sdk_tools(self.root, Path(self.environment["ANDROID_HOME"]))
            (tools / "bin/sdkmanager").write_text("#!/bin/sh\nexit 0\n")
            with self.assertRaisesRegex(ValueError, "did not create SDK licenses"):
                subject.prepare(self.root, self.environment)


if __name__ == "__main__":
    unittest.main()
