"""Sign release APKs and bind publication to the verified APK and certificate."""
import base64
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tarfile
import tempfile


def digest(path):
    with open(path, "rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def identity(path):
    result = json.loads(Path(path).read_text())
    if not re.fullmatch(r"[0-9a-f]{64}", result["certificate_sha256"]):
        raise ValueError("Invalid pinned release certificate")
    if not re.fullmatch(r"[a-zA-Z0-9_-]+", result["key_alias"]):
        raise ValueError("Invalid release key alias")
    return result


def export_tools(destination):
    sdk = Path(os.environ["ANDROID_HOME"])
    versions = [path for path in (sdk / "build-tools").iterdir()
                if re.fullmatch(r"\d+\.\d+\.\d+", path.name)
                and (path / "apksigner").is_file() and (path / "zipalign").is_file()]
    if not versions:
        raise ValueError("No installed stable Android signing tools")
    tools = max(versions, key=lambda path: tuple(map(int, path.name.split("."))))
    result = {"java_home": os.environ["JAVA_HOME"],
              "apksigner": str(tools / "apksigner"), "zipalign": str(tools / "zipalign")}
    Path(destination).parent.mkdir(parents=True, exist_ok=True)
    Path(destination).write_text(json.dumps(result) + "\n")


def tool_environment(tools):
    environment = dict(os.environ, JAVA_HOME=tools["java_home"])
    environment["PATH"] = str(Path(tools["java_home"]) / "bin") + os.pathsep + environment.get("PATH", "")
    return environment


def verify(apk, expected, tools):
    result = subprocess.run([tools["apksigner"], "verify", "--verbose", "--print-certs", str(apk)],
                            env=tool_environment(tools), capture_output=True, text=True)
    if result.returncode:
        raise ValueError("Release APK signature verification failed")
    certificates = set(re.findall(r"certificate SHA-256 digest: ([0-9a-f]{64})", result.stdout))
    if certificates != {expected["certificate_sha256"]}:
        raise ValueError("Release APK was not signed with the pinned release key")
    return {"apk_sha256": digest(apk), "certificate_sha256": expected["certificate_sha256"]}


def sign(apk, output, configuration, tool_paths, credentials, report):
    expected = identity(configuration)
    tools = json.loads(Path(tool_paths).read_text())
    credentials = Path(credentials)
    output = Path(output)
    Path(report).unlink(missing_ok=True)
    output.unlink(missing_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as temporary:
        aligned = Path(temporary) / "aligned.apk"
        subprocess.run([tools["zipalign"], "-P", "16", "-f", "4", str(apk), str(aligned)],
                       env=tool_environment(tools), check=True, capture_output=True)
        subprocess.run([tools["apksigner"], "sign", "--ks-type", "PKCS12", "--ks", str(credentials / "release.p12"),
                        "--ks-key-alias", expected["key_alias"], "--ks-pass",
                        "file:" + str(credentials / "store-password"), "--key-pass",
                        "file:" + str(credentials / "key-password"), "--out", str(output), str(aligned)],
                       env=tool_environment(tools), check=True, capture_output=True)
    verification = verify(output, expected, tools)
    Path(report).write_text(json.dumps(verification, indent=2) + "\n")
    print("Release APK signed and verified: " + verification["certificate_sha256"])


def check_report(apk, configuration, report):
    expected = identity(configuration)
    verification = json.loads(Path(report).read_text())
    if verification.get("certificate_sha256") != expected["certificate_sha256"]:
        raise ValueError("Publication certificate does not match the pinned release key")
    if verification.get("apk_sha256") != digest(apk):
        raise ValueError("APK changed after signature verification; publication refused")


def secret_archive():
    key = base64.b64decode(os.environ["RELEASE_KEYSTORE_BASE64"], validate=True)
    password = os.environ["RELEASE_STORE_PASSWORD"].encode()
    if not key or not password:
        raise ValueError("Release signing secrets are empty")
    with tarfile.open(fileobj=sys.stdout.buffer, mode="w|") as archive:
        for name, value in [("release.p12", key), ("store-password", password), ("key-password", password)]:
            entry = tarfile.TarInfo(name)
            entry.size, entry.mode = len(value), 0o600
            archive.addfile(entry, io.BytesIO(value))


if __name__ == "__main__":
    try:
        command, *arguments = sys.argv[1:]
        {"export-tools": export_tools, "sign": sign,
         "check-report": check_report, "secret-archive": secret_archive}[command](*arguments)
    except (ValueError, KeyError, OSError, subprocess.SubprocessError):
        # Never print credentials, command input or signer exception payloads.
        raise SystemExit("Release signing/verification failed; nothing may be published")
