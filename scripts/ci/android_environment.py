"""Prepare the client-defined JVM and SDK, then replace this process with Gradle.

Called INSIDE the queue-owning worker, after admission. Only the generic runner
image (Python, tar, CA certificates and glibc) is required. AGP installs SDK
platforms/build-tools from the actual Gradle model, without a second SDK config.
"""
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile


def open_url(url):
    request = urllib.request.Request(url, headers={"User-Agent": "MyHealthApp-CI/1.0"})
    return urllib.request.urlopen(request, timeout=60)


def properties(path):
    result = {}
    for line in path.read_text().splitlines():
        line = line.strip()
        if line and not line.startswith(("#", "!")):
            key, value = re.split(r"\s*[=:]\s*|\s+", line, maxsplit=1)
            result[key] = value.strip()
    return result


def download(url, target, checksum):
    if not re.fullmatch(r"[a-f0-9]{64}", checksum) or not url.startswith("https://"):
        raise ValueError("Tool downloads require HTTPS and a SHA-256 checksum")
    digest = hashlib.sha256()
    try:
        with open_url(url) as response, target.open("wb") as output:
            while chunk := response.read(1024 * 1024):
                digest.update(chunk)
                output.write(chunk)
        if digest.hexdigest() != checksum:
            raise ValueError(f"SHA-256 mismatch: {url}")
    except BaseException:
        target.unlink(missing_ok=True)
        raise


def prepare_jdk(root, cache):
    criteria = root / "gradle/gradle-daemon-jvm.properties"
    settings = properties(criteria)
    version = settings.get("toolchainVersion", "")
    vendor = settings.get("toolchainVendor", "ADOPTIUM")
    if not re.fullmatch(r"[1-9][0-9]?", version) or vendor != "ADOPTIUM":
        raise ValueError("Declare toolchainVersion and toolchainVendor=ADOPTIUM in " + str(criteria))
    architecture = {"x86_64": "x64", "aarch64": "aarch64"}.get(platform.machine())
    if architecture is None:
        raise ValueError("Unsupported JDK architecture: " + platform.machine())
    # A change to native Gradle JVM criteria selects a new cached installation.
    key = hashlib.sha256(criteria.read_bytes()).hexdigest()[:16]
    destination = cache / "ci/jdks" / f"adoptium-{version}-{architecture}-{key}"
    if (destination / "bin/java").is_file() and (destination / "release").is_file():
        print(f"Using cached JDK {version}: {destination}", flush=True)
        return destination
    destination.parent.mkdir(parents=True, exist_ok=True)
    endpoint = (f"https://api.adoptium.net/v3/assets/latest/{version}/hotspot"
                f"?architecture={architecture}&image_type=jdk&os=linux&vendor=eclipse")
    with open_url(endpoint) as response:
        package = json.load(response)[0]["binary"]["package"]
    print(f"Installing JDK {version} from Adoptium", flush=True)
    with tempfile.TemporaryDirectory(dir=destination.parent) as temporary:
        staging = Path(temporary)
        archive = staging / "jdk.tar.gz"
        download(package["link"], archive, package["checksum"])
        home = staging / "home"
        home.mkdir()
        subprocess.run(["tar", "-xzf", str(archive), "--strip-components=1",
                        "--no-same-owner", "-C", str(home)], check=True)
        if not (home / "bin/java").is_file() or not (home / "release").is_file():
            raise ValueError("Incomplete JDK archive")
        # Incomplete installs never become cache hits after cancellation/failure.
        if destination.exists():
            shutil.rmtree(destination)
        home.rename(destination)
    return destination


def prepare_sdk_tools(root, sdk):
    tools = json.loads((root / "infra/ci/android-commandline-tools.json").read_text())
    checksum = tools["sha256"]
    if not re.fullmatch(r"[a-f0-9]{64}", checksum):
        raise ValueError("Invalid Android command-line tools SHA-256")
    # Keep versions outside the SDK package inventory: branches can use different
    # CLI versions without conflicting cmdline-tools;latest package.xml entries.
    destination = sdk / ".ci-tools" / checksum / "cmdline-tools/latest"
    if (destination / "bin/sdkmanager").is_file() and (destination / ".complete").is_file():
        print("Using cached Android command-line tools", flush=True)
        return destination
    destination.parent.mkdir(parents=True, exist_ok=True)
    print("Installing Android command-line tools", flush=True)
    with tempfile.TemporaryDirectory(dir=destination.parent) as temporary:
        staging = Path(temporary)
        archive = staging / "tools.zip"
        download(tools["url"], archive, checksum)
        with zipfile.ZipFile(archive) as bundle:
            for entry in bundle.infolist():
                target = (staging / entry.filename).resolve()
                if not target.is_relative_to(staging.resolve()):
                    raise ValueError("Invalid path in SDK tools archive")
            bundle.extractall(staging)
        home = staging / "cmdline-tools"
        if not (home / "bin/sdkmanager").is_file():
            raise ValueError("Incomplete Android command-line tools archive")
        # zipfile doesn't preserve executable bits; SDK tools also contain binaries.
        for directory in (home / "bin", home / "lib64"):
            if directory.exists():
                for item in directory.rglob("*"):
                    if item.is_file():
                        item.chmod(item.stat().st_mode | 0o111)
        (home / ".complete").touch()
        if destination.exists():
            shutil.rmtree(destination)
        home.rename(destination)
    return destination


def prepare(root, environment):
    environment = dict(environment)
    cache = Path(environment["GRADLE_USER_HOME"]).resolve()
    sdk = Path(environment["ANDROID_HOME"]).resolve()
    cache.mkdir(parents=True, exist_ok=True)
    sdk.mkdir(parents=True, exist_ok=True)
    java = prepare_jdk(root, cache)
    tools = prepare_sdk_tools(root, sdk)
    environment.update(JAVA_HOME=str(java), ANDROID_HOME=str(sdk), ANDROID_SDK_ROOT=str(sdk))
    environment["PATH"] = os.pathsep.join([str(java / "bin"), str(tools / "bin"),
                                          str(sdk / "platform-tools"), environment.get("PATH", "")])
    # Accept current licenses on every run, including licenses for new SDK levels.
    subprocess.run([str(tools / "bin/sdkmanager"), f"--sdk_root={sdk}", "--licenses"],
                   input=b"y\n" * 128, env=environment, check=True, timeout=300)
    if not (sdk / "licenses").is_dir() or not any((sdk / "licenses").iterdir()):
        raise ValueError("sdkmanager did not create SDK licenses required by Gradle; "
                         "use command-line tools with working --licenses support")
    return environment


def main():
    if len(sys.argv) < 3 or sys.argv[1] != "--":
        raise SystemExit("Usage: android_environment.py -- ./gradlew [arguments...]")
    environment = prepare(Path.cwd(), os.environ)
    print("Running client Gradle Wrapper; AGP resolves required SDK packages", flush=True)
    os.execvpe(sys.argv[2], sys.argv[2:], environment)


if __name__ == "__main__":
    main()
