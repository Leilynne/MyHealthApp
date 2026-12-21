#!/usr/bin/env python3
"""Run Compose screen layout checks under real emulator window/font overrides.

Install the debug/test APKs first. Only disposable emulator-NNNN targets are accepted.
The instrumentation uses fixture UiState (no HTTP); settings are restored in finally.
"""
import argparse
import json
from pathlib import Path
import re
import subprocess


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--screen", choices=["catalog", "portion", "product", "diary", "exercise-catalog", "exercise-detail", "exercise-new", "activity-overview", "activity-diary", "weight-diary", "heart-overview", "heart-diary", "profile", "edit-profile", "login", "registration", "medicine-catalog", "medicine-entry", "medicine-schedule", "option-picker", "medicine-detail", "health-connect", "health-privacy", "main-shell"], default="catalog")
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-\d+", args.serial):
        parser.error("Use an explicitly selected disposable emulator")
    base = [args.adb, "-s", args.serial]
    def adb(*command, **kwargs):
        return subprocess.run(base + list(command), check=True, capture_output=True, timeout=90, **kwargs).stdout
    def shell(*command):
        return adb("shell", *command).decode()
    assert shell("getprop", "ro.kernel.qemu").strip() == "1"
    def override(name):
        text = shell("wm", name)
        value = re.search(r"Override (?:size|density): (\S+)", text)
        return value.group(1) if value else "reset"
    size, density = override("size"), override("density")
    font = shell("settings", "get", "system", "font_scale").strip()
    args.output.mkdir(parents=True, exist_ok=True)
    results = []
    try:
        shell("wm", "density", "160")
        shell("settings", "put", "system", "font_scale", "1.3")
        cases = [("narrow", "320x568"), ("landscape", "640x360"), ("short", "568x240"), ("tablet", "800x1024")]
        if args.screen == "main-shell":
            cases.append(("landscape-rail", "800x600"))
        for name, dimensions in cases:
            shell("wm", "size", dimensions)
            for dark in [False, True]:
                label = name + ("-dark" if dark else "-light")
                text = shell("am", "instrument", "-w", "-e", "class", "com.example.myhealth." + {"portion": "PortionLayoutTest", "catalog": "FoodCatalogLayoutTest", "product": "NewProductLayoutTest", "diary": "FoodDiaryLayoutTest", "exercise-catalog": "ExerciseLayoutTest", "exercise-detail": "ExerciseLayoutTest", "exercise-new": "ExerciseLayoutTest", "activity-overview": "ui.activity.ActivityLayoutTest", "activity-diary": "ui.activity.ActivityLayoutTest", "weight-diary": "ui.activity.ActivityLayoutTest", "heart-overview": "ui.heart.HeartLayoutTest", "heart-diary": "ui.heart.HeartLayoutTest", "profile": "ProfileLayoutTest", "edit-profile": "ProfileLayoutTest", "login": "AuthLayoutTest", "registration": "AuthLayoutTest", "medicine-catalog": "MedicationLayoutTest", "medicine-entry": "MedicationLayoutTest", "medicine-schedule": "MedicationLayoutTest", "option-picker": "AuxiliaryLayoutTest", "medicine-detail": "AuxiliaryLayoutTest", "health-connect": "HealthConnectLayoutTest", "health-privacy": "HealthConnectLayoutTest", "main-shell": "MainShellLayoutTest"}[args.screen],
                             "-e", "exerciseScreen", args.screen, "-e", "screen", args.screen, "-e", "catalogCase", label, "-e", "catalogDark", str(dark).lower(),
                             "com.example.myhealth.test/androidx.test.runner.AndroidJUnitRunner")
                (args.output / (label + ".log")).write_text(text)
                assert "OK (1 test)" in text, text[-6000:]
                image = adb("exec-out", "run-as", "com.example.myhealth", "cat", "cache/compose-" + args.screen + "-review/" + label + ".png")
                (args.output / (label + ".png")).write_bytes(image)
                results.append(label); print(label + ": passed", flush=True)
    finally:
        shell("wm", "size", size); shell("wm", "density", density)
        shell("settings", "delete" if font == "null" else "put", "system", "font_scale", *([] if font == "null" else [font]))
        (args.output / "results.json").write_text(json.dumps({"passed": results, "restored": True}, indent=2) + "\n")


if __name__ == "__main__":
    main()
