"""Release identity, immutable publication and isolated signer lifecycle."""
import base64
import io
import json
import os
from pathlib import Path
import subprocess
import tarfile
import tempfile
import unittest
from unittest.mock import patch

import release_apk as subject

ROOT = Path(__file__).resolve().parents[2]


class ReleaseApkTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.apk = self.root / "release.apk"
        self.apk.write_bytes(b"verified apk fixture")
        self.pin = {"key_alias": "release", "certificate_sha256": "a" * 64}
        self.config = self.root / "identity.json"
        self.config.write_text(json.dumps(self.pin))
        self.tools = {"java_home": "/fixture/jdk", "apksigner": "/fixture/apksigner"}

    def test_unsigned_invalid_or_wrong_certificate_cannot_be_verified(self):
        for code, stdout in [(1, ""), (0, ""), (0, "certificate SHA-256 digest: " + "b" * 64),
                             (0, "certificate SHA-256 digest: " + "a" * 64 +
                              "\ncertificate SHA-256 digest: " + "b" * 64)]:
            with self.subTest(code=code, stdout=stdout), patch.object(subject.subprocess, "run",
                    return_value=subprocess.CompletedProcess([], code, stdout, "")):
                with self.assertRaises(ValueError):
                    subject.verify(self.apk, self.pin, self.tools)

    def test_valid_signature_binds_report_to_exact_apk_and_certificate(self):
        output = "V2 Signer: certificate SHA-256 digest: " + self.pin["certificate_sha256"]
        with patch.object(subject.subprocess, "run",
                          return_value=subprocess.CompletedProcess([], 0, output, "")):
            report = subject.verify(self.apk, self.pin, self.tools)
        path = self.root / "report.json"
        path.write_text(json.dumps(report))
        subject.check_report(self.apk, self.config, path)
        self.apk.write_bytes(b"changed after verification")
        with self.assertRaises(ValueError):
            subject.check_report(self.apk, self.config, path)

    def test_wrong_publication_identity_is_rejected_even_for_unchanged_apk(self):
        path = self.root / "report.json"
        path.write_text(json.dumps({"apk_sha256": subject.digest(self.apk), "certificate_sha256": "b" * 64}))
        with self.assertRaises(ValueError):
            subject.check_report(self.apk, self.config, path)

    def test_secret_archive_never_contains_a_publicly_readable_key(self):
        result = subprocess.run(["python3", str(ROOT / "scripts/ci/release_apk.py"), "secret-archive"],
                env=dict(os.environ, RELEASE_KEYSTORE_BASE64=base64.b64encode(b"fixture-key").decode(),
                         RELEASE_STORE_PASSWORD="fixture-password"), capture_output=True, check=True)
        with tarfile.open(fileobj=io.BytesIO(result.stdout)) as archive:
            self.assertEqual(["release.p12", "store-password", "key-password"], archive.getnames())
            for entry in archive:
                self.assertEqual(0o600, entry.mode)
        self.assertEqual(b"", result.stderr)

    def test_publication_refuses_unverified_apk_before_any_upload(self):
        scripts = self.root / "scripts/ci"
        scripts.mkdir(parents=True)
        for name in ["publish-packages.sh", "release_apk.py"]:
            (scripts / name).write_bytes((ROOT / "scripts/ci" / name).read_bytes())
        (self.root / "infra/ci").mkdir(parents=True)
        (self.root / "infra/ci/release-signing.json").write_text(json.dumps(self.pin))
        (self.root / "dist").mkdir()
        (self.root / "dist/myhealthapp-release.apk").write_bytes(b"unsigned")
        binary = self.root / "bin"
        binary.mkdir()
        marker = self.root / "uploaded"
        (binary / "curl").write_text('#!/bin/sh\ntouch "$UPLOAD_MARKER"\n')
        (binary / "curl").chmod(0o755)
        environment = dict(os.environ, PATH=str(binary) + os.pathsep + os.environ["PATH"],
                FORGEJO_SERVER_URL="https://fixture.invalid", FORGEJO_REPOSITORY_OWNER="fixture",
                CI_COMMIT_SHA="abc", CI_RUN_NUMBER="1", CI_RUN_ATTEMPT="1", PACKAGES_TOKEN="fixture",
                UPLOAD_MARKER=str(marker))
        result = subprocess.run(["bash", str(scripts / "publish-packages.sh")],
                                cwd=self.root, env=environment, capture_output=True)
        self.assertNotEqual(0, result.returncode)
        self.assertFalse(marker.exists())


if __name__ == "__main__":
    unittest.main()
