#!/usr/bin/env python3
"""Destructive device-state checks on an explicitly selected disposable API 33+ emulator.

Build/install debug + androidTest APKs first. This uses real reboot, package replacement,
time-zone changes, app-op/runtime permission changes and alarm delivery. No API requests.
Notification/auth preferences and device settings are restored in finally; an interrupted run
can be recovered with MedicationReminderDeviceTest#cleanup (reminderDeviceChecks=true).
"""
import argparse
import json
import os
from pathlib import Path
import re
import select
import subprocess
import time

PACKAGE = "com.example.myhealth"
RUNNER = PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"
PHASES = PACKAGE + ".MedicationReminderDeviceTest#"
LISTENER = PACKAGE + "/com.example.myhealth.testing.ReminderTestListener"
ALARM = re.compile(r"(?m)^\s+RTC_WAKEUP #\d+: Alarm\{[^\n]*origWhen (\d+)[^\n]* com\.example\.myhealth\}\n\s+tag=[^\n]+\n\s+type=RTC_WAKEUP origWhen=([^\n]+)")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--checks", choices=["all", "delivery"], default="all")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--apk", type=Path, default=Path("app/build/outputs/apk/debug/app-debug.apk"))
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-\d+", args.serial):
        parser.error("Only a disposable emulator-NNNN target is permitted")
    base = [args.adb, "-s", args.serial]
    report = {"serial": args.serial, "checks": []}
    def adb(*command, timeout=90):
        return subprocess.run(base + list(command), check=True, capture_output=True, text=True, timeout=timeout).stdout
    def shell(*command):
        return adb("shell", *command)
    def phase(name):
        result = adb("shell", "am", "instrument", "-w", "-e", "reminderDeviceChecks", "true", "-e", "class", PHASES + name, RUNNER)
        if "OK (1 test)" not in result or "FAILURES" in result:
            raise RuntimeError(f"Phase {name} failed:\n{result[-7000:]}")
        return result
    def passed(name, **data):
        report["checks"].append({"name": name, **data})
        print(name + ": passed", flush=True)
    def alarms(count, exact=None):
        rows = ALARM.findall(shell("dumpsys", "alarm"))
        assert len(rows) == count, f"Expected {count} alarms, found {rows}"
        if exact is not None:
            assert all(("window=0 " in detail) == exact for _, detail in rows), rows
        return [(int(timestamp), detail) for timestamp, detail in rows]
    def idle():
        shell("cmd", "activity", "wait-for-broadcast-idle")
    def kill():
        shell("input", "keyevent", "KEYCODE_HOME")
        shell("am", "kill", PACKAGE)
        result = subprocess.run(base + ["shell", "pidof", PACKAGE], capture_output=True, text=True, timeout=15)
        assert result.returncode == 1 and not result.stdout.strip(), "App process did not stop; do not substitute force-stop"
    def event(command, expected, timeout=90):
        process = subprocess.Popen(base + command, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        deadline = time.monotonic() + timeout
        pending = b""
        try:
            while time.monotonic() < deadline:
                ready, _, _ = select.select([process.stdout], [], [], min(50, max(0, deadline-time.monotonic())))
                if not ready:
                    continue
                chunk = os.read(process.stdout.fileno(), 65536)
                if not chunk:
                    raise RuntimeError("Event stream closed before the expected event")
                pending += chunk
                while b"\n" in pending:
                    line, pending = pending.split(b"\n", 1)
                    text = line.decode(errors="replace")
                    if expected(text):
                        return text
            raise TimeoutError("Expected system event was not delivered")
        finally:
            process.terminate()
            try:
                process.communicate(timeout=5)
            except subprocess.TimeoutExpired:
                process.kill(); process.communicate()

    assert shell("getprop", "ro.kernel.qemu").strip() == "1", "Target must be an emulator"
    assert int(shell("getprop", "ro.build.version.sdk").strip()) >= 33, "These device checks require API 33+"
    args.report.write_text(json.dumps(report, indent=2) + "\n")
    zone = shell("getprop", "persist.sys.timezone").strip()
    auto_zone = shell("settings", "get", "global", "auto_time_zone").strip()
    auto_time = shell("settings", "get", "global", "auto_time").strip()
    clock_restore = None
    operation = shell("cmd", "appops", "get", PACKAGE, "SCHEDULE_EXACT_ALARM")
    match = re.search(r"SCHEDULE_EXACT_ALARM: (\w+)", operation)
    exact_mode = match.group(1) if match else "default"
    permissions = shell("dumpsys", "package", PACKAGE)
    granted = bool(re.search(r"android.permission.POST_NOTIFICATIONS: granted=true", permissions))
    fixture = False
    try:
        shell("cmd", "notification", "disallow_listener", LISTENER)
        shell("pm", "grant", PACKAGE, "android.permission.POST_NOTIFICATIONS")
        shell("cmd", "appops", "set", PACKAGE, "SCHEDULE_EXACT_ALARM", "allow")
        fixture = True; phase("prepare")
        alarms(3, exact=True); passed("three_exact_alarms")

        if args.checks == "all":
            phase("cancelBeforeColdStart"); alarms(0); kill()
            phase("assertFixture"); alarms(3, exact=True); passed("application_cold_start_restore")

            kill(); adb("reboot"); adb("wait-for-device", timeout=120)
            # ActivityManager's human-readable boot log is absent on some API 37 builds.
            # Wait for the structured user-unlock event, then drain the broadcast queues.
            event(["logcat", "-b", "events", "-v", "brief", "-s", "uc_finish_user_unlocked_completed:I"],
                  lambda line: "uc_finish_user_unlocked_completed" in line and re.search(r":\s*0\s*$", line), timeout=120)
            idle()
            assert shell("getprop", "sys.boot_completed").strip() == "1"
            alarms(3, exact=True)  # Inspect before instrumentation could restore via Application.onCreate.
            phase("assertFixture"); passed("real_boot_completed_restore")

            kill(); adb("install", "-r", str(args.apk), timeout=120); idle()
            alarms(3, exact=True); phase("assertFixture"); passed("real_package_replacement_restore")

            shell("settings", "put", "global", "auto_time_zone", "0")
            for target in ["UTC", "Europe/Berlin"]:
                shell("cmd", "alarm", "set-timezone", target); idle()
                rows = alarms(3, exact=True)
                for _, detail in rows:
                    assert any(value in detail for value in ["08:15:00.000", "12:30:00.000", "20:45:00.000"]), rows
                phase("assertFixture"); passed("timezone_restore_" + target.replace("/", "_"))

            shell("settings", "put", "global", "auto_time", "0")
            clock_restore = (int(shell("date", "+%s").strip()) * 1000, time.monotonic())
            shell("cmd", "alarm", "set-time", str(clock_restore[0] + 120000)); idle()
            alarms(3, exact=True); phase("assertFixture")
            shell("cmd", "alarm", "set-time", str(clock_restore[0] + int((time.monotonic()-clock_restore[1])*1000)))
            clock_restore = None; idle()
            passed("wall_clock_change_restore")

            shell("cmd", "appops", "set", PACKAGE, "SCHEDULE_EXACT_ALARM", "deny"); idle()
            phase("assertFixture"); alarms(3, exact=False); passed("exact_access_revoked_cold_start_fallback")
            shell("cmd", "appops", "set", PACKAGE, "SCHEDULE_EXACT_ALARM", "allow"); idle()
            alarms(3, exact=True); passed("exact_access_grant_broadcast_restore")

        result = phase("prepareDelivery")
        trigger = int(re.search(r"triggerAt=(\d+)", result).group(1))
        alarms(1, exact=True)
        adb("logcat", "-b", "events", "-c")
        kill()
        report["delivery_trigger_at"] = trigger
        event(["logcat", "-b", "events", "-v", "brief", "-s", "notification_enqueue:I"],
              lambda line: "notification_enqueue" in line and PACKAGE + ",100," in line)
        rows = alarms(1, exact=True)
        assert rows[0][0] > trigger + 20 * 3600 * 1000, rows
        phase("verifyDeliveredAndLoginRoute")
        passed("real_alarm_after_process_kill_notification_and_login_route", trigger_at=trigger)

        shell("pm", "revoke", PACKAGE, "android.permission.POST_NOTIFICATIONS")
        phase("deniedNotificationStillRestoresNextAlarm"); alarms(1, exact=True)
        passed("notification_permission_denied_keeps_next_alarm")
        report["success"] = True
    finally:
        fixture_restored = not fixture
        try:
            if fixture:
                phase("cleanup")
                fixture_restored = True
        finally:
            try:
                shell("cmd", "notification", "disallow_listener", LISTENER)
                shell("cmd", "alarm", "set-timezone", zone)
                shell("settings", "put", "global", "auto_time_zone", auto_zone)
                if clock_restore is not None:
                    shell("cmd", "alarm", "set-time", str(clock_restore[0] + int((time.monotonic()-clock_restore[1])*1000)))
                shell("settings", "put", "global", "auto_time", auto_time)
                shell("cmd", "appops", "set", PACKAGE, "SCHEDULE_EXACT_ALARM", exact_mode)
                shell("pm", "grant" if granted else "revoke", PACKAGE, "android.permission.POST_NOTIFICATIONS")
                # Revoking exact access can cancel alarms installed during fixture cleanup.
                # A final cold start restores original times using the original permission mode.
                if fixture_restored:
                    phase("cleanup")
                report["restored"] = fixture_restored
            finally:
                args.report.write_text(json.dumps(report, indent=2) + "\n")



if __name__ == "__main__":
    main()
