#!/usr/bin/env python3
"""Structural validation for the Valhalla Launcher skeleton.

Runs without a JDK/Android SDK (the authoring environment has neither):
checks the file tree, parses XML/TOML, verifies the HOME/LAUNCHER manifest
contract, and fails if dangerous capabilities (shell, su, sysfs writes,
broad permissions) ever creep into the launcher sources.

This is NOT a compile check. Build with Gradle on a machine with JDK 17 +
Android SDK 35; see ../README.md.
"""

from __future__ import annotations

import re
import sys
import tomllib
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

REQUIRED_FILES = [
    "settings.gradle.kts",
    "build.gradle.kts",
    "gradle.properties",
    "gradle/libs.versions.toml",
    "gradle/wrapper/gradle-wrapper.properties",
    "app/build.gradle.kts",
    "app/src/main/AndroidManifest.xml",
    "app/src/main/java/org/valhallaos/launcher/MainActivity.kt",
    "app/src/main/java/org/valhallaos/launcher/model/Models.kt",
    "app/src/main/java/org/valhallaos/launcher/model/UxModels.kt",
    "app/src/test/java/org/valhallaos/launcher/UxModelsTest.kt",
    "app/src/main/java/org/valhallaos/launcher/data/Library.kt",
    "app/src/main/java/org/valhallaos/launcher/data/RomScanner.kt",
    "app/src/main/java/org/valhallaos/launcher/data/RomSystems.kt",
    "app/src/main/java/org/valhallaos/launcher/data/GameLauncher.kt",
    "app/src/main/java/org/valhallaos/launcher/data/InstalledAppsRepository.kt",
    "app/src/main/java/org/valhallaos/launcher/supervisor/SupervisorProtocol.kt",
    "app/src/main/java/org/valhallaos/launcher/supervisor/SupervisorClient.kt",
    "app/src/main/java/org/valhallaos/launcher/supervisor/StubSupervisorClient.kt",
    "app/src/main/java/org/valhallaos/launcher/supervisor/OsSupervisorClient.kt",
    "Android.bp",
    "app/src/main/java/org/valhallaos/launcher/supervisor/ConsoleTools.kt",
    "app/src/main/java/org/valhallaos/launcher/model/GameTuning.kt",
    "app/src/main/java/org/valhallaos/launcher/game/GameSessionService.kt",
    "app/src/main/java/org/valhallaos/launcher/game/TouchEditor.kt",
    "app/src/main/java/org/valhallaos/launcher/ui/ValhallaLauncherApp.kt",
    "app/src/main/java/org/valhallaos/launcher/ui/GamepadFocus.kt",
    "app/src/main/java/org/valhallaos/launcher/ui/theme/Theme.kt",
    "app/src/main/res/values/strings.xml",
    "app/src/main/res/values/themes.xml",
    "app/src/test/java/org/valhallaos/launcher/SupervisorStubTest.kt",
    "README.md",
]

PERMISSIONS = [
    "WRITE_SETTINGS",  # screen refresh rate
    "INTERNET",  # box art only, see NETWORK_FILE
    "SYSTEM_ALERT_WINDOW",  # FPS panel and touch editor, over the game
    "FOREGROUND_SERVICE",  # ... which live in a service with a notification
    "FOREGROUND_SERVICE_SPECIAL_USE",
    "POST_NOTIFICATIONS",
]

# Capabilities the unprivileged launcher must never contain. The supervisor
# (separate, privileged) owns these; the protocol cannot even express them.
FORBIDDEN_PATTERNS = [
    (r"Runtime\.getRuntime\(\)\.exec", "shell execution"),
    (r"ProcessBuilder", "shell execution"),
    (r'"su"', "root shell"),
    (r"/sys/", "sysfs access"),
    (r"QUERY_ALL_PACKAGES", "broad package visibility"),
]

# The only file allowed to open a connection.
NETWORK_FILE = "CoverSources.kt"
NETWORK_PATTERN = r"openConnection|java\.net\.|okhttp|(?<!Local)Socket\("


def fail(errors: list[str], message: str) -> None:
    errors.append(message)


def check_files(errors: list[str]) -> None:
    for rel in REQUIRED_FILES:
        if not (ROOT / rel).is_file():
            fail(errors, f"missing file: {rel}")


def check_manifest(errors: list[str]) -> None:
    path = ROOT / "app/src/main/AndroidManifest.xml"
    if not path.is_file():
        return
    tree = ET.parse(path)  # raises on malformed XML
    root = tree.getroot()

    permissions = [
        el.get(f"{ANDROID_NS}name") for el in root.iter("uses-permission")
    ]
    if permissions != [f"android.permission.{name}" for name in PERMISSIONS]:
        fail(errors, f"unexpected permissions: {permissions}")

    categories = {
        el.get(f"{ANDROID_NS}name") for el in root.iter("category")
    }
    for required in (
        "android.intent.category.HOME",
        "android.intent.category.DEFAULT",
        "android.intent.category.LAUNCHER",
    ):
        if required not in categories:
            fail(errors, f"manifest missing category: {required}")

    activities = list(root.iter("activity"))
    exported = [a.get(f"{ANDROID_NS}exported") for a in activities]
    if "true" not in exported:
        fail(errors, "no exported activity (home screen must be exported)")


def check_toml_and_xml(errors: list[str]) -> None:
    toml_path = ROOT / "gradle/libs.versions.toml"
    if toml_path.is_file():
        with toml_path.open("rb") as fh:
            catalog = tomllib.load(fh)
        for section in ("versions", "libraries", "plugins"):
            if section not in catalog:
                fail(errors, f"libs.versions.toml missing [{section}]")
    for xml_path in sorted((ROOT / "app/src/main/res").rglob("*.xml")):
        ET.parse(xml_path)


def check_sources(errors: list[str]) -> None:
    kotlin_files = sorted((ROOT / "app/src").rglob("*.kt"))
    if not kotlin_files:
        fail(errors, "no Kotlin sources found")
        return
    for path in kotlin_files:
        text = path.read_text(encoding="utf-8")
        rel = path.relative_to(ROOT)
        if "package org.valhallaos.launcher" not in text:
            fail(errors, f"{rel}: unexpected/missing package declaration")
        # Cheap balance check (strings/comments may skew it, so only flag
        # gross imbalance); the real check is the Gradle compile.
        if abs(text.count("{") - text.count("}")) > 2:
            fail(errors, f"{rel}: braces look unbalanced")
        # Strip comments so documentation can name what is forbidden.
        code = re.sub(r"/\*.*?\*/", "", text, flags=re.DOTALL)
        code = re.sub(r"//[^\n]*", "", code)
        if "main" in rel.parts and path.name != NETWORK_FILE and re.search(NETWORK_PATTERN, code):
            fail(errors, f"{rel}: network access outside {NETWORK_FILE}")
        for pattern, label in FORBIDDEN_PATTERNS:
            if "main" in rel.parts and re.search(pattern, code):
                fail(errors, f"{rel}: forbidden capability ({label}): /{pattern}/")


def main() -> int:
    errors: list[str] = []
    check_files(errors)
    check_manifest(errors)
    check_toml_and_xml(errors)
    check_sources(errors)
    if errors:
        print("validate_structure: FAILED")
        for error in errors:
            print(f"  - {error}")
        return 1
    print("validate_structure: OK "
          f"({len(REQUIRED_FILES)} required files, manifest HOME/LAUNCHER, "
          "no forbidden capabilities)")
    print("note: structural check only — compile with Gradle (JDK 17 + SDK 35).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
